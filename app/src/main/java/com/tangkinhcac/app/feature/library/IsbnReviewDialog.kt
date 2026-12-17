package com.tangkinhcac.app.feature.library

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.navOptions
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import com.tangkinhcac.app.data.repository.IsbnLookupRepository.Reason
import kotlinx.coroutines.launch
import java.util.Locale

class IsbnReviewDialog : BottomSheetDialogFragment(R.layout.dialog_isbn_review) {
    private var browser: WebView? = null
    private val viewModel: IsbnLookupViewModel by viewModels {
        viewModelFactory {
            initializer {
                IsbnLookupViewModel((requireActivity().application as TangKinhCacApplication).isbnLookupRepository)
            }
        }
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<View>(R.id.isbn_review_close).setOnClickListener { dismiss() }
        view.findViewById<TextView>(R.id.isbn_review_scanned_code).apply {
            val code = arguments?.getString("scanned_code").orEmpty()
            isVisible = code.isNotEmpty()
            text = getString(R.string.isbn_scan_result, code.take(256))
        }
        val web = view.findViewById<WebView>(R.id.isbn_review_web)
        browser = web
        web.setBackgroundColor(ContextCompat.getColor(requireContext(), R.color.profile_background))
        web.settings.apply {
            javaScriptEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            domStorageEnabled = false
            setSupportZoom(false)
        }
        web.webViewClient =
            object : WebViewClient() {
                override fun onPageFinished(
                    view: WebView?,
                    url: String?,
                ) {
                    if (browser !== web ||
                        !isAdded ||
                        this@IsbnReviewDialog.view == null ||
                        viewModel.state.value.result == null
                    ) {
                        return
                    }
                    web.isVisible = true
                    web.alpha = 0f
                    web.translationY = 16 * resources.displayMetrics.density
                    web
                        .animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setDuration(220L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean = true
            }
        val status = view.findViewById<TextView>(R.id.isbn_review_status)
        status.isVisible = true
        val input = view.findViewById<EditText>(R.id.isbn_lookup_input)
        if (savedInstanceState == null) input.setText(arguments?.getString("scanned_code").orEmpty())
        val submit = view.findViewById<Button>(R.id.isbn_lookup_submit)
        submit.setOnClickListener {
            if (viewModel.state.value.error == Reason.UNAUTHENTICATED) {
                val host =
                    requireActivity()
                        .supportFragmentManager
                        .findFragmentById(R.id.main_nav_host) as NavHostFragment
                dismiss()
                host.navController.navigate(
                    R.id.loginFragment,
                    null,
                    navOptions { popUpTo(R.id.homeFragment) { inclusive = true } },
                )
            } else {
                viewModel.lookup(input.text.toString())
            }
        }
        view.findViewById<View>(R.id.isbn_lookup_rescan).setOnClickListener {
            dismiss()
            IsbnScannerDialog().show(parentFragmentManager, IsbnScannerDialog.TAG)
        }
        val labels =
            mapOf(
                "intro" to getString(R.string.isbn_review_intro),
                "reviews" to getString(R.string.isbn_review_readers),
                "praise" to getString(R.string.isbn_review_praise),
                "criticism" to getString(R.string.isbn_review_criticism),
                "edition_notes" to getString(R.string.isbn_review_edition),
                "limitations" to getString(R.string.isbn_review_limitations),
                "verbatim" to getString(R.string.isbn_review_verbatim),
                "abridged" to getString(R.string.isbn_review_abridged),
                "translated" to getString(R.string.isbn_review_translated),
                "translated_abridged" to getString(R.string.isbn_review_translated_abridged),
                "ai_inference" to getString(R.string.isbn_review_inference),
                "not_found" to getString(R.string.isbn_lookup_not_found),
                "no_reviews" to getString(R.string.isbn_lookup_no_reviews),
                "editorial_review" to getString(R.string.isbn_source_editorial),
                "reader_review" to getString(R.string.isbn_source_reader),
                "publisher_description" to getString(R.string.isbn_source_publisher),
                "book_metadata" to getString(R.string.isbn_source_metadata),
            )
        val colors =
            mapOf(
                "background" to R.color.profile_background,
                "surface" to R.color.profile_surface,
                "text" to R.color.profile_text,
                "muted" to R.color.profile_muted,
                "accent" to R.color.profile_accent,
                "border" to R.color.profile_border,
                "panel" to R.color.profile_panel,
            ).mapValues { (_, resource) ->
                String.format(Locale.ROOT, "#%06X", ContextCompat.getColor(requireContext(), resource) and 0xFFFFFF)
            }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    input.isEnabled = !state.isLoading
                    submit.isEnabled = !state.isLoading && state.retryAfterSeconds == 0
                    submit.text =
                        if (state.retryAfterSeconds > 0) {
                            resources.getQuantityString(
                                R.plurals.isbn_lookup_wait,
                                state.retryAfterSeconds,
                                state.retryAfterSeconds,
                            )
                        } else {
                            getString(
                                if (state.error == Reason.UNAUTHENTICATED) {
                                    R.string.isbn_lookup_login
                                } else {
                                    R.string.isbn_lookup_submit
                                },
                            )
                        }
                    status.isVisible = state.isLoading || state.error != null
                    view.findViewById<View>(R.id.isbn_review_progress).isVisible = state.isLoading
                    status.setText(
                        when (state.error) {
                            Reason.INVALID_ISBN -> R.string.isbn_lookup_invalid
                            Reason.UNAUTHENTICATED -> R.string.isbn_lookup_auth
                            Reason.RATE_LIMITED -> R.string.isbn_lookup_rate_limit
                            Reason.UNAVAILABLE -> R.string.isbn_lookup_unavailable
                            Reason.TIMEOUT -> R.string.isbn_lookup_timeout
                            Reason.NETWORK -> R.string.isbn_lookup_network
                            Reason.INVALID_RESPONSE -> R.string.isbn_lookup_response_error
                            Reason.SERVER_ERROR -> R.string.isbn_lookup_server_error
                            Reason.UNEXPECTED_RESPONSE -> R.string.isbn_lookup_unexpected_response
                            null -> R.string.isbn_lookup_loading
                        },
                    )
                    view.findViewById<TextView>(R.id.isbn_review_request_id).apply {
                        isVisible = state.error != null && state.requestId != null
                        text = state.requestId?.let { getString(R.string.isbn_lookup_request_id, it) }
                    }
                    web.animate().cancel()
                    web.isVisible = false
                    state.result?.let {
                        web.loadDataWithBaseURL(
                            "https://isbn-result.invalid/",
                            IsbnReviewHtml.render(it, labels, colors),
                            "text/html",
                            "UTF-8",
                            null,
                        )
                    }
                }
            }
        }
        viewModel.start(arguments?.getString("scanned_code").orEmpty())
    }

    override fun onStart() {
        super.onStart()
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            maxWidth = (640 * resources.displayMetrics.density).toInt()
            peekHeight = (resources.displayMetrics.heightPixels * 0.9f).toInt()
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
            isDraggable = false
        }
        view?.layoutParams =
            view?.layoutParams?.apply {
                height = (resources.displayMetrics.heightPixels * 0.9f).toInt()
            }
    }

    override fun onDestroyView() {
        browser?.apply {
            animate().cancel()
            stopLoading()
            (parent as? ViewGroup)?.removeView(this)
            destroy()
        }
        browser = null
        super.onDestroyView()
    }

    companion object {
        const val TAG = "IsbnReviewDialog"

        fun newInstance(scannedCode: String): IsbnReviewDialog =
            IsbnReviewDialog().apply {
                arguments = Bundle().apply { putString("scanned_code", scannedCode) }
            }
    }
}
