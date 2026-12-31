package com.tangkinhcac.app.feature.article

import android.content.res.ColorStateList
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.format.DateUtils
import android.text.method.LinkMovementMethod
import android.text.style.LeadingMarginSpan
import android.text.style.URLSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.NestedScrollView
import androidx.core.widget.TextViewCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.model.ArticleComment
import com.tangkinhcac.app.data.model.CommentReportReason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat

class ArticleReaderFragment : Fragment(R.layout.fragment_article_reader) {
    private val viewModel: ArticleReaderViewModel by viewModels {
        ArticleReaderViewModel.factory(articleRepository, requireArguments().getString(ARG_ARTICLE_ID).orEmpty())
    }
    private var renderedSize = 0
    private var restored = false
    private val headingViews = mutableMapOf<ArticleBlock.Heading, View>()

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        // The comment box sits at the end of the article, so the keyboard must push the content up.
        ViewCompat.setOnApplyWindowInsetsListener(view) { target, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            target.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }
        renderedSize = 0
        restored = false
        val scroll = view.findViewById<NestedScrollView>(R.id.article_scroll)
        val bar = view.findViewById<View>(R.id.article_top_bar)
        val progress = view.findViewById<LinearProgressIndicator>(R.id.article_progress)
        view.findViewById<View>(R.id.article_back).setOnClickListener { findNavController().navigateUp() }
        view.findViewById<View>(R.id.article_text_size).setOnClickListener { viewModel.cycleTextSize() }
        view.findViewById<View>(R.id.article_follow).setOnClickListener { viewModel.toggleFollow() }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) { findNavController().navigateUp() }

        view.findViewById<View>(R.id.article_comments_button).setOnClickListener {
            scroll.smoothScrollTo(0, top(view.findViewById(R.id.article_comments_section)) - dp(16))
        }
        val input = view.findViewById<EditText>(R.id.article_comment_input)
        val send = view.findViewById<View>(R.id.article_comment_send)
        val me = getString(R.string.article_default_author)
        view.findViewById<TextView>(R.id.article_comment_avatar).showAvatar(me)
        send.alpha = DISABLED_ALPHA
        input.doAfterTextChanged {
            send.isEnabled = !it.isNullOrBlank()
            send.alpha = if (send.isEnabled) 1f else DISABLED_ALPHA
        }
        send.setOnClickListener {
            if (viewModel.comment(me, input.text.toString())) {
                input.text = null
                input.clearFocus()
                WindowCompat.getInsetsController(requireActivity().window, input).hide(WindowInsetsCompat.Type.ime())
            }
        }

        scroll.setOnScrollChangeListener { v: NestedScrollView, _, y, _, oldY ->
            val range = readRange()
            progress.progress = if (range > 0) (y * 100 / range).coerceIn(0, 100) else 100
            // Hide the bar while reading downwards; bring it back on any upward scroll.
            val hide = y > oldY && y > bar.height
            if (y != oldY) bar.animate().translationY(if (hide) -bar.bottom.toFloat() else 0f).setDuration(180)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect(::render)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        // Only once the earlier position is back, or a quick exit would overwrite it with 0.
        if (restored) {
            viewModel.saveProgress(
                requireView().findViewById<LinearProgressIndicator>(R.id.article_progress).progress,
            )
        }
    }

    private fun render(state: ArticleReaderUiState) {
        val view = requireView()
        val article = state.article
        if (article == null) {
            Toast.makeText(requireContext(), R.string.article_not_found, Toast.LENGTH_SHORT).show()
            findNavController().navigateUp()
            return
        }
        renderComments(view, article, state.comments)
        view.findViewById<TextView>(R.id.article_follow).apply {
            // Following yourself means nothing, so your own posts show no button.
            isVisible = !article.mine
            showFollow(article.author, state.following)
        }
        if (renderedSize == state.textSize) return
        renderedSize = state.textSize
        view.findViewById<ImageView>(R.id.article_cover).showCover(articleRepository, article)
        view.findViewById<TextView>(R.id.article_title).text = article.title
        view.findViewById<TextView>(R.id.article_subtitle).apply {
            text = article.subtitle
            isVisible = article.subtitle.isNotBlank()
        }
        view.findViewById<TextView>(R.id.article_byline_avatar).showAvatar(article.author)
        view.findViewById<TextView>(R.id.article_byline_author).text = article.author
        view.findViewById<TextView>(R.id.article_meta).text = requireContext().articleMeta(article, state.minutes)
        view.findViewById<TextView>(R.id.article_author_avatar).showAvatar(article.author)
        view.findViewById<TextView>(R.id.article_author).text = article.author
        view.findViewById<TextView>(R.id.article_author_count).text =
            resources.getQuantityString(R.plurals.article_author_articles, state.authorArticles, state.authorArticles)
        renderBody(view.findViewById(R.id.article_body), state.blocks, state.textSize)
        renderTableOfContents(view.findViewById(R.id.article_toc), state.tableOfContents)
        if (!restored) {
            val scroll = view.findViewById<NestedScrollView>(R.id.article_scroll)
            scroll.post {
                if (state.progress in 1 until READ_PERCENT) scroll.scrollTo(0, readRange() * state.progress / 100)
                restored = true
            }
        }
    }

    private fun renderComments(
        view: View,
        article: Article,
        comments: List<ArticleComment>,
    ) {
        val count = NumberFormat.getIntegerInstance().format(comments.size)
        view.findViewById<TextView>(R.id.article_comments_count).text = count
        view.findViewById<View>(R.id.article_comments_button).contentDescription =
            getString(R.string.article_comments_open) + ", " +
            resources.getQuantityString(R.plurals.article_comment_count, comments.size, comments.size)
        view.findViewById<TextView>(R.id.article_comments_title).apply {
            text = getString(R.string.article_comments_title, comments.size)
            ViewCompat.setAccessibilityHeading(this, true)
        }
        view.findViewById<View>(R.id.article_comments_empty).isVisible = comments.isEmpty()
        val list = view.findViewById<LinearLayout>(R.id.article_comments)
        list.removeAllViews()
        val inflater = LayoutInflater.from(list.context)
        val now = System.currentTimeMillis()
        comments.forEach { comment ->
            val row = inflater.inflate(R.layout.item_article_comment, list, false)
            row.findViewById<TextView>(R.id.article_comment_avatar).showAvatar(comment.author)
            row.findViewById<TextView>(R.id.article_comment_author).text = comment.author
            row.findViewById<View>(R.id.article_comment_badge).isVisible = comment.author == article.author
            row.findViewById<TextView>(R.id.article_comment_time).text =
                if (now - comment.createdAt < DateUtils.MINUTE_IN_MILLIS) {
                    getString(R.string.article_comment_just_now)
                } else {
                    DateUtils.getRelativeTimeSpanString(comment.createdAt, now, DateUtils.MINUTE_IN_MILLIS)
                }
            row.findViewById<TextView>(R.id.article_comment_body).text = comment.body
            // Your own comment: nothing to vote on or report.
            row.findViewById<View>(R.id.article_comment_actions).isVisible = !comment.mine
            row.findViewById<TextView>(R.id.article_comment_like).showVote(comment.likes, comment.myVote == 1) {
                viewModel.vote(comment, 1)
            }
            row.findViewById<TextView>(R.id.article_comment_dislike).showVote(comment.dislikes, comment.myVote == -1) {
                viewModel.vote(comment, -1)
            }
            row.findViewById<View>(R.id.article_comment_report).setOnClickListener { showReport(comment) }
            list.addView(row)
        }
    }

    private fun TextView.showVote(
        count: Int,
        active: Boolean,
        onClick: () -> Unit,
    ) {
        text = if (count > 0) NumberFormat.getIntegerInstance().format(count) else ""
        isSelected = active
        val color =
            ContextCompat.getColor(
                context,
                if (active) R.color.library_accent else R.color.library_text_secondary,
            )
        setTextColor(color)
        TextViewCompat.setCompoundDrawableTintList(this, ColorStateList.valueOf(color))
        setOnClickListener { onClick() }
    }

    /** A centered form: a preset reason, or the reader's own words under "Other". */
    private fun showReport(comment: ArticleComment) {
        val content = layoutInflater.inflate(R.layout.dialog_comment_report, null)
        val reasons = content.findViewById<RadioGroup>(R.id.report_reasons)
        val detail = content.findViewById<EditText>(R.id.report_detail)
        REPORT_REASONS.forEach { (reason, label) ->
            reasons.addView(
                RadioButton(requireContext()).apply {
                    id = View.generateViewId()
                    tag = reason
                    setText(label)
                    minHeight = dp(48)
                },
            )
        }
        val reason = { reasons.findViewById<View>(reasons.checkedRadioButtonId)?.tag as? CommentReportReason }
        val dialog =
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.article_comment_report)
                .setView(content)
                .setNegativeButton(R.string.social_cancel, null)
                .setPositiveButton(R.string.article_report_send) { _, _ ->
                    if (viewModel.report(comment, reason(), detail.text.toString())) {
                        Toast.makeText(requireContext(), R.string.article_report_sent, Toast.LENGTH_SHORT).show()
                    }
                }.show()
        val send = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        val update = { send.isEnabled = canReport(reason(), detail.text.toString()) }
        update()
        reasons.setOnCheckedChangeListener { _, _ -> update() }
        detail.doAfterTextChanged { update() }
    }

    /** Scroll distance from the top to the end of the article text; comments below do not count as reading. */
    private fun readRange(): Int {
        val view = requireView()
        val scroll = view.findViewById<NestedScrollView>(R.id.article_scroll)
        return top(view.findViewById(R.id.article_comments_section)) - scroll.height
    }

    private fun top(target: View): Int {
        val scroll = requireView().findViewById<NestedScrollView>(R.id.article_scroll)
        val rect = Rect()
        target.getDrawingRect(rect)
        scroll.offsetDescendantRectToMyCoords(target, rect)
        return rect.top
    }

    private fun renderTableOfContents(
        toc: LinearLayout,
        headings: List<ArticleBlock.Heading>,
    ) {
        toc.removeViews(1, toc.childCount - 1)
        toc.isVisible = headings.isNotEmpty()
        headings.forEach { heading ->
            toc.addView(
                TextView(requireContext()).apply {
                    text = ArticleMarkup.plain(heading.text)
                    minHeight = dp(40)
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(if (heading.level == 3) dp(16) else 0, 0, 0, 0)
                    setTextColor(ContextCompat.getColor(context, R.color.library_accent))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    typeface = Typeface.SERIF
                    setBackgroundResource(android.R.drawable.list_selector_background)
                    setOnClickListener { scrollTo(heading) }
                },
            )
        }
    }

    private fun scrollTo(heading: ArticleBlock.Heading) {
        val target = headingViews[heading] ?: return
        requireView().findViewById<NestedScrollView>(R.id.article_scroll).smoothScrollTo(0, top(target) - dp(16))
    }

    private fun renderBody(
        body: LinearLayout,
        blocks: List<ArticleBlock>,
        size: Int,
    ) {
        body.removeAllViews()
        headingViews.clear()
        blocks.forEach { block ->
            val child =
                when (block) {
                    is ArticleBlock.Heading ->
                        text(block.text, size + if (block.level == 2) 5 else 2, Typeface.BOLD, 1.25f).also {
                            ViewCompat.setAccessibilityHeading(it, true)
                            headingViews[block] = it
                            it.margins(top = if (block.level == 2) 28 else 18, bottom = 8)
                        }
                    is ArticleBlock.Paragraph -> text(block.text, size).also { it.margins(bottom = 14) }
                    is ArticleBlock.Quote ->
                        text(block.text, size, Typeface.ITALIC).also {
                            it.setBackgroundResource(R.drawable.bg_article_quote)
                            it.setPadding(dp(18), dp(12), dp(14), dp(12))
                            it.margins(top = 4, bottom = 18)
                        }
                    is ArticleBlock.BulletList -> list(block.items.map { "•" to it }, size)
                    is ArticleBlock.NumberedList ->
                        list(block.items.mapIndexed { index, item -> "${index + 1}." to item }, size)
                    ArticleBlock.Divider ->
                        TextView(requireContext()).apply {
                            setText(R.string.article_divider)
                            gravity = Gravity.CENTER
                            setTextColor(ContextCompat.getColor(context, R.color.library_text_secondary))
                            margins(top = 12, bottom = 26)
                        }
                    is ArticleBlock.Image -> image(block)
                }
            body.addView(child)
        }
    }

    private fun text(
        markup: String,
        size: Int,
        style: Int = Typeface.NORMAL,
        spacing: Float = 1.5f,
    ): TextView =
        TextView(requireContext()).apply {
            val content = inlineText(markup)
            text = content
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size.toFloat())
            setTypeface(Typeface.SERIF, style)
            setLineSpacing(0f, spacing)
            setTextColor(ContextCompat.getColor(context, R.color.library_text_primary))
            if (content is Spanned && content.getSpans(0, content.length, URLSpan::class.java).isNotEmpty()) {
                movementMethod = LinkMovementMethod.getInstance()
                setLinkTextColor(ContextCompat.getColor(context, R.color.library_accent))
            }
        }

    private fun list(
        items: List<Pair<String, String>>,
        size: Int,
    ): View =
        LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            margins(bottom = 14)
            items.forEach { (marker, item) ->
                val row = text("", size).also { it.margins(bottom = 6) }
                val prefix = "$marker  "
                // A hanging indent keeps wrapped lines aligned with the item text, not the bullet.
                val indent = row.paint.measureText(prefix).toInt()
                row.text =
                    SpannableStringBuilder(prefix).append(inlineText(item)).apply {
                        setSpan(LeadingMarginSpan.Standard(0, indent), 0, length, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
                    }
                if (item.contains("](")) row.movementMethod = LinkMovementMethod.getInstance()
                addView(row)
            }
        }

    private fun image(block: ArticleBlock.Image): View =
        LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            margins(top = 6, bottom = 20)
            val picture =
                ImageView(context).apply {
                    adjustViewBounds = true
                    maxHeight = dp(420)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    contentDescription = block.caption.ifBlank { getString(R.string.article_image) }
                }
            addView(picture, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(220)))
            if (block.caption.isNotBlank()) {
                addView(
                    TextView(context).apply {
                        text = block.caption
                        gravity = Gravity.CENTER
                        setTypeface(Typeface.SERIF, Typeface.ITALIC)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                        setTextColor(ContextCompat.getColor(context, R.color.library_text_secondary))
                        setPadding(0, dp(8), 0, 0)
                    },
                )
            }
            val repository = articleRepository
            val appContext = requireContext().applicationContext
            viewLifecycleOwner.lifecycleScope.launch {
                val bitmap = withContext(Dispatchers.IO) { repository.bitmap(appContext, block.file, COVER_MAX_SIDE) }
                if (bitmap == null) {
                    isVisible = false
                } else {
                    picture.updateLayoutParams { height = LinearLayout.LayoutParams.WRAP_CONTENT }
                    picture.setImageBitmap(bitmap)
                }
            }
        }

    private fun View.margins(
        top: Int = 0,
        bottom: Int = 0,
    ) {
        layoutParams =
            LinearLayout
                .LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    topMargin = dp(top)
                    bottomMargin = dp(bottom)
                }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val ARG_ARTICLE_ID = "article_id"
        private const val DISABLED_ALPHA = 0.4f
        private val REPORT_REASONS =
            listOf(
                CommentReportReason.SPAM to R.string.article_report_spam,
                CommentReportReason.HARASSMENT to R.string.article_report_harassment,
                CommentReportReason.HATE to R.string.article_report_hate,
                CommentReportReason.SPOILER to R.string.article_report_spoiler,
                CommentReportReason.MISINFORMATION to R.string.article_report_misinformation,
                CommentReportReason.OTHER to R.string.article_report_other,
            )
    }
}
