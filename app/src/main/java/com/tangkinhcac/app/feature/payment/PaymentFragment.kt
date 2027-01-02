package com.tangkinhcac.app.feature.payment

import android.content.DialogInterface
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavOptions
import androidx.navigation.findNavController
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import com.tangkinhcac.app.data.model.PaymentOrder
import com.tangkinhcac.app.data.model.PaymentSelection
import com.tangkinhcac.app.feature.home.HomeFragment
import com.tangkinhcac.app.feature.library.BookDetailFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

class PaymentFragment : BottomSheetDialogFragment() {
    private val viewModel: PaymentViewModel by viewModels {
        viewModelFactory {
            initializer {
                PaymentViewModel(
                    (requireActivity().application as TangKinhCacApplication).paymentRepository,
                    createSavedStateHandle(),
                )
            }
        }
    }
    private var countdown: TextView? = null
    private var qrPayload: String? = null
    private var qrBitmap: Bitmap? = null
    private var modalTitle: TextView? = null
    private var modalBack: View? = null
    private var expiredNotice: View? = null

    internal fun navigateInModal(
        mode: String,
        reference: String?,
    ) {
        viewModel.navigate(mode, reference)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = requireContext().paymentColumn().apply { setBackgroundResource(R.color.profile_background) }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        val context = requireContext()
        val root = view as LinearLayout
        val header = context.paymentColumn().apply { setPadding(context.paymentDp(20), 0, context.paymentDp(20), 0) }
        if (showsDialog) {
            header.orientation = LinearLayout.HORIZONTAL
            header.gravity = android.view.Gravity.CENTER_VERTICAL
            modalBack =
                ImageButton(context)
                    .apply {
                        setImageResource(R.drawable.ic_community_back)
                        imageTintList = ContextCompat.getColorStateList(context, R.color.profile_accent)
                        contentDescription = getString(R.string.profile_quay_lai)
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        setPadding(
                            context.paymentDp(12),
                            context.paymentDp(12),
                            context.paymentDp(12),
                            context.paymentDp(12),
                        )
                        setOnClickListener {
                            viewModel.navigate(
                                when {
                                    viewModel.currentMode == "order" -> "orders"
                                    requireArguments().getString("mode") == "quote" -> "quote"
                                    else -> "wallet"
                                },
                            )
                        }
                    }.also {
                        header.addView(
                            it,
                            LinearLayout.LayoutParams(context.paymentDp(48), context.paymentDp(48)),
                        )
                    }
            modalTitle =
                context.paymentText(getString(R.string.wallet_top_up), true).also {
                    header.addView(it, LinearLayout.LayoutParams(0, -2, 1f))
                }
            header.addView(
                ImageButton(context).apply {
                    setImageResource(R.drawable.ic_community_close)
                    imageTintList = ContextCompat.getColorStateList(context, R.color.profile_accent)
                    contentDescription = getString(R.string.social_close)
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setPadding(
                        context.paymentDp(12),
                        context.paymentDp(12),
                        context.paymentDp(12),
                        context.paymentDp(12),
                    )
                    setOnClickListener { dismiss() }
                },
                LinearLayout.LayoutParams(context.paymentDp(48), context.paymentDp(48)),
            )
        } else {
            header.paymentButton(getString(R.string.profile_quay_lai)) { parentFragmentManager.popBackStack() }
        }
        root.addView(header)
        val scroll = ScrollView(context).apply { isFillViewport = true }
        val entries =
            context.paymentColumn().apply {
                setPadding(context.paymentDp(20), 0, context.paymentDp(20), context.paymentDp(24))
            }
        scroll.addView(entries)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val args = requireArguments()
        val bookId = args.getLong("book_id").takeIf { it > 0 }
        val code = args.getString("package_code")
        val selection = if (bookId != null || code != null) PaymentSelection(bookId, code) else null
        viewModel.start(args.getString("mode").orEmpty(), selection, args.getString("reference"))
        if (!showsDialog) {
            parentFragmentManager.setFragmentResultListener(WALLET_CHANGED, viewLifecycleOwner) { _, _ ->
                viewModel.refresh()
            }
        }
        var displayed: PaymentState? = null
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.state.collect { state ->
                        // Unchanged poll responses must not reset QR focus, selection or scroll position.
                        if (state.order != null &&
                            state.copy(isLoading = false) == displayed?.copy(isLoading = false)
                        ) {
                            return@collect
                        }
                        displayed = state
                        val position = scroll.scrollY
                        render(entries, state)
                        scroll.post { scroll.scrollTo(0, position) }
                    }
                }
                // Refresh on every foreground transition, including after returning from a banking app.
                viewModel.refresh()
                var tick = 0
                while (true) {
                    updateCountdown()
                    delay(1000)
                    tick++
                    if (tick % 4 == 0) viewModel.poll()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!showsDialog) (parentFragment as? HomeFragment)?.setProfileNavigationVisible(false)
    }

    override fun onStart() {
        super.onStart()
        val sheet = dialog as? BottomSheetDialog ?: return
        view?.apply {
            layoutParams = layoutParams.apply { height = ViewGroup.LayoutParams.MATCH_PARENT }
        }
        (view?.parent as? View)?.apply {
            val available =
                requireActivity()
                    .window.decorView.height
                    .takeIf { it > 0 }
                    ?: resources.displayMetrics.heightPixels
            layoutParams = layoutParams.apply { height = (available * 0.85f).toInt() }
            clipToOutline = true
        }
        sheet.behavior.skipCollapsed = true
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        if (isAdded) parentFragmentManager.setFragmentResult(WALLET_CHANGED, Bundle())
    }

    override fun onDestroyView() {
        countdown = null
        qrBitmap = null
        qrPayload = null
        modalTitle = null
        modalBack = null
        expiredNotice = null
        if (!showsDialog) {
            (parentFragment as? HomeFragment)?.setProfileNavigationVisible(
                parentFragmentManager.backStackEntryCount == 0,
            )
        }
        super.onDestroyView()
    }

    private fun render(
        body: LinearLayout,
        state: PaymentState,
    ) {
        body.removeAllViews()
        val isTopUp =
            state.order?.product?.isTopUp == true ||
                (viewModel.currentMode == "wallet" && state.order == null)
        view?.setBackgroundResource(if (isTopUp) R.drawable.bg_payment_parchment else R.color.profile_background)
        modalTitle?.setText(
            when {
                isTopUp -> R.string.wallet_ornate_title
                viewModel.currentMode == "quote" -> R.string.payment_purchase_title
                else -> R.string.payment_history
            },
        )
        modalTitle?.apply {
            gravity = if (isTopUp) android.view.Gravity.CENTER else android.view.Gravity.START
            textSize = if (isTopUp) 24f else 21f
            setCompoundDrawablesRelativeWithIntrinsicBounds(
                if (isTopUp) R.drawable.ic_payment_flourish else 0,
                0,
                if (isTopUp) R.drawable.ic_payment_flourish else 0,
                0,
            )
            compoundDrawablePadding = context.paymentDp(4)
        }
        modalBack?.isVisible = viewModel.currentMode == "order" ||
            (viewModel.currentMode == "orders" && requireArguments().getString("mode") == "wallet") ||
            (viewModel.currentMode != "quote" && requireArguments().getString("mode") == "quote")
        countdown = null
        expiredNotice = null
        state.error?.let { error ->
            body.addView(requireContext().paymentText(requireContext().paymentError(error)))
            if (error.code == "UNAUTHENTICATED") {
                body.paymentButton(getString(R.string.payment_sign_in)) {
                    requireActivity().findNavController(R.id.main_nav_host).navigate(
                        R.id.loginFragment,
                        null,
                        NavOptions.Builder().setPopUpTo(R.id.nav_main, true).build(),
                    )
                }
            } else {
                body.paymentButton(getString(R.string.payment_refresh)) { viewModel.refresh() }
            }
            if (error.code == "INSUFFICIENT_BALANCE") {
                body.paymentButton(getString(R.string.wallet_top_up)) { openPayment("wallet") }
            }
            if (error.code == "BOOK_ALREADY_OWNED") {
                body.paymentButton(getString(R.string.payment_owned_books)) { openPayment("library") }
            }
        }
        if (state.isLoading) body.addView(requireContext().paymentText(getString(R.string.social_loading)))
        val order = state.order
        when {
            order != null -> renderOrder(body, order, state)
            viewModel.currentMode == "wallet" -> renderWallet(body, state)
            viewModel.currentMode == "quote" -> renderQuote(body, state)
            viewModel.currentMode == "vip" -> renderVip(body, state)
            viewModel.currentMode == "orders" -> {
                if (!showsDialog) body.addView(requireContext().paymentText(getString(R.string.payment_history), true))
                state.orders.forEach { item ->
                    val card = receipt(body, item, isSummary = true)
                    refund(card, item)
                    card.isFocusable = true
                    val feedback = android.util.TypedValue()
                    requireContext().theme.resolveAttribute(android.R.attr.selectableItemBackground, feedback, true)
                    card.foreground = ContextCompat.getDrawable(requireContext(), feedback.resourceId)
                    card.setOnClickListener { openPayment("order", reference = item.reference) }
                }
                listFooter(body, state, state.orders.isEmpty())
            }
            viewModel.currentMode == "library" -> {
                body.addView(requireContext().paymentText(getString(R.string.payment_owned_books), true))
                body.addView(requireContext().paymentText(getString(R.string.payment_book_benefits)))
                state.library.forEach { item ->
                    val card = body.paymentCard()
                    card.addView(requireContext().paymentText(item.book.title, true))
                    card.addView(requireContext().paymentText(paymentDate(item.acquiredAt)))
                    card.paymentButton(getString(R.string.profile_doc_nghe)) { openBook(item.book.slug) }
                    item.orderReference?.let { reference ->
                        card.paymentButton(reference) { openPayment("order", reference = reference) }
                    }
                }
                listFooter(body, state, state.library.isEmpty())
            }
        }
    }

    private fun renderQuote(
        body: LinearLayout,
        state: PaymentState,
    ) {
        if (state.creationUncertain) {
            body.addView(requireContext().paymentText(getString(R.string.wallet_purchase_uncertain)))
            body
                .paymentButton(getString(R.string.wallet_retry_purchase)) { viewModel.purchase() }
                .isEnabled = !state.isLoading
            body.paymentButton(getString(R.string.payment_history)) { openPayment("orders") }
            return
        }
        val quote = state.quote ?: return
        val context = requireContext()
        val card = body.paymentCard()
        val hero = LinearLayout(context).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
        val cover =
            com.tangkinhcac.app.feature.library.LibrarySearchCatalog
                .books(resources)
                .firstOrNull { it.id == quote.product.book?.slug }
                ?.coverResId
        hero.addView(
            ImageView(context).apply {
                setImageResource(cover ?: R.drawable.ic_community_book)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = null
            },
            LinearLayout.LayoutParams(context.paymentDp(66), context.paymentDp(94)),
        )
        hero.addView(
            context.paymentText(quote.product.title, true).apply {
                textSize = 21f
                setPadding(context.paymentDp(16), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        card.addView(hero)
        card.paymentLine(getString(R.string.payment_price_label), vnd(quote.listPriceVnd))
        quote.discounts.forEach {
            val label =
                when (it.type) {
                    "vip_member" -> getString(R.string.payment_discount_vip, it.percent)
                    "promo_code" -> getString(R.string.payment_discount_promo, it.code.orEmpty(), it.percent)
                    else -> getString(R.string.payment_discount_label)
                }
            card.paymentLine(label, "−${vnd(it.amountVnd)}")
        }
        card.paymentLine(getString(R.string.payment_total_label), vnd(quote.amountVnd), emphasized = true)
        if (quote.product.type == "vip_package") {
            card.addView(context.paymentText(quote.benefits).apply { textSize = 13f })
        }
        quote.durationDays?.let {
            card.addView(context.paymentText(getString(R.string.payment_days, it)).apply { textSize = 13f })
        }
        if (quote.product.type == "vip_package") {
            card.addView(
                context
                    .paymentText(
                        getString(
                            R.string.payment_projected_dates,
                            paymentDate(quote.startsAt),
                            paymentDate(quote.expiresAt),
                        ),
                    ).apply { textSize = 13f },
            )
            card.addView(context.paymentText(getString(R.string.payment_no_auto_renew)).apply { textSize = 13f })
        }
        if (quote.product.type == "book") addDiscountCode(body, state)
        val wallet = state.wallet
        wallet?.let {
            body.paymentLine(getString(R.string.payment_balance_label), vnd(it.balanceVnd))
            if (it.balanceVnd >= quote.amountVnd) {
                body.paymentLine(getString(R.string.payment_balance_after), vnd(it.balanceVnd - quote.amountVnd))
            }
        }
        val actions = layoutInflater.inflate(R.layout.view_payment_quote_actions, body, false)
        actions.findViewById<View>(R.id.payment_quote_cancel).setOnClickListener {
            if (showsDialog) dismiss() else parentFragmentManager.popBackStack()
        }
        val canPurchase = wallet != null && wallet.balanceVnd >= quote.amountVnd
        actions.findViewById<Button>(R.id.payment_quote_confirm).apply {
            setText(if (canPurchase) R.string.social_confirm else R.string.wallet_top_up)
            setOnClickListener { if (canPurchase) viewModel.purchase() else openPayment("wallet") }
            isEnabled = !state.isLoading &&
                !state.walletLoading &&
                wallet != null &&
                (canPurchase || wallet.topUpEnabled)
            alpha = if (isEnabled) 1f else 0.45f
        }
        body.addView(actions)
    }

    private fun addDiscountCode(
        body: LinearLayout,
        state: PaymentState,
    ) {
        val row = layoutInflater.inflate(R.layout.view_payment_discount_code, body, false)
        val input = row.findViewById<EditText>(R.id.payment_discount_code)
        val apply = row.findViewById<Button>(R.id.payment_discount_apply)
        val message = row.findViewById<TextView>(R.id.payment_discount_message)
        input.doAfterTextChanged {
            viewModel.discountCode = it.toString()
            apply.isEnabled = !it.isNullOrBlank() && !state.isLoading
            apply.alpha = if (apply.isEnabled) 1f else 0.45f
            message.isVisible = false
        }
        // Every state change rebuilds this screen, so the typed code is put back here.
        input.setText(viewModel.discountCode)
        input.setOnEditorActionListener { _, _, _ ->
            if (apply.isEnabled) apply.performClick()
            false
        }
        val applied = viewModel.appliedCode != null
        input.isEnabled = !applied
        if (applied) apply.setText(R.string.payment_discount_remove)
        apply.setOnClickListener {
            if (applied) viewModel.removeDiscountCode() else viewModel.applyDiscountCode()
        }
        state.promoError?.let {
            val reason = requireContext().paymentError(it.copy(requestId = null))
            message.text = getString(R.string.payment_discount_rejected, reason)
            message.isVisible = true
        }
        body.addView(row)
    }

    private fun renderVip(
        body: LinearLayout,
        state: PaymentState,
    ) {
        body.addView(requireContext().paymentText(getString(R.string.profile_hoi_vien_vip), true))
        state.membership?.let { membership ->
            body.addView(
                requireContext().paymentText(
                    getString(
                        if (membership.isActive) R.string.payment_vip_active else R.string.profile_chua_co_hoi_vien_vip,
                    ),
                ),
            )
            membership.expiresAt?.let {
                body.addView(requireContext().paymentText(getString(R.string.payment_expires, paymentDate(it))))
            }
            body.addView(requireContext().paymentText(getString(R.string.payment_vip_benefits)))
            body.addView(requireContext().paymentText(getString(R.string.payment_no_auto_renew)))
        }
        state.packages.forEach { pack ->
            val card = body.paymentCard()
            card.addView(requireContext().paymentText(pack.name, true))
            card.addView(
                requireContext().paymentText(
                    "${vnd(pack.priceVnd)} · ${getString(R.string.payment_days, pack.durationDays)}",
                ),
            )
            card.addView(
                requireContext().paymentText(
                    getString(
                        R.string.payment_projected_dates,
                        paymentDate(pack.startsAt),
                        paymentDate(pack.expiresAt),
                    ),
                ),
            )
            card.addView(requireContext().paymentText(pack.renewalNote))
            card.paymentButton(getString(R.string.payment_review)) {
                openPayment("quote", PaymentSelection(packageCode = pack.code))
            }
        }
        body.paymentButton(getString(R.string.payment_refresh)) { viewModel.refresh() }
        body.paymentButton(getString(R.string.payment_history)) { openPayment("orders") }
        body.addView(requireContext().paymentText(getString(R.string.profile_lich_su_vip), true))
        state.membership?.periods?.forEach { period ->
            val card = body.paymentCard()
            card.addView(requireContext().paymentText(period.packageCode, true))
            card.addView(
                requireContext().paymentText("${paymentDate(period.startsAt)} – ${paymentDate(period.endsAt)}"),
            )
            period.revokedAt?.let {
                card.addView(requireContext().paymentText(getString(R.string.payment_revoked, paymentDate(it))))
            }
            card.paymentButton(period.orderReference) { openPayment("order", reference = period.orderReference) }
        }
    }

    private fun renderOrder(
        body: LinearLayout,
        order: PaymentOrder,
        state: PaymentState,
    ) {
        if (order.status == "paid" &&
            order.product.book != null &&
            order.refundStatus == "none" &&
            order.fulfilment?.revokedAt == null
        ) {
            renderPurchaseSuccess(body, order, state)
            return
        }
        val showInstructions = PaymentViewModel.canShowInstructions(order, System.currentTimeMillis())
        val topUp =
            if (order.product.isTopUp) {
                body.topUpReceipt(
                    order,
                    status(order.status),
                    showInstructions,
                )
            } else {
                null
            }
        if (topUp == null) receipt(body, order)
        if (order.discountVnd > 0) {
            body.addView(requireContext().paymentText(getString(R.string.payment_list_price, vnd(order.listPriceVnd))))
            body.addView(requireContext().paymentText(getString(R.string.payment_discount, vnd(order.discountVnd))))
        }
        order.durationDays?.let { body.addView(requireContext().paymentText(getString(R.string.payment_days, it))) }
        order.paidAt?.let {
            body.addView(
                requireContext().paymentText(getString(R.string.payment_paid_at, paymentDate(it))),
            )
        }
        if (order.product.type ==
            "book"
        ) {
            body.addView(requireContext().paymentText(getString(R.string.payment_book_benefits)))
        }
        if (order.product.type == "vip_package") {
            body.addView(requireContext().paymentText(getString(R.string.payment_vip_benefits)))
            body.addView(requireContext().paymentText(getString(R.string.payment_no_auto_renew)))
        }
        val instructions = order.instructions
        if (instructions != null && showInstructions) {
            if (topUp != null) {
                bindQr(topUp.findViewById(R.id.top_up_qr), instructions.qrPayload)
                countdown = topUp.findViewById(R.id.top_up_countdown)
                expiredNotice = topUp.findViewById(R.id.top_up_window_closed)
            } else {
                val card = body.paymentCard()
                val image =
                    ImageView(requireContext()).apply {
                        adjustViewBounds = true
                        contentDescription = getString(R.string.payment_qr_description)
                        setBackgroundColor(android.graphics.Color.WHITE)
                        layoutParams = LinearLayout.LayoutParams(-1, requireContext().paymentDp(300))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    }
                card.addView(image)
                bindQr(image, instructions.qrPayload)
                card.addView(requireContext().paymentText(instructions.bankName, true))
                card.paymentCopy(getString(R.string.payment_account_name), instructions.accountName)
                card.paymentCopy(getString(R.string.payment_account_number), instructions.accountNumber)
                card.paymentCopy(getString(R.string.payment_amount), instructions.amountVnd.toString())
                card.paymentCopy(getString(R.string.payment_transfer_content), instructions.transferContent)
                countdown = requireContext().paymentText("").also { card.addView(it) }
            }
            updateCountdown()
        } else if (topUp == null && (order.status == "pending" || order.status == "expired")) {
            body.addView(requireContext().paymentText(getString(R.string.payment_window_closed)))
        }
        order.reviewReason?.let {
            body.addView(
                requireContext().paymentText(
                    getString(
                        when (it) {
                            "amount_mismatch" -> R.string.payment_review_amount
                            "late" -> R.string.payment_review_late
                            "already_owned" -> R.string.payment_review_owned
                            else -> R.string.payment_review_closed
                        },
                    ),
                ),
            )
        }
        if (order.status in setOf("pending", "under_review", "expired", "cancelled")) {
            body.addView(requireContext().paymentText(getString(R.string.payment_do_not_pay_again)))
        }
        order.supportMessage?.let { body.addView(requireContext().paymentText(it)) }
        order.supportContact?.let { body.paymentCopy(getString(R.string.payment_support), it) }
        refund(body, order)
        order.fulfilment?.let { fulfilment ->
            fulfilment.startsAt?.let {
                body.addView(requireContext().paymentText(getString(R.string.payment_starts, paymentDate(it))))
            }
            fulfilment.endsAt?.let {
                body.addView(requireContext().paymentText(getString(R.string.payment_expires, paymentDate(it))))
            }
            fulfilment.revokedAt?.let {
                body.addView(requireContext().paymentText(getString(R.string.payment_revoked, paymentDate(it))))
            }
            if (order.status == "paid" && fulfilment.revokedAt == null && !order.product.isTopUp) {
                body.paymentButton(getString(R.string.payment_open_purchase)) {
                    val book = order.product.book
                    if (book != null) openBook(book.slug) else openPayment("vip")
                }
            }
        }
        if (order.product.isTopUp && order.status == "paid") {
            body.addView(requireContext().paymentText(getString(R.string.wallet_top_up_success), true))
            state.wallet?.let {
                body.addView(
                    requireContext().paymentText(getString(R.string.wallet_available, vnd(it.balanceVnd)), true),
                )
            }
            body.paymentButton(getString(R.string.wallet_title)) { openPayment("wallet") }
        }
        if (order.status != "paid") {
            body.paymentButton(getString(R.string.payment_refresh)) { viewModel.refresh() }.isEnabled = !state.isLoading
        }
        if (order.status == "pending" || order.status == "expired") {
            body.paymentButton(getString(R.string.payment_transferred)) { viewModel.verifyTransferred() }.isEnabled =
                !state.isLoading
        }
        if (state.verifyingLatePayment) {
            body.addView(
                requireContext().paymentText(getString(R.string.payment_verifying)),
            )
        }
        if (order.status == "pending") {
            body
                .paymentButton(getString(R.string.payment_cancel)) {
                    MaterialAlertDialogBuilder(requireContext())
                        .setMessage(R.string.payment_cancel_confirm)
                        .setNegativeButton(R.string.social_close, null)
                        .setPositiveButton(R.string.payment_cancel) { _, _ -> viewModel.cancel() }
                        .show()
                }.isEnabled = !state.isLoading
        }
        if (order.status in setOf("expired", "cancelled") &&
            order.refundStatus == "none" &&
            !state.verifyingLatePayment
        ) {
            body.paymentButton(getString(R.string.payment_buy_again)) {
                MaterialAlertDialogBuilder(requireContext())
                    .setMessage(R.string.payment_buy_again_confirm)
                    .setNegativeButton(R.string.social_close, null)
                    .setPositiveButton(
                        R.string.payment_review,
                    ) { _, _ ->
                        if (order.product.isTopUp) {
                            openPayment(
                                "wallet",
                            )
                        } else {
                            openPayment("quote", order.product.selection)
                        }
                    }.show()
            }
        }
        if (!order.product.isTopUp) body.paymentButton(getString(R.string.payment_history)) { openPayment("orders") }
        if (order.product.isTopUp && order.status != "paid") {
            for (index in 0 until body.childCount) {
                when (val child = body.getChildAt(index)) {
                    is Button -> {
                        child.backgroundTintList = null
                        child.setBackgroundResource(R.drawable.bg_payment_slip_panel)
                        child.setTextColor(ContextCompat.getColor(requireContext(), R.color.profile_accent))
                        child.textSize = 13f
                        child.elevation = 0f
                        (child.layoutParams as? LinearLayout.LayoutParams)?.topMargin = requireContext().paymentDp(8)
                    }
                    is TextView -> child.textSize = 13f
                }
            }
        }
    }

    private fun bindQr(
        image: ImageView,
        payload: String,
    ) {
        if (qrPayload == payload && qrBitmap != null) {
            image.setImageBitmap(qrBitmap)
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val bitmap =
                runCatching {
                    withContext(Dispatchers.Default) { paymentQr(payload, 640) }
                }.getOrNull()
            if (bitmap != null &&
                viewModel.state.value.order
                    ?.instructions
                    ?.qrPayload == payload
            ) {
                qrPayload = payload
                qrBitmap = bitmap
                image.setImageBitmap(bitmap)
            }
        }
    }

    private fun renderPurchaseSuccess(
        body: LinearLayout,
        order: PaymentOrder,
        state: PaymentState,
    ) {
        modalTitle?.setText(R.string.payment_purchase_success)
        val context = requireContext()
        val card = body.paymentCard()
        card.addView(
            ImageView(context).apply {
                setImageResource(R.drawable.ic_payment_success)
                contentDescription = getString(R.string.payment_paid)
            },
            LinearLayout.LayoutParams(context.paymentDp(56), context.paymentDp(56)).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
            },
        )
        card.addView(
            context.paymentText(getString(R.string.payment_purchase_success), true).apply {
                gravity = android.view.Gravity.CENTER
                setTextColor(ContextCompat.getColor(context, R.color.payment_status_success))
            },
        )
        card.addView(
            context.paymentText(order.product.title, true).apply {
                gravity = android.view.Gravity.CENTER
            },
        )
        card.addView(context.paymentText(getString(R.string.payment_purchase_success_hint)).apply { textSize = 14f })
        card.paymentLine(getString(R.string.payment_total_label), vnd(order.amountVnd), emphasized = true)
        state.wallet?.let { card.paymentLine(getString(R.string.payment_balance_label), vnd(it.balanceVnd)) }
        card.addView(context.paymentText(order.reference).apply { textSize = 12f })
        body.paymentButton(getString(R.string.payment_open_purchase)) {
            order.product.book?.let { openBook(it.slug) }
        }
        body
            .paymentButton(getString(R.string.payment_invoice_export)) {
                if (!childFragmentManager.isStateSaved &&
                    childFragmentManager.findFragmentByTag("payment_invoice") == null
                ) {
                    PaymentInvoiceDialog.newInstance(order.reference).show(childFragmentManager, "payment_invoice")
                }
            }.apply {
                backgroundTintList = null
                setBackgroundResource(R.drawable.bg_library_outline_button)
                setTextColor(ContextCompat.getColor(context, R.color.profile_accent))
                elevation = 0f
            }
        card.alpha = 0f
        card.translationY = context.paymentDp(8).toFloat()
        card
            .animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(220)
            .start()
    }

    private fun productTitle(order: PaymentOrder): String =
        if (order.product.isTopUp) getString(R.string.wallet_top_up_title) else order.product.title

    private fun receipt(
        body: LinearLayout,
        order: PaymentOrder,
        isSummary: Boolean = false,
    ): LinearLayout {
        val context = requireContext()
        val card = body.paymentCard()
        val statusColor =
            when (order.status) {
                "paid" -> R.color.payment_status_success
                "pending", "under_review" -> R.color.payment_status_pending
                else -> R.color.profile_muted
            }
        val badge =
            context.paymentText(status(order.status)).apply {
                textSize = 12f
                setTextColor(ContextCompat.getColor(context, statusColor))
                setPadding(context.paymentDp(10), context.paymentDp(5), context.paymentDp(10), context.paymentDp(5))
                setTextIsSelectable(false)
                background =
                    GradientDrawable().apply {
                        setColor(ContextCompat.getColor(context, R.color.profile_background))
                        cornerRadius = context.paymentDp(6).toFloat()
                        setStroke(context.paymentDp(1), ContextCompat.getColor(context, statusColor))
                    }
            }
        card.addView(badge, LinearLayout.LayoutParams(-2, -2))
        card.addView(
            context.paymentText(productTitle(order), true).apply {
                textSize = if (isSummary) 16f else 18f
                setPadding(0, context.paymentDp(8), 0, context.paymentDp(4))
                setTextIsSelectable(false)
            },
        )
        card.addView(
            context.paymentText(vnd(order.amountVnd), true).apply {
                textSize = if (isSummary) 24f else 28f
                setPadding(0, 0, 0, context.paymentDp(4))
                setTextColor(ContextCompat.getColor(context, R.color.profile_accent))
                setTextIsSelectable(false)
            },
        )
        card.addView(
            View(context).apply {
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.LINE
                        setStroke(
                            context.paymentDp(1),
                            ContextCompat.getColor(context, R.color.profile_border),
                            context.paymentDp(5).toFloat(),
                            context.paymentDp(4).toFloat(),
                        )
                    }
                setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            },
            LinearLayout.LayoutParams(-1, context.paymentDp(12)),
        )
        card.addView(
            context.paymentText(order.reference).apply {
                contentDescription =
                    getString(R.string.payment_field, getString(R.string.payment_reference), order.reference)
                textSize = 12f
                typeface = Typeface.MONOSPACE
                setTextColor(ContextCompat.getColor(context, R.color.profile_muted))
                setPadding(0, context.paymentDp(4), 0, context.paymentDp(4))
                setTextIsSelectable(!isSummary)
            },
        )
        card.addView(
            context.paymentText(paymentDate(order.createdAt)).apply {
                contentDescription = getString(R.string.payment_created, paymentDate(order.createdAt))
                textSize = 12f
                setPadding(0, 0, 0, context.paymentDp(4))
                setTextColor(ContextCompat.getColor(context, R.color.profile_muted))
                setTextIsSelectable(false)
            },
        )
        return card
    }

    private fun renderWallet(
        body: LinearLayout,
        state: PaymentState,
    ) {
        val wallet = state.wallet ?: return
        body.paymentCard().apply {
            setBackgroundResource(R.drawable.bg_payment_slip_panel)
            addView(context.paymentText(getString(R.string.wallet_title)).apply { textSize = 13f })
            addView(
                context.paymentText(vnd(wallet.balanceVnd), true).apply {
                    textSize = 34f
                    setTextColor(ContextCompat.getColor(context, R.color.profile_accent))
                },
            )
        }
        if (state.creationUncertain) {
            body.addView(requireContext().paymentText(getString(R.string.wallet_top_up_uncertain)))
        } else if (wallet.topUpEnabled && state.error?.code != "CHECKOUT_DISABLED") {
            body.addView(requireContext().paymentText(getString(R.string.wallet_choose_amount), true))
            wallet.topUpAmountsVnd.chunked(2).forEach { amounts ->
                val row = LinearLayout(requireContext())
                amounts.forEach { amount ->
                    row
                        .paymentButton(vnd(amount)) {
                            MaterialAlertDialogBuilder(requireContext())
                                .setBackground(
                                    ContextCompat.getDrawable(requireContext(), R.drawable.bg_profile_account_card),
                                ).setMessage(getString(R.string.wallet_top_up_confirm, vnd(amount)))
                                .setNegativeButton(R.string.social_cancel, null)
                                .setPositiveButton(R.string.social_confirm) { _, _ -> viewModel.createTopUp(amount) }
                                .show()
                                .apply {
                                    findViewById<TextView>(android.R.id.message)?.setTextColor(
                                        ContextCompat.getColor(context, R.color.profile_text),
                                    )
                                    getButton(DialogInterface.BUTTON_POSITIVE).setTextColor(
                                        ContextCompat.getColor(context, R.color.profile_accent),
                                    )
                                    getButton(DialogInterface.BUTTON_NEGATIVE).setTextColor(
                                        ContextCompat.getColor(context, R.color.profile_muted),
                                    )
                                }
                        }.apply {
                            isEnabled = !state.isLoading
                            backgroundTintList = null
                            setBackgroundResource(R.drawable.bg_payment_slip_panel)
                            setTextColor(ContextCompat.getColor(context, R.color.profile_accent))
                            typeface = Typeface.create("serif", Typeface.BOLD)
                            textSize = 19f
                            elevation = 0f
                            layoutParams =
                                LinearLayout.LayoutParams(0, -2, 1f).apply {
                                    marginStart = requireContext().paymentDp(4)
                                    marginEnd = requireContext().paymentDp(4)
                                    topMargin = requireContext().paymentDp(8)
                                    height = requireContext().paymentDp(60)
                                }
                        }
                }
                body.addView(row)
            }
        } else {
            body.addView(requireContext().paymentText(getString(R.string.wallet_top_up_disabled)))
        }
        body.paymentButton(getString(R.string.payment_refresh)) { viewModel.refresh() }.isEnabled = !state.isLoading
    }

    private fun prices(
        body: LinearLayout,
        list: Long,
        discount: Long,
        amount: Long,
    ) {
        body.addView(requireContext().paymentText(getString(R.string.payment_list_price, vnd(list))))
        body.addView(requireContext().paymentText(getString(R.string.payment_discount, vnd(discount))))
        body.addView(requireContext().paymentText(getString(R.string.payment_total, vnd(amount)), true))
    }

    private fun refund(
        body: LinearLayout,
        order: PaymentOrder,
    ) {
        if (order.refundStatus != "none") {
            body.addView(
                requireContext().paymentText(
                    getString(
                        if (order.refundStatus ==
                            "pending"
                        ) {
                            R.string.payment_refund_pending
                        } else {
                            R.string.payment_refund_completed
                        },
                    ),
                ),
            )
        }
    }

    private fun status(status: String): String =
        getString(
            when (status) {
                "pending" -> R.string.payment_pending
                "paid" -> R.string.payment_paid
                "expired" -> R.string.payment_expired
                "cancelled" -> R.string.payment_cancelled
                else -> R.string.payment_under_review
            },
        )

    private fun listFooter(
        body: LinearLayout,
        state: PaymentState,
        empty: Boolean,
    ) {
        if (state.loaded && empty) body.addView(requireContext().paymentText(getString(R.string.social_empty)))
        if (state.hasMore) {
            body
                .paymentButton(getString(R.string.community_more_content_description)) {
                    viewModel.refresh(more = true)
                }.isEnabled = !state.isLoading
        }
        if (viewModel.currentMode != "orders") {
            body.paymentButton(getString(R.string.payment_refresh)) { viewModel.refresh() }.isEnabled = !state.isLoading
        }
    }

    private fun updateCountdown() {
        val order = viewModel.state.value.order ?: return
        val expires = order.instructions?.expiresAt ?: return
        val remaining = ((Instant.parse(expires).toEpochMilli() - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
        countdown?.text = getString(R.string.payment_countdown, remaining / 60, remaining % 60)
        if (remaining == 0L) {
            // Hide bank details locally at the deadline; only the server changes the order status.
            (countdown?.parent as? View)?.isVisible = false
            expiredNotice?.isVisible = true
        }
    }

    private fun openBook(slug: String) {
        if (showsDialog) dismiss()
        parentFragmentManager
            .beginTransaction()
            .replace(
                R.id.main_content_container,
                BookDetailFragment.newInstance(slug),
            ).addToBackStack(null)
            .commit()
    }

    companion object {
        internal const val WALLET_CHANGED = "payment_wallet_changed"
        internal const val WALLET_DIALOG = "payment_wallet_dialog"

        internal fun openModal(
            caller: Fragment,
            mode: String,
            selection: PaymentSelection?,
            reference: String?,
        ) {
            val manager = caller.parentFragmentManager
            if (!manager.isStateSaved && manager.findFragmentByTag(WALLET_DIALOG) == null) {
                newInstance(mode, selection, reference).showNow(manager, WALLET_DIALOG)
            }
        }

        fun newInstance(
            mode: String,
            selection: PaymentSelection? = null,
            reference: String? = null,
        ) = PaymentFragment().apply {
            arguments =
                Bundle().apply {
                    putString("mode", mode)
                    selection?.bookId?.let { putLong("book_id", it) }
                    putString("package_code", selection?.packageCode)
                    putString("reference", reference)
                }
        }
    }
}

internal fun Fragment.openPayment(
    mode: String,
    selection: PaymentSelection? = null,
    reference: String? = null,
) {
    if (this is PaymentFragment && showsDialog) {
        if (selection == null && mode in setOf("wallet", "orders", "order")) {
            navigateInModal(mode, reference)
            return
        }
        dismiss()
    }
    if (mode in setOf("wallet", "orders", "order") || (mode == "quote" && selection?.bookId != null)) {
        PaymentFragment.openModal(this, mode, selection, reference)
        return
    }
    val fragment = PaymentFragment.newInstance(mode, selection, reference)
    parentFragmentManager
        .beginTransaction()
        .replace(R.id.main_content_container, fragment)
        .setPrimaryNavigationFragment(fragment)
        .addToBackStack(null)
        .commit()
}
