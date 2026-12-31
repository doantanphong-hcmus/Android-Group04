package com.tangkinhcac.app.feature.library

import android.os.Bundle
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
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
import com.tangkinhcac.app.data.model.BookProgress
import com.tangkinhcac.app.data.model.ProgressKind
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
    private val notesViewModel: ReadingNotesViewModel by viewModels {
        viewModelFactory {
            initializer {
                ReadingNotesViewModel(
                    (requireActivity().application as TangKinhCacApplication).readingNoteRepository,
                )
            }
        }
    }
    private val historyViewModel: LibraryHistoryViewModel by viewModels {
        viewModelFactory {
            initializer {
                LibraryHistoryViewModel(
                    (requireActivity().application as TangKinhCacApplication).progressRepository,
                )
            }
        }
    }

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
        view.findViewById<View>(R.id.library_back_to_collections).setOnClickListener { select("owned") }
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
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                historyViewModel.state.collect { if (section == "history") render(view, viewModel.state.value) }
            }
        }
        if (section == "history") historyViewModel.select(historyViewModel.state.value.kind)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                notesViewModel.state.collect { if (section == "bookmarks") render(view, viewModel.state.value) }
            }
        }
        viewModel.start("library", null, null)
        render(view, viewModel.state.value)
    }

    override fun onResume() {
        super.onResume()
        if (viewModel.state.value.loaded) viewModel.refresh()
        if (section == "bookmarks") notesViewModel.refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("library_section", section)
        super.onSaveInstanceState(outState)
    }

    private fun select(key: String) {
        section = key
        if (section == "history") historyViewModel.select(historyViewModel.state.value.kind)
        if (section == "bookmarks") notesViewModel.refresh()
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
        root.findViewById<View>(R.id.library_back_to_collections).isVisible =
            section !in setOf("owned", "playlist", "combo")
        root.findViewById<TextView>(R.id.library_section_title).setText(
            if (section in setOf("owned", "playlist", "combo")) {
                R.string.personal_library_collections
            } else {
                titles.getValue(section)
            },
        )
        val tabs = root.findViewById<LinearLayout>(R.id.library_collection_tabs)
        tabs.isVisible = section != "bookmarks"
        tabs.removeAllViews()
        val tabKeys = if (section == "history") listOf("reading", "listening") else listOf("owned", "playlist", "combo")
        tabKeys.forEach { key ->
            val kind = if (key == "reading") ProgressKind.READING else ProgressKind.LISTENING
            val title =
                when (key) {
                    "reading" -> R.string.library_history_reading
                    "listening" -> R.string.library_history_listening
                    else -> titles.getValue(key)
                }
            tabs.addView(
                requireContext().paymentText(getString(title)).apply {
                    setTextIsSelectable(false)
                    isSelected = if (section == "history") historyViewModel.state.value.kind == kind else section == key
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
                    setOnClickListener {
                        if (section == "history") historyViewModel.select(kind) else select(key)
                    }
                },
                LinearLayout.LayoutParams(-2, -2).apply { marginEnd = requireContext().paymentDp(8) },
            )
        }
        val content = root.findViewById<LinearLayout>(R.id.library_collection_content)
        content.removeAllViews()
        if (section == "history") {
            renderHistory(content, historyViewModel.state.value)
            return
        }
        if (section == "bookmarks") {
            renderNotes(content, notesViewModel.state.value)
            return
        }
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

    private fun renderNotes(
        content: LinearLayout,
        state: ReadingNotesState,
    ) {
        if (state.isLoading) content.addView(requireContext().paymentText(getString(R.string.social_loading)))
        if (state.hasError) {
            content.addView(requireContext().paymentText(getString(R.string.reading_note_load_error)))
            content.paymentButton(getString(R.string.reader_retry)) { notesViewModel.refresh() }
        }
        if (!state.isLoading && !state.hasError && state.entries.isEmpty()) {
            content.paymentCard().apply {
                addView(context.paymentText(getString(R.string.reading_note_empty), true))
                addView(context.paymentText(getString(R.string.reading_note_empty_hint)))
            }
        }
        state.entries.forEach { note ->
            content.paymentCard().apply {
                addView(context.paymentText(note.bookTitle.ifBlank { note.bookId }, true))
                addView(context.paymentText(note.chapterTitle).apply { textSize = 13f })
                addView(
                    context.paymentText(note.quote).apply {
                        typeface = android.graphics.Typeface.create("serif", android.graphics.Typeface.ITALIC)
                        maxLines = 6
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        setTextColor(ContextCompat.getColor(context, R.color.profile_accent))
                    },
                )
                if (note.note.isNotBlank()) addView(context.paymentText(note.note))
                addView(
                    context.paymentText(DateUtils.getRelativeTimeSpanString(note.updatedAt).toString()).apply {
                        textSize = 12f
                    },
                )
                paymentButton(getString(R.string.reading_note_open)) {
                    val fragment = BookReaderFragment.newInstance(note.bookId, note.bookTitle, noteId = note.id)
                    parentFragmentManager
                        .beginTransaction()
                        .replace(R.id.main_content_container, fragment)
                        .setPrimaryNavigationFragment(fragment)
                        .addToBackStack(null)
                        .commit()
                }
                paymentButton(getString(R.string.reading_note_edit)) {
                    if (childFragmentManager.findFragmentByTag(ReadingNoteDialog.TAG) == null) {
                        ReadingNoteDialog
                            .newInstance(note, existing = true)
                            .show(childFragmentManager, ReadingNoteDialog.TAG)
                    }
                }
            }
        }
        if (state.hasMore) {
            content.paymentButton(getString(R.string.community_more_content_description)) { notesViewModel.more() }
        }
    }

    private fun renderHistory(
        content: LinearLayout,
        state: LibraryHistoryState,
    ) {
        if (state.isLoading) content.addView(requireContext().paymentText(getString(R.string.social_loading)))
        if (state.hasSaveError) {
            content.addView(
                requireContext().paymentText(getString(R.string.library_progress_save_error)),
            )
        }
        if (state.hasError) {
            content.addView(requireContext().paymentText(getString(R.string.library_history_error)))
            content.paymentButton(getString(R.string.reader_retry)) { historyViewModel.refresh() }
        }
        if (!state.isLoading && !state.hasError && state.entries.isEmpty()) {
            content.paymentCard().addView(
                requireContext().paymentText(
                    getString(
                        if (state.kind == ProgressKind.READING) {
                            R.string.library_history_empty_reading
                        } else {
                            R.string.library_history_empty_listening
                        },
                    ),
                ),
            )
        }
        state.entries.forEach { entry ->
            content.paymentCard().apply {
                val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                val cover = LibrarySearchCatalog.books(resources).firstOrNull { it.id == entry.bookId }?.coverResId
                row.addView(
                    ImageView(context).apply {
                        setImageResource(cover ?: R.drawable.ic_library)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        contentDescription = null
                    },
                    LinearLayout.LayoutParams(context.paymentDp(54), context.paymentDp(80)),
                )
                row.addView(
                    LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(context.paymentDp(12), 0, 0, 0)
                        addView(context.paymentText(entry.title.ifBlank { entry.bookId }, true))
                        val position =
                            if (entry.kind == ProgressKind.READING) {
                                getString(
                                    R.string.library_history_read_position,
                                    entry.chapterTitle,
                                    (entry.fraction * 100).toInt(),
                                )
                            } else {
                                getString(
                                    R.string.library_history_listen_position,
                                    entry.chapterTitle,
                                    DateUtils.formatElapsedTime(entry.position / 1000),
                                    DateUtils.formatElapsedTime(
                                        entry.duration / 1000,
                                    ),
                                )
                            }
                        addView(
                            context.paymentText(
                                if (entry.completed) getString(R.string.library_history_completed) else position,
                            ),
                        )
                        addView(context.paymentText(DateUtils.getRelativeTimeSpanString(entry.updatedAt).toString()))
                    },
                    LinearLayout.LayoutParams(0, -2, 1f),
                )
                addView(row)
                addView(
                    ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                        max = 1000
                        progress = (entry.fraction * 1000).toInt()
                        progressTintList =
                            android.content.res.ColorStateList.valueOf(
                                ContextCompat.getColor(context, R.color.library_accent),
                            )
                    },
                    LinearLayout.LayoutParams(-1, context.paymentDp(8)),
                )
                val action =
                    when {
                        entry.kind == ProgressKind.READING && entry.completed -> R.string.library_history_read_again
                        entry.kind == ProgressKind.READING -> R.string.library_history_continue_reading
                        entry.completed -> R.string.library_history_listen_again
                        else -> R.string.library_history_continue_listening
                    }
                paymentButton(getString(action)) { continueBook(entry) }
            }
        }
        if (state.hasMore) {
            content.paymentButton(getString(R.string.community_more_content_description)) {
                historyViewModel.more()
            }
        }
    }

    private fun continueBook(entry: BookProgress) {
        if (entry.kind == ProgressKind.LISTENING) {
            (parentFragment as? HomeFragment)?.openAudiobook(entry.bookId, entry.title)
        } else {
            val fragment = BookReaderFragment.newInstance(entry.bookId, entry.title, restart = entry.completed)
            parentFragmentManager
                .beginTransaction()
                .replace(R.id.main_content_container, fragment)
                .setPrimaryNavigationFragment(fragment)
                .addToBackStack(null)
                .commit()
        }
    }
}
