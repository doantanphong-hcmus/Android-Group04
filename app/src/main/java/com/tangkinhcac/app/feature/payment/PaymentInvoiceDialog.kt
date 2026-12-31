package com.tangkinhcac.app.feature.payment

import android.content.Context
import android.os.Bundle
import android.print.PrintAttributes
import android.print.PrintJob
import android.print.PrintManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import kotlinx.coroutines.launch

class PaymentInvoiceDialog : BottomSheetDialogFragment() {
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
    private var browser: WebView? = null
    private var printJob: PrintJob? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View =
        requireContext().paymentColumn().apply {
            setPadding(context.paymentDp(16), context.paymentDp(8), context.paymentDp(16), context.paymentDp(16))
            setBackgroundResource(R.color.profile_background)
        }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        val context = requireContext()
        val root = view as LinearLayout
        val header = LinearLayout(context).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
        header.addView(
            context.paymentText(getString(R.string.payment_invoice_title), true),
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        header.addView(
            ImageButton(context).apply {
                setImageResource(R.drawable.ic_community_close)
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                contentDescription = getString(R.string.social_close)
                setOnClickListener { dismiss() }
            },
            LinearLayout.LayoutParams(context.paymentDp(48), context.paymentDp(48)),
        )
        root.addView(header)
        val status = context.paymentText(getString(R.string.social_loading)).apply { textSize = 13f }
        root.addView(status)
        val retry = root.paymentButton(getString(R.string.payment_refresh)) { viewModel.refresh() }
        retry.isVisible = false
        val web = WebView(context)
        browser = web
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        web.setBackgroundColor(ContextCompat.getColor(context, R.color.profile_background))
        web.settings.apply {
            javaScriptEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            domStorageEnabled = false
        }
        var pageReady = false
        val print =
            root.paymentButton(getString(R.string.payment_invoice_print)) {
                val state = viewModel.state.value
                if (!pageReady || state.isLoading || state.error != null || state.order?.status != "paid") {
                    return@paymentButton
                }
                runCatching {
                    check(printJob?.let { it.isCompleted || it.isCancelled || it.isFailed } != false)
                    val manager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
                    val name = "TKC-${state.order.reference}"
                    printJob =
                        manager.print(
                            name,
                            web.createPrintDocumentAdapter(name),
                            PrintAttributes
                                .Builder()
                                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                                .build(),
                        )
                }.onFailure {
                    Toast.makeText(context, R.string.payment_invoice_print_error, Toast.LENGTH_SHORT).show()
                }
            }
        print.isEnabled = false
        web.webViewClient =
            object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean = true

                override fun onPageFinished(
                    view: WebView?,
                    url: String?,
                ) {
                    if (browser !== web || !isAdded) return
                    pageReady = true
                    val state = viewModel.state.value
                    print.isEnabled = !state.isLoading && state.error == null && state.order?.status == "paid"
                }
            }
        viewModel.start("order", null, requireArguments().getString("reference"))
        var displayed: String? = null
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    val order = state.order
                    val ready = order?.status == "paid" && state.error == null
                    status.isVisible = state.isLoading || state.error != null || !ready
                    status.text =
                        when {
                            state.error != null -> context.paymentError(state.error)
                            state.isLoading -> getString(R.string.social_loading)
                            else -> getString(R.string.payment_invoice_error)
                        }
                    retry.isVisible = state.error != null
                    retry.isEnabled = !state.isLoading
                    web.isVisible = ready
                    print.isEnabled = ready && pageReady && !state.isLoading
                    if (ready) {
                        val html = PaymentInvoiceHtml.render(order, invoiceLabels())
                        if (html != displayed) {
                            displayed = html
                            pageReady = false
                            print.isEnabled = false
                            web.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    override fun onStart() {
        super.onStart()
        val sheet = dialog as? BottomSheetDialog ?: return
        view?.apply {
            layoutParams = layoutParams.apply { height = ViewGroup.LayoutParams.MATCH_PARENT }
        }
        (view?.parent as? View)?.apply {
            layoutParams = layoutParams.apply { height = (resources.displayMetrics.heightPixels * 0.9f).toInt() }
            clipToOutline = true
        }
        sheet.behavior.skipCollapsed = true
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
    }

    override fun onDestroyView() {
        browser?.let {
            (it.parent as? ViewGroup)?.removeView(it)
            it.stopLoading()
            it.destroy()
        }
        browser = null
        super.onDestroyView()
    }

    private fun invoiceLabels(): Map<String, String> =
        mapOf(
            "brand" to getString(R.string.app_name),
            "title" to getString(R.string.payment_invoice_title),
            "method" to getString(R.string.payment_invoice_method),
            "reference" to getString(R.string.payment_reference),
            "created" to getString(R.string.payment_created, "").trim().trimEnd(':'),
            "paid_at" to getString(R.string.payment_paid_at, "").trim().trimEnd(':'),
            "item" to getString(R.string.payment_invoice_item),
            "quantity" to getString(R.string.payment_invoice_quantity),
            "unit_price" to getString(R.string.payment_invoice_unit_price),
            "line_total" to getString(R.string.payment_invoice_line_total),
            "discount" to getString(R.string.payment_discount_label),
            "total" to getString(R.string.payment_total_label),
            "paid" to getString(R.string.payment_paid),
            "notice" to getString(R.string.payment_invoice_notice),
            "top_up" to getString(R.string.wallet_top_up_title),
            "refund_pending" to getString(R.string.payment_refund_pending),
            "refund_completed" to getString(R.string.payment_refund_completed),
        )

    companion object {
        fun newInstance(reference: String) =
            PaymentInvoiceDialog().apply {
                arguments = Bundle().apply { putString("reference", reference) }
            }
    }
}
