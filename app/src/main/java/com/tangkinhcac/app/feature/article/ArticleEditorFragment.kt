package com.tangkinhcac.app.feature.article

import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.Spanned
import android.text.format.DateFormat
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.tangkinhcac.app.R
import com.tangkinhcac.app.feature.community.communityConfirm
import com.tangkinhcac.app.feature.community.communityRecover
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Date

class ArticleEditorFragment : Fragment(R.layout.fragment_article_editor) {
    /** The published article to change, null to write a new one. */
    private val articleId get() = arguments?.getLong(ArticleReaderFragment.ARG_ARTICLE_ID)?.takeIf { it > 0 }
    private val viewModel: ArticleEditorViewModel by viewModels {
        ArticleEditorViewModel.factory(articleRepository, articleId)
    }
    private val pickCover =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) readImage(uri, viewModel::cover)
        }
    private val pickImage =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri !=
                null
            ) {
                readImage(uri) { name ->
                    edit {
                        text,
                        _,
                        end,
                        ->
                        ArticleMarkup.insertLine(text, end, "![]($name)")
                    }
                }
            }
        }

    // shortcut: thumbnails decode on the main thread once per picture; move to a background loader if bodies get many.
    private val thumbnails = mutableMapOf<String, Bitmap?>()
    private var shownCover: String? = null
    private var filled = false
    private lateinit var body: EditText

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        shownCover = null
        filled = false
        // The toolbar must stay above the keyboard, which applySystemBarPadding does not account for.
        ViewCompat.setOnApplyWindowInsetsListener(view) { target, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            target.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }
        val title = view.findViewById<EditText>(R.id.article_editor_title)
        val subtitle = view.findViewById<EditText>(R.id.article_editor_subtitle)
        body = view.findViewById(R.id.article_editor_body)
        fill(view, viewModel.state.value)
        title.doAfterTextChanged { viewModel.title(it.toString()) }
        subtitle.doAfterTextChanged { viewModel.subtitle(it.toString()) }
        body.doAfterTextChanged {
            if (it != null) style(it)
            viewModel.body(it.toString())
        }

        view.findViewById<View>(R.id.article_editor_back).setOnClickListener { leave() }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) { leave() }
        view.findViewById<View>(R.id.article_editor_status).setOnClickListener {
            communityRecover(viewModel.state.value.loadFailure, viewModel::retryLoad)
        }
        view.findViewById<View>(R.id.article_editor_publish).setOnClickListener { viewModel.publish() }
        view.findViewById<View>(R.id.article_editor_discard).setOnClickListener {
            communityConfirm(R.string.article_editor_discard_confirm) {
                viewModel.discard()
                title.text.clear()
                subtitle.text.clear()
                body.text.clear()
            }
        }
        view.findViewById<View>(R.id.article_editor_add_cover).setOnClickListener { pickCover.launch("image/*") }
        view.findViewById<View>(R.id.article_editor_remove_cover).setOnClickListener { viewModel.cover(null) }
        view.findViewById<View>(R.id.article_editor_audience).setOnClickListener {
            showArticleAudience(viewModel.state.value.draft.isPrivate, viewModel::setPrivate)
        }
        bindToolbar(view)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect(::render)
            }
        }
    }

    // shortcut: edits to a published article live in memory only, store them if losing them to a killed app matters.
    private fun fill(
        view: View,
        state: ArticleEditorUiState,
    ) {
        if (filled || !state.ready) return
        filled = true
        view.findViewById<EditText>(R.id.article_editor_title).setText(state.draft.title)
        view.findViewById<EditText>(R.id.article_editor_subtitle).setText(state.draft.subtitle)
        body.setText(state.draft.body)
        style(body.text)
        state.original?.images?.forEach { (name, url) ->
            viewLifecycleOwner.lifecycleScope.launch {
                thumbnails[name] = loadPicture(url) ?: return@launch
                style(body.text)
            }
        }
    }

    private fun render(state: ArticleEditorUiState) {
        val view = requireView()
        state.publishedId?.let { id ->
            findNavController().navigate(
                R.id.articleReaderFragment,
                bundleOf(ArticleReaderFragment.ARG_ARTICLE_ID to id),
                // After an edit the reader below still shows the old text, so it goes too.
                NavOptions
                    .Builder()
                    .setPopUpTo(if (articleId == null) R.id.articleEditorFragment else R.id.articleReaderFragment, true)
                    .build(),
            )
            return
        }
        fill(view, state)
        val draft = state.draft
        val status = view.findViewById<TextView>(R.id.article_editor_status)
        status.isClickable = state.loadFailure != null
        status.text =
            if (state.loadFailure != null) {
                articleErrorText(state.loadFailure)
            } else if (!state.ready) {
                getString(R.string.social_loading)
            } else if (state.publishing) {
                getString(if (state.editing) R.string.article_editor_saving else R.string.article_editor_publishing)
            } else if (state.editing) {
                getString(R.string.article_editor_editing)
            } else if (draft.savedAt > 0) {
                getString(
                    R.string.article_editor_saved,
                    DateFormat.getTimeFormat(requireContext()).format(Date(draft.savedAt)),
                )
            } else {
                getString(R.string.article_editor_new)
            }
        listOf(
            R.id.article_editor_title,
            R.id.article_editor_subtitle,
            R.id.article_editor_body,
            R.id.article_editor_add_cover,
            R.id.article_editor_remove_cover,
            R.id.article_editor_discard,
            R.id.article_editor_audience,
        ).forEach { view.findViewById<View>(it).isEnabled = state.ready && !state.publishing }
        view.findViewById<TextView>(R.id.article_editor_publish).apply {
            setText(if (state.editing) R.string.article_editor_save else R.string.article_editor_publish)
            isEnabled = !state.publishing && (!state.editing || state.changed)
            alpha = if (isEnabled) 1f else 0.4f
        }
        view.findViewById<TextView>(R.id.article_editor_audience).apply {
            // A published article changes it from its own page, without saving the text again.
            isVisible = !state.editing
            showAudience(draft.isPrivate)
        }
        view.findViewById<View>(R.id.article_editor_discard).isVisible = !state.editing && !draft.isEmpty
        view.findViewById<View>(R.id.article_editor_remove_cover).isVisible = draft.coverFile != null
        view.findViewById<TextView>(R.id.article_editor_add_cover).isVisible = draft.coverFile == null
        if (shownCover != draft.coverFile || draft.coverFile == null) {
            shownCover = draft.coverFile
            val cover = view.findViewById<ImageView>(R.id.article_editor_cover)
            val published = state.pictures[draft.coverFile]
            showPicture(cover, published)
            if (published == null) {
                val bitmap = draft.coverFile?.let { articleRepository.bitmap(it, COVER_MAX_SIDE) }
                cover.setImageBitmap(bitmap)
                cover.isVisible = bitmap != null
            }
        }
        state.error?.let { error ->
            val message =
                when (error) {
                    ArticleEditorUiState.Error.TITLE_TOO_SHORT ->
                        getString(R.string.article_editor_error_title, ArticleEditorViewModel.MIN_TITLE_LENGTH)
                    ArticleEditorUiState.Error.BODY_TOO_SHORT ->
                        getString(R.string.article_editor_error_body, ArticleEditorViewModel.MIN_BODY_WORDS)
                    ArticleEditorUiState.Error.BODY_TOO_LONG ->
                        getString(R.string.article_editor_error_body_long, ArticleEditorViewModel.MAX_BODY_LENGTH)
                    ArticleEditorUiState.Error.TOO_MANY_IMAGES ->
                        getString(R.string.article_editor_error_image_count, ArticleEditorViewModel.MAX_BODY_IMAGES)
                    ArticleEditorUiState.Error.IMAGE -> getString(R.string.article_editor_error_image)
                }
            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
            viewModel.clearError()
        }
        state.notice?.let {
            viewModel.clearError()
            showArticleFailure(it)
        }
    }

    private fun leave() {
        val state = viewModel.state.value
        if (state.changed) {
            communityConfirm(R.string.article_editor_leave_confirm) { findNavController().navigateUp() }
            return
        }
        // Every keystroke of a new article is already saved, so leaving never loses text.
        if (!state.editing && !state.draft.isEmpty) {
            Toast.makeText(requireContext(), R.string.article_editor_kept, Toast.LENGTH_SHORT).show()
        }
        findNavController().navigateUp()
    }

    private fun bindToolbar(view: View) {
        fun tool(
            id: Int,
            action: () -> Unit,
        ) = view.findViewById<View>(id).setOnClickListener { action() }

        fun prefix(marker: String) =
            edit { text, start, end -> ArticleMarkup.toggleLinePrefix(text, start, end, marker) }

        fun wrap(marker: String) = edit { text, start, end -> ArticleMarkup.wrap(text, start, end, marker) }

        tool(R.id.article_tool_h2) { prefix("## ") }
        tool(R.id.article_tool_h3) { prefix("### ") }
        tool(R.id.article_tool_bold) { wrap("**") }
        tool(R.id.article_tool_italic) { wrap("*") }
        tool(R.id.article_tool_quote) { prefix("> ") }
        tool(R.id.article_tool_bullet) { prefix("- ") }
        tool(R.id.article_tool_numbered) { prefix("1. ") }
        tool(R.id.article_tool_divider) { edit { text, _, end -> ArticleMarkup.insertLine(text, end, "---") } }
        tool(R.id.article_tool_image) { pickImage.launch("image/*") }
        tool(R.id.article_tool_link, ::askLink)
    }

    private fun edit(change: (String, Int, Int) -> MarkupEdit) {
        if (viewModel.state.value.publishing || !viewModel.state.value.ready) return
        body.requestFocus()
        val text = body.text.toString()
        val start = body.selectionStart.coerceIn(0, text.length)
        val end = body.selectionEnd.coerceIn(0, text.length)
        val result = change(text, minOf(start, end), maxOf(start, end))
        body.setText(result.text)
        body.setSelection(
            result.selectionStart.coerceIn(0, result.text.length),
            result.selectionEnd.coerceIn(0, result.text.length),
        )
    }

    private fun askLink() {
        val input =
            EditText(requireContext()).apply {
                hint = getString(R.string.article_editor_link_hint)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                isSingleLine = true
            }
        val padding = (20 * resources.displayMetrics.density).toInt()
        val container = FrameLayout(requireContext()).apply { setPadding(padding, padding / 2, padding, 0) }
        container.addView(input)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.article_tool_link)
            .setView(container)
            .setNegativeButton(R.string.social_cancel, null)
            .setPositiveButton(R.string.social_confirm) { _, _ ->
                val url = input.text.toString().trim()
                if (ArticleMarkup.isSafeUrl(url)) {
                    edit { text, start, end -> ArticleMarkup.link(text, start, end, url) }
                } else {
                    Toast.makeText(requireContext(), R.string.article_editor_link_invalid, Toast.LENGTH_LONG).show()
                }
            }.show()
    }

    private fun readImage(
        uri: Uri,
        onSaved: (String) -> Unit,
    ) {
        val resolver = requireContext().contentResolver
        val repository = articleRepository
        viewLifecycleOwner.lifecycleScope.launch {
            val name =
                try {
                    withContext(Dispatchers.IO) {
                        val output = ByteArrayOutputStream()
                        requireNotNull(resolver.openInputStream(uri)).use { input ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val size = input.read(buffer)
                                if (size < 0) break
                                require(output.size() + size <= MAX_IMAGE_BYTES)
                                output.write(buffer, 0, size)
                            }
                        }
                        repository.saveImage(output.toByteArray())
                    }
                } catch (_: IOException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                } catch (_: SecurityException) {
                    null
                }
            if (name == null) viewModel.imageFailed() else onSaved(name)
        }
    }

    /** Live preview while typing: markers fade, headings grow, and picture lines show the picture. */
    private fun style(text: Editable) {
        listOf(Dim::class.java, Emphasis::class.java, Size::class.java, Picture::class.java).forEach { type ->
            text.getSpans(0, text.length, type).forEach(text::removeSpan)
        }
        val content = text.toString()
        var start = 0
        while (start <= content.length) {
            val end = content.indexOf('\n', start).let { if (it < 0) content.length else it }
            styleLine(text, content.substring(start, end), start)
            start = end + 1
        }
    }

    private fun styleLine(
        text: Editable,
        line: String,
        offset: Int,
    ) {
        val end = offset + line.length
        val dim = ContextCompat.getColor(requireContext(), R.color.library_text_secondary)

        fun span(
            what: Any,
            from: Int,
            to: Int,
        ) {
            if (from < to) text.setSpan(what, from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (line == "---") return span(Dim(dim), offset, end)
        ArticleMarkup.imagePattern.matchEntire(line)?.let { match ->
            val picture = thumbnail(match.groupValues[2])
            return if (picture != null) span(Picture(picture), offset, end) else span(Dim(dim), offset, end)
        }
        val marker =
            ArticleMarkup.blockPrefix
                .find(line)
                ?.value
                ?.length ?: 0
        span(Dim(dim), offset, offset + marker)
        when {
            line.startsWith("## ") -> {
                span(Size(1.3f), offset + marker, end)
                span(Emphasis(Typeface.BOLD), offset + marker, end)
            }
            line.startsWith("### ") -> {
                span(Size(1.15f), offset + marker, end)
                span(Emphasis(Typeface.BOLD), offset + marker, end)
            }
            line.startsWith(">") -> span(Emphasis(Typeface.ITALIC), offset + marker, end)
        }
        ArticleMarkup.inlinePattern.findAll(line).forEach { match ->
            val from = offset + match.range.first
            val to = offset + match.range.last + 1
            val bold = match.groups[1]
            val italic = match.groups[2]
            val label = match.groups[3]
            val (inner, style) =
                when {
                    bold != null -> bold.range to Emphasis(Typeface.BOLD)
                    italic != null -> italic.range to Emphasis(Typeface.ITALIC)
                    else ->
                        requireNotNull(label).range to
                            Dim(ContextCompat.getColor(requireContext(), R.color.library_accent))
                }
            span(Dim(dim), from, offset + inner.first)
            span(style, offset + inner.first, offset + inner.last + 1)
            span(Dim(dim), offset + inner.last + 1, to)
        }
    }

    private fun thumbnail(name: String): BitmapDrawable? {
        val bitmap =
            thumbnails.getOrPut(name) { articleRepository.bitmap(name, THUMBNAIL_SIDE) }
                ?: return null
        val width = (THUMBNAIL_WIDTH_DP * resources.displayMetrics.density).toInt()
        return bitmap.toDrawable(resources).apply {
            setBounds(0, 0, width, width * bitmap.height / bitmap.width.coerceAtLeast(1))
        }
    }

    private class Dim(
        color: Int,
    ) : ForegroundColorSpan(color)

    private class Emphasis(
        style: Int,
    ) : StyleSpan(style)

    private class Size(
        proportion: Float,
    ) : RelativeSizeSpan(proportion)

    private class Picture(
        drawable: BitmapDrawable,
    ) : ImageSpan(drawable, ALIGN_BOTTOM)

    private companion object {
        const val MAX_IMAGE_BYTES = 5 * 1024 * 1024
        const val THUMBNAIL_SIDE = 480
        const val THUMBNAIL_WIDTH_DP = 200
    }
}
