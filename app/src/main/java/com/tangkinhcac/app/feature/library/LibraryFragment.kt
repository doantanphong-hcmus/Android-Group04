package com.tangkinhcac.app.feature.library

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import com.tangkinhcac.app.feature.home.HomeFragment
import com.tangkinhcac.app.feature.payment.PaymentState
import com.tangkinhcac.app.feature.payment.PaymentViewModel
import com.tangkinhcac.app.feature.payment.paymentButton
import com.tangkinhcac.app.feature.payment.paymentCard
import com.tangkinhcac.app.feature.payment.paymentDp
import com.tangkinhcac.app.feature.payment.paymentError
import com.tangkinhcac.app.feature.payment.paymentText
import kotlinx.coroutines.launch

/** Personal collections; discovery lives on the Home tab. */
class LibraryFragment : Fragment(R.layout.fragment_personal_library) {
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
    private var section = "owned"

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        childFragmentManager.setFragmentResultListener(IsbnScannerDialog.RESULT, viewLifecycleOwner) { _, result ->
            if (childFragmentManager.findFragmentByTag(IsbnReviewDialog.TAG) == null) {
                IsbnReviewDialog
                    .newInstance(result.getString(IsbnScannerDialog.CODE).orEmpty())
                    .show(childFragmentManager, IsbnReviewDialog.TAG)
            }
        }
        view.findViewById<View>(R.id.library_scan_button).setOnClickListener {
            if (childFragmentManager.findFragmentByTag(IsbnScannerDialog.TAG) == null &&
                childFragmentManager.findFragmentByTag(IsbnReviewDialog.TAG) == null
            ) {
                IsbnScannerDialog().showNow(childFragmentManager, IsbnScannerDialog.TAG)
            }
        }
        section = savedInstanceState?.getString("library_section") ?: section
        val shortcuts = view.findViewById<LinearLayout>(R.id.library_shortcuts)
        listOf(
            Triple("history", R.string.personal_library_history, R.drawable.ic_profile_book),
            Triple("downloads", R.string.personal_library_downloads, R.drawable.ic_library_download),
            Triple("bookmarks", R.string.profile_danh_dau, R.drawable.ic_community_bookmark),
            Triple("favorites", R.string.personal_library_favorites, R.drawable.ic_community_like),
        ).forEach { (key, title, icon) ->
            shortcuts.addView(
                LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    contentDescription = getString(title)
                    isFocusable = true
                    addView(
                        ImageView(context).apply {
                            setImageResource(icon)
                            background = ContextCompat.getDrawable(context, R.drawable.bg_community_circle)
                            val inset = context.paymentDp(14)
                            setPadding(inset, inset, inset, inset)
                        },
                        LinearLayout.LayoutParams(context.paymentDp(52), context.paymentDp(52)),
                    )
                    addView(
                        context.paymentText(getString(title)).apply {
                            setTextIsSelectable(false)
                            isClickable = false
                            isFocusable = false
                            textSize = 12f
                            gravity = Gravity.CENTER
                        },
                    )
                    setOnClickListener { select(key) }
                },
                LinearLayout.LayoutParams(0, -2, 1f),
            )
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(view, it) }
            }
        }
        viewModel.start("library", null, null)
        render(view, viewModel.state.value)
    }

    override fun onResume() {
        super.onResume()
        if (viewModel.state.value.loaded) viewModel.refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("library_section", section)
        super.onSaveInstanceState(outState)
    }

    private fun select(key: String) {
        section = key
        view?.let { render(it, viewModel.state.value) }
    }

    private fun render(
        root: View,
        state: PaymentState,
    ) {
        val titles =
            mapOf(
                "owned" to R.string.payment_owned_books,
                "playlist" to R.string.personal_library_playlists,
                "combo" to R.string.personal_library_combos,
                "history" to R.string.personal_library_history,
                "downloads" to R.string.personal_library_downloads,
                "bookmarks" to R.string.profile_danh_dau,
                "favorites" to R.string.personal_library_favorites,
            )
        root.findViewById<TextView>(R.id.library_section_title).setText(
            if (section in setOf("owned", "playlist", "combo")) {
                R.string.personal_library_collections
            } else {
                titles.getValue(section)
            },
        )
        val tabs = root.findViewById<LinearLayout>(R.id.library_collection_tabs)
        tabs.removeAllViews()
        listOf("owned", "playlist", "combo").forEach { key ->
            tabs.addView(
                requireContext().paymentText(getString(titles.getValue(key))).apply {
                    setTextIsSelectable(false)
                    isSelected = section == key
                    isFocusable = true
                    textSize = 13f
                    setPadding(
                        context.paymentDp(14),
                        context.paymentDp(12),
                        context.paymentDp(14),
                        context.paymentDp(12),
                    )
                    setBackgroundResource(
                        if (isSelected) R.drawable.bg_library_chip_selected else R.drawable.bg_library_chip,
                    )
                    setTextColor(
                        ContextCompat.getColor(
                            context,
                            if (isSelected) android.R.color.white else R.color.profile_text,
                        ),
                    )
                    setOnClickListener { select(key) }
                },
                LinearLayout.LayoutParams(-2, -2).apply { marginEnd = requireContext().paymentDp(8) },
            )
        }
        val content = root.findViewById<LinearLayout>(R.id.library_collection_content)
        content.removeAllViews()
        // shortcut: collection APIs are absent from the Guide, connect each section when its contract is published.
        if (section != "owned") {
            content.paymentCard().apply {
                addView(context.paymentText(getString(R.string.personal_library_in_progress), true))
                addView(context.paymentText(getString(R.string.personal_library_collection_unavailable)))
                paymentButton(getString(R.string.payment_owned_books)) { select("owned") }
            }
            return
        }
        if (state.isLoading) content.addView(requireContext().paymentText(getString(R.string.social_loading)))
        state.error?.let { failure ->
            content.addView(requireContext().paymentText(requireContext().paymentError(failure)))
            content.paymentButton(getString(R.string.payment_refresh)) { viewModel.refresh() }
        }
        state.library.forEach { owned ->
            content.paymentCard().apply {
                addView(context.paymentText(owned.book.title, true))
                addView(context.paymentText(getString(R.string.payment_access_owned)))
                paymentButton(getString(R.string.profile_doc_nghe)) {
                    val fragment = BookDetailFragment.newInstance(owned.book.slug)
                    parentFragmentManager
                        .beginTransaction()
                        .replace(R.id.main_content_container, fragment)
                        .setPrimaryNavigationFragment(fragment)
                        .addToBackStack(null)
                        .commit()
                }
            }
        }
        if (state.loaded && !state.isLoading && state.error == null && state.library.isEmpty()) {
            content.paymentCard().apply {
                addView(context.paymentText(getString(R.string.personal_library_empty_owned), true))
                addView(context.paymentText(getString(R.string.personal_library_owned_hint)))
                paymentButton(getString(R.string.personal_library_discover)) {
                    (parentFragment as? HomeFragment)?.openCatalog()
                }
            }
        }
        if (state.hasMore) {
            content
                .paymentButton(getString(R.string.community_more_content_description)) { viewModel.refresh(true) }
                .isEnabled = !state.isLoading
        }
    }
}
