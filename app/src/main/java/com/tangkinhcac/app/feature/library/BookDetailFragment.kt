package com.tangkinhcac.app.feature.library

import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import com.tangkinhcac.app.data.model.PaymentSelection
import com.tangkinhcac.app.feature.home.HomeFragment
import com.tangkinhcac.app.feature.payment.PaymentFragment
import com.tangkinhcac.app.feature.payment.openPayment
import com.tangkinhcac.app.feature.payment.paymentButton
import com.tangkinhcac.app.feature.payment.paymentError
import com.tangkinhcac.app.feature.payment.paymentText
import com.tangkinhcac.app.feature.payment.vnd
import kotlinx.coroutines.launch

class BookDetailFragment : Fragment(R.layout.fragment_book_detail) {
    private val viewModel: BookDetailViewModel by viewModels {
        viewModelFactory {
            initializer {
                BookDetailViewModel(
                    (requireActivity().application as TangKinhCacApplication).paymentRepository,
                    requireArguments().getString(ARG_BOOK_ID).orEmpty(),
                )
            }
        }
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        setBottomNavigationVisible(false)

        val bookId = requireArguments().getString(ARG_BOOK_ID).orEmpty()
        val book = LibrarySearchCatalog.books(resources).firstOrNull { it.id == bookId }
        if (book != null) {
            bindBook(view, book)
            bindActions(view, book)
        } else {
            view.findViewById<View>(R.id.book_detail_reviews).isVisible = false
            view.findViewById<View>(R.id.book_detail_write_review).isVisible = false
            view.findViewById<View>(R.id.book_detail_view_all_reviews).isVisible = false
            view.findViewById<View>(R.id.book_detail_rating).isVisible = false
            view.findViewById<TextView>(R.id.book_detail_title).text = ""
            view.findViewById<TextView>(R.id.book_detail_author).text = ""
            view.findViewById<TextView>(R.id.book_detail_metadata).text = ""
            view.findViewById<TextView>(R.id.book_detail_synopsis).text = ""
            view.findViewById<ImageView>(R.id.book_detail_cover).setImageResource(R.drawable.ic_library)
        }
        view.findViewById<View>(R.id.book_detail_back).setOnClickListener { parentFragmentManager.popBackStack() }
        view.findViewById<View>(R.id.book_detail_read).setOnClickListener { viewModel.refresh("read") }
        view.findViewById<View>(R.id.book_detail_listen).setOnClickListener { viewModel.refresh("listen") }
        parentFragmentManager.setFragmentResultListener(PaymentFragment.WALLET_CHANGED, viewLifecycleOwner) { _, _ ->
            viewModel.refresh()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    val panel = view.findViewById<LinearLayout>(R.id.book_detail_payment)
                    panel.removeAllViews()
                    if (state.isLoading) {
                        panel.addView(
                            requireContext().paymentText(getString(R.string.payment_access_loading)),
                        )
                    }
                    state.error?.let {
                        panel.addView(requireContext().paymentText(requireContext().paymentError(it)))
                        panel.paymentButton(getString(R.string.payment_refresh)) { viewModel.refresh() }
                    }
                    val remote = state.book
                    val locked = remote != null && !remote.canAccess
                    view.findViewById<TextView>(R.id.book_detail_unlock).apply {
                        if (locked && !isVisible) {
                            alpha = 0f
                            animate().alpha(1f).setDuration(180).start()
                        }
                        isVisible = locked
                        isEnabled = remote != null &&
                            (remote.isPurchasable || remote.book.accessLevel == "vip") &&
                            !state.isLoading
                        setText(
                            if (remote?.isPurchasable == false && remote.book.accessLevel == "vip") {
                                R.string.profile_hoi_vien_vip
                            } else {
                                R.string.payment_unlock_book
                            },
                        )
                        setOnClickListener {
                            remote?.let {
                                if (it.isPurchasable) {
                                    openPayment("quote", PaymentSelection(bookId = it.book.id))
                                } else if (it.book.accessLevel == "vip") {
                                    openPayment("vip")
                                }
                            }
                        }
                    }
                    view.findViewById<View>(R.id.book_detail_read).apply {
                        isVisible = !locked
                        isEnabled = remote?.canAccess == true && remote.hasEpub && !state.isLoading
                        alpha = if (isEnabled) 1f else 0.4f
                    }
                    view.findViewById<View>(R.id.book_detail_listen).apply {
                        isVisible = !locked
                        isEnabled = remote?.canAccess == true && remote.hasAudiobook && !state.isLoading
                        alpha = if (isEnabled) 1f else 0.4f
                    }
                    val status = view.findViewById<TextView>(R.id.book_detail_access_status)
                    val statusLabel =
                        when {
                            remote == null -> null
                            !remote.canAccess -> R.string.payment_access_locked
                            remote.isOwned || remote.accessReason == "owned" -> R.string.payment_access_owned
                            remote.accessReason == "free" -> R.string.payment_access_free
                            remote.accessReason == "vip" -> R.string.payment_access_vip
                            else -> null
                        }
                    status.isVisible = statusLabel != null
                    statusLabel?.let { status.setText(it) }
                    view.findViewById<TextView>(R.id.book_detail_purchase).apply {
                        val price =
                            remote?.let {
                                if (it.accessReason == "vip") it.vipPriceVnd ?: it.priceVnd else it.priceVnd
                            }
                        isVisible =
                            remote?.canAccess == true &&
                            remote.isPurchasable &&
                            !remote.isOwned &&
                            price != null
                        isEnabled = !state.isLoading
                        if (price != null) text = getString(R.string.payment_buy_book, vnd(price))
                        setOnClickListener {
                            remote?.let { openPayment("quote", PaymentSelection(bookId = it.book.id)) }
                        }
                    }
                    view.findViewById<View>(R.id.book_detail_vip).apply {
                        isVisible = locked && remote?.isPurchasable == true && remote.book.accessLevel == "vip"
                        isEnabled = !state.isLoading
                        setOnClickListener { openPayment("vip") }
                    }
                    if (remote != null) {
                        view.findViewById<TextView>(R.id.book_detail_title).text = remote.book.title
                        view.findViewById<TextView>(R.id.book_detail_author).text = remote.author
                        view.findViewById<TextView>(R.id.book_detail_synopsis).text = remote.synopsis
                        state.openAction?.let { action ->
                            viewModel.consumeAction()
                            if (action == "read" && remote.hasEpub) {
                                parentFragmentManager
                                    .beginTransaction()
                                    .replace(
                                        R.id.main_content_container,
                                        BookReaderFragment.newInstance(remote.book.slug, remote.book.title),
                                    ).addToBackStack(null)
                                    .commit()
                            } else if (action == "listen" && remote.hasAudiobook) {
                                (parentFragment as? HomeFragment)?.openAudiobook(
                                    remote.book.slug,
                                    remote.book.title,
                                    remote.author,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        setBottomNavigationVisible(false)
        viewModel.refresh()
    }

    override fun onDestroyView() {
        setBottomNavigationVisible(parentFragmentManager.backStackEntryCount == 0)
        super.onDestroyView()
    }

    private fun bindBook(
        root: View,
        book: LibraryBook,
    ) {
        root.findViewById<ImageView>(R.id.book_detail_cover).apply {
            setImageResource(book.coverResId)
            clipToOutline = true
        }
        root.findViewById<TextView>(R.id.book_detail_title).text = book.title
        root.findViewById<TextView>(R.id.book_detail_author).text = book.author
        root.findViewById<TextView>(R.id.book_detail_metadata).text =
            getString(
                R.string.book_detail_metadata_format,
                book.country,
                if (book.id == "truyen-kieu") {
                    getString(R.string.catalog_genre_luc_bat)
                } else {
                    book.genres.firstOrNull().orEmpty()
                },
            )
        root.findViewById<TextView>(R.id.book_detail_rating).text =
            getString(R.string.book_detail_rating_format, book.rating, book.reviewCount)
        root.findViewById<TextView>(R.id.book_detail_rating_summary).text =
            getString(R.string.book_detail_rating_summary_format, book.rating, book.reviewCount)
        root.findViewById<TextView>(R.id.book_detail_preview_comment).setText(MockBookReviews.first(book.id))
        root.findViewById<TextView>(R.id.book_detail_synopsis).text = book.synopsis
    }

    private fun bindActions(
        root: View,
        book: LibraryBook,
    ) {
        root.findViewById<ImageButton>(R.id.book_detail_back).setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        val bookmark = root.findViewById<ImageButton>(R.id.book_detail_bookmark)
        bookmark.setOnClickListener {
            bookmark.isSelected = !bookmark.isSelected
            bookmark.setImageResource(
                if (bookmark.isSelected) {
                    R.drawable.ic_community_bookmark_active
                } else {
                    R.drawable.ic_community_bookmark
                },
            )
            bookmark.contentDescription =
                getString(
                    if (bookmark.isSelected) {
                        R.string.book_detail_remove_bookmark
                    } else {
                        R.string.book_detail_add_bookmark
                    },
                )
        }

        val synopsis = root.findViewById<TextView>(R.id.book_detail_synopsis)
        val expand = root.findViewById<TextView>(R.id.book_detail_expand)
        expand.setOnClickListener {
            val isExpanded = synopsis.maxLines == Int.MAX_VALUE
            synopsis.maxLines = if (isExpanded) COLLAPSED_SYNOPSIS_LINES else Int.MAX_VALUE
            expand.setText(if (isExpanded) R.string.book_detail_read_more else R.string.book_detail_collapse)
        }

        val openReviews = View.OnClickListener { openReviews(book.id) }
        root.findViewById<View>(R.id.book_detail_rating).setOnClickListener(openReviews)
        root.findViewById<View>(R.id.book_detail_reviews).setOnClickListener(openReviews)
        root.findViewById<View>(R.id.book_detail_view_all_reviews).setOnClickListener(openReviews)
        root.findViewById<View>(R.id.book_detail_write_review).setOnClickListener {
            openReviews(book.id, openComposer = true)
        }
    }

    private fun openReviews(
        bookId: String,
        openComposer: Boolean = false,
    ) {
        val fragment = BookReviewsFragment.newInstance(bookId, openComposer)
        parentFragmentManager
            .beginTransaction()
            .replace(R.id.main_content_container, fragment)
            .setPrimaryNavigationFragment(fragment)
            .addToBackStack(null)
            .commit()
    }

    private fun setBottomNavigationVisible(isVisible: Boolean) {
        parentFragment
            ?.view
            ?.findViewById<BottomNavigationView>(R.id.bottom_navigation)
            ?.isVisible = isVisible
    }

    companion object {
        private const val ARG_BOOK_ID = "book_id"
        private const val COLLAPSED_SYNOPSIS_LINES = 3

        fun newInstance(bookId: String): BookDetailFragment =
            BookDetailFragment().apply {
                arguments = Bundle().apply { putString(ARG_BOOK_ID, bookId) }
            }
    }
}
