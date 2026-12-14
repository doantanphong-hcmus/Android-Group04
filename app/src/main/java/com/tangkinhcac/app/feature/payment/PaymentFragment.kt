package com.tangkinhcac.app.feature.payment

import android.graphics.Bitmap
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.isVisible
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

class PaymentFragment : Fragment() {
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
        header.paymentButton(getString(R.string.profile_quay_lai)) { parentFragmentManager.popBackStack() }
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
        (parentFragment as? HomeFragment)?.setProfileNavigationVisible(false)
    }

    override fun onDestroyView() {
        countdown = null
        qrBitmap = null
        qrPayload = null
        (parentFragment as? HomeFragment)?.setProfileNavigationVisible(parentFragmentManager.backStackEntryCount == 0)
        super.onDestroyView()
    }

    private fun render(
        body: LinearLayout,
        state: PaymentState,
    ) {
        body.removeAllViews()
        countdown = null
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
            if (error.code == "BOOK_ALREADY_OWNED") {
                body.paymentButton(getString(R.string.payment_owned_books)) { openPayment("library") }
            }
        }
        if (state.isLoading) body.addView(requireContext().paymentText(getString(R.string.social_loading)))
        val order = state.order
        when {
            order != null -> renderOrder(body, order, state)
            requireArguments().getString("mode") == "quote" -> renderQuote(body, state)
            requireArguments().getString("mode") == "vip" -> renderVip(body, state)
            requireArguments().getString("mode") == "orders" -> {
                body.addView(requireContext().paymentText(getString(R.string.payment_history), true))
                state.orders.forEach { item ->
                    val card = body.paymentCard()
                    card.addView(requireContext().paymentText(item.product.title, true))
                    card.addView(
                        requireContext().paymentText(
                            "${vnd(item.amountVnd)} · ${status(item.status)}\n${paymentDate(item.createdAt)}",
                        ),
                    )
                    refund(card, item)
                    card.paymentButton(item.reference) { openPayment("order", reference = item.reference) }
                }
                listFooter(body, state, state.orders.isEmpty())
            }
            requireArguments().getString("mode") == "library" -> {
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
        val quote = state.quote ?: return
        body.addView(requireContext().paymentText(getString(R.string.payment_review), true))
        body.addView(requireContext().paymentText(quote.product.title, true))
        prices(body, quote.listPriceVnd, quote.discountVnd, quote.amountVnd)
        body.addView(requireContext().paymentText(quote.benefits))
        quote.durationDays?.let { body.addView(requireContext().paymentText(getString(R.string.payment_days, it))) }
        if (quote.product.type == "vip_package") {
            body.addView(
                requireContext().paymentText(
                    getString(
                        R.string.payment_projected_dates,
                        paymentDate(quote.startsAt),
                        paymentDate(quote.expiresAt),
                    ),
                ),
            )
            body.addView(requireContext().paymentText(getString(R.string.payment_vip_benefits)))
            body.addView(requireContext().paymentText(getString(R.string.payment_no_auto_renew)))
        }
        if (state.creationUncertain) {
            body.addView(requireContext().paymentText(getString(R.string.payment_do_not_pay_again)))
        }
        body.paymentButton(getString(R.string.payment_create)) { viewModel.createOrder() }.isEnabled =
            !state.isLoading &&
            state.error == null &&
            !state.creationUncertain
        body.paymentButton(getString(R.string.payment_history)) { openPayment("orders") }
        if (state.error?.code == "BOOK_ALREADY_OWNED") {
            body.paymentButton(getString(R.string.payment_owned_books)) { openPayment("library") }
        }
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
        body.addView(requireContext().paymentText(status(order.status), true))
        body.addView(requireContext().paymentText(order.product.title, true))
        body.paymentCopy(getString(R.string.payment_reference), order.reference)
        prices(body, order.listPriceVnd, order.discountVnd, order.amountVnd)
        body.addView(requireContext().paymentText(getString(R.string.payment_created, paymentDate(order.createdAt))))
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
        if (instructions != null && PaymentViewModel.canShowInstructions(order, System.currentTimeMillis())) {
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
            if (qrPayload == instructions.qrPayload && qrBitmap != null) {
                image.setImageBitmap(qrBitmap)
            } else {
                viewLifecycleOwner.lifecycleScope.launch {
                    val bitmap =
                        runCatching {
                            withContext(
                                Dispatchers.Default,
                            ) { paymentQr(instructions.qrPayload, 640) }
                        }.getOrNull()
                    if (bitmap != null) {
                        qrPayload = instructions.qrPayload
                        qrBitmap = bitmap
                        image.setImageBitmap(bitmap)
                    }
                }
            }
            card.addView(requireContext().paymentText(instructions.bankName, true))
            card.paymentCopy(getString(R.string.payment_account_name), instructions.accountName)
            card.paymentCopy(getString(R.string.payment_account_number), instructions.accountNumber)
            card.paymentCopy(getString(R.string.payment_amount), instructions.amountVnd.toString())
            card.paymentCopy(getString(R.string.payment_transfer_content), instructions.transferContent)
            countdown = requireContext().paymentText("").also { card.addView(it) }
            updateCountdown()
        } else if (order.status == "pending" || order.status == "expired") {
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
            if (order.status == "paid" && fulfilment.revokedAt == null) {
                body.paymentButton(getString(R.string.payment_open_purchase)) {
                    val book = order.product.book
                    if (book != null) openBook(book.slug) else openPayment("vip")
                }
            }
        }
        body.paymentButton(getString(R.string.payment_refresh)) { viewModel.refresh() }.isEnabled = !state.isLoading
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
                    ) { _, _ -> openPayment("quote", order.product.selection) }
                    .show()
            }
        }
        body.paymentButton(getString(R.string.payment_history)) { openPayment("orders") }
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
        body.paymentButton(getString(R.string.payment_refresh)) { viewModel.refresh() }.isEnabled = !state.isLoading
    }

    private fun updateCountdown() {
        val order = viewModel.state.value.order ?: return
        val expires = order.instructions?.expiresAt ?: return
        val remaining = ((Instant.parse(expires).toEpochMilli() - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
        countdown?.text = getString(R.string.payment_countdown, remaining / 60, remaining % 60)
        if (remaining == 0L) {
            // Hide bank details locally at the deadline; only the server changes the order status.
            (countdown?.parent as? View)?.isVisible = false
        }
    }

    private fun openBook(slug: String) {
        parentFragmentManager
            .beginTransaction()
            .replace(
                R.id.main_content_container,
                BookDetailFragment.newInstance(slug),
            ).addToBackStack(null)
            .commit()
    }

    companion object {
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
    val fragment = PaymentFragment.newInstance(mode, selection, reference)
    parentFragmentManager
        .beginTransaction()
        .replace(R.id.main_content_container, fragment)
        .setPrimaryNavigationFragment(fragment)
        .addToBackStack(null)
        .commit()
}
