package com.tangkinhcac.app.feature.library

import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import com.tangkinhcac.app.data.repository.AuthRepository
import com.tangkinhcac.app.feature.home.HomeFragment

class BookDetailFragment : Fragment(R.layout.fragment_book_detail) {
    private var checkingAccess = false

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        setBottomNavigationVisible(false)

        val bookId = requireArguments().getString(ARG_BOOK_ID).orEmpty()
        val book = LibrarySearchCatalog.books(resources).firstOrNull { it.id == bookId }
        if (book == null) {
            parentFragmentManager.popBackStack()
            return
        }

        bindBook(view, book)
        bindActions(view, book)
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

        root.findViewById<View>(R.id.book_detail_read).setOnClickListener {
            openIfAllowed(book) {
                val fragment = BookReaderFragment.newInstance(book.id, book.title)
                parentFragmentManager
                    .beginTransaction()
                    .replace(R.id.main_content_container, fragment)
                    .setPrimaryNavigationFragment(fragment)
                    .addToBackStack(null)
                    .commit()
            }
        }
        root.findViewById<View>(R.id.book_detail_listen).setOnClickListener {
            openIfAllowed(book) { (parentFragment as? HomeFragment)?.openAudiobook(book.id) }
        }
    }

    // UX only, the server re-checks; fails closed offline since the EPUB cache is shared across accounts.
    // shortcut: book.isVip comes from the prototype catalog, use the API's access_level once GET /books is wired.
    private fun openIfAllowed(
        book: LibraryBook,
        open: () -> Unit,
    ) {
        if (!book.isVip) {
            open()
            return
        }
        if (checkingAccess) return
        checkingAccess = true
        // Asked on every tap so a membership change on the server applies without signing in again.
        val repository = (requireActivity().application as TangKinhCacApplication).authRepository
        repository.getCurrentUser { result ->
            activity?.runOnUiThread {
                checkingAccess = false
                if (!isResumed) return@runOnUiThread
                val message = vipAccessMessage(result)
                if (message == null) {
                    open()
                } else {
                    Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                }
            }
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

/** Null when the member may open a VIP book, otherwise the message explaining why not. */
@StringRes
internal fun vipAccessMessage(result: AuthRepository.CurrentUserResult): Int? =
    when (result) {
        is AuthRepository.CurrentUserResult.Success ->
            if (result.user.isVip) null else R.string.book_detail_vip_required
        AuthRepository.CurrentUserResult.Unauthenticated -> R.string.book_detail_sign_in_required
        is AuthRepository.CurrentUserResult.Failure -> R.string.book_detail_access_check_failed
    }
