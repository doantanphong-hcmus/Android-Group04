package com.tangkinhcac.app.feature.article

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.model.ArticleComment
import com.tangkinhcac.app.data.model.CommentReportReason
import com.tangkinhcac.app.data.repository.ArticleRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

internal data class ArticleReaderUiState(
    val article: Article? = null,
    val blocks: List<ArticleBlock> = emptyList(),
    val minutes: Int = 0,
    val tableOfContents: List<ArticleBlock.Heading> = emptyList(),
    val authorArticles: Int = 0,
    val following: Boolean = false,
    val textSize: Int = 18,
    val comments: List<ArticleComment> = emptyList(),
    /** Where the reader stopped last time, in percent. */
    val progress: Int = 0,
)

internal class ArticleReaderViewModel(
    private val repository: ArticleRepository,
    private val articleId: String,
) : ViewModel() {
    private val _state = MutableStateFlow(load(articleId))
    val state: StateFlow<ArticleReaderUiState> = _state.asStateFlow()

    /** Cycles the body size through the range readability studies favour on phones. */
    fun cycleTextSize() {
        val sizes = TEXT_SIZES
        val next = sizes[(sizes.indexOf(_state.value.textSize) + 1) % sizes.size]
        repository.readerTextSize = next
        _state.value = _state.value.copy(textSize = next)
    }

    /** Returns false when the text is empty or too long, leaving the input for the reader to fix. */
    fun comment(
        author: String,
        body: String,
    ): Boolean {
        val text = body.trim()
        if (_state.value.article == null || text.isEmpty() || text.length > MAX_COMMENT_LENGTH) return false
        repository.addComment(articleId, author, text)
        _state.value = _state.value.copy(comments = rankComments(repository.comments(articleId)))
        return true
    }

    /** Tapping the active vote again takes it back; your own comments cannot be voted on. */
    fun vote(
        comment: ArticleComment,
        vote: Int,
    ) {
        if (comment.mine) return
        repository.vote(comment.id, if (comment.myVote == vote) 0 else vote)
        refreshComments()
    }

    /** Returns false when the form is incomplete; the reported comment then disappears for this reader. */
    fun report(
        comment: ArticleComment,
        reason: CommentReportReason?,
        detail: String,
    ): Boolean {
        if (comment.mine || reason == null || !canReport(reason, detail)) return false
        repository.report(comment.id, reason, detail.trim())
        refreshComments()
        return true
    }

    /** Keeps the current order: re-ranking on every tap would move comments out from under the reader's finger. */
    private fun refreshComments() {
        val fresh = repository.comments(articleId).associateBy { it.id }
        _state.value = _state.value.copy(comments = _state.value.comments.mapNotNull { fresh[it.id] })
    }

    fun toggleFollow() {
        val article = _state.value.article ?: return
        val following = !_state.value.following
        repository.setFollowing(article.author, following)
        _state.value = _state.value.copy(following = following)
    }

    fun saveProgress(percent: Int) {
        if (_state.value.article == null) return
        repository.saveProgress(articleId, percent)
        _state.value = _state.value.copy(progress = percent)
    }

    private fun load(id: String): ArticleReaderUiState {
        val all = repository.articles()
        val article = all.firstOrNull { it.id == id } ?: return ArticleReaderUiState()
        val blocks = ArticleMarkup.parse(article.body)
        return ArticleReaderUiState(
            article = article,
            blocks = blocks,
            minutes = ArticleMarkup.readingMinutes(blocks),
            tableOfContents = ArticleMarkup.tableOfContents(blocks),
            authorArticles = all.count { it.author == article.author },
            following = article.author in repository.followedAuthors(),
            textSize = repository.readerTextSize.takeIf { it in TEXT_SIZES } ?: TEXT_SIZES[1],
            comments = rankComments(repository.comments(id)),
            progress = repository.readingProgress()[id] ?: 0,
        )
    }

    companion object {
        val TEXT_SIZES = listOf(16, 18, 20)
        const val MAX_COMMENT_LENGTH = 1000

        fun factory(
            repository: ArticleRepository,
            articleId: String,
        ): ViewModelProvider.Factory =
            viewModelFactory { initializer { ArticleReaderViewModel(repository, articleId) } }
    }
}

internal const val MAX_REPORT_DETAIL = 500

/** "Other" needs the reader's own words; the preset reasons speak for themselves. */
internal fun canReport(
    reason: CommentReportReason?,
    detail: String,
) = reason != null &&
    detail.length <= MAX_REPORT_DETAIL &&
    (reason != CommentReportReason.OTHER || detail.isNotBlank())

/**
 * Lower bound of the 95% Wilson score interval for the share of likes (Evan Miller, "How Not To Sort By Average
 * Rating"; Reddit's "best" sort). It asks "how good can we be sure this comment is?": 1 like and 0 dislikes scores
 * about 0.21, 10 and 0 about 0.72, 60 and 40 about 0.50, so a few early votes cannot beat many agreeing ones.
 */
internal fun commentScore(
    likes: Int,
    dislikes: Int,
): Double {
    val n = (likes + dislikes).toDouble()
    if (n == 0.0) return 0.0
    val p = likes / n
    val z2 = Z * Z
    return (p + z2 / (2 * n) - Z * sqrt((p * (1 - p) + z2 / (4 * n)) / n)) / (1 + z2 / n)
}

/**
 * Your own comments first, newest on top, so a new one does not vanish among the others; the rest by
 * [commentScore]. On a tie, fewer dislikes win (an unvoted comment beats a disliked one), then the newer.
 */
internal fun rankComments(comments: List<ArticleComment>): List<ArticleComment> {
    val (mine, others) = comments.partition { it.mine }
    return mine.sortedByDescending { it.createdAt } +
        others.sortedWith(
            compareByDescending<ArticleComment> { commentScore(it.likes, it.dislikes) }
                .thenBy { it.dislikes }
                .thenByDescending { it.createdAt },
        )
}

/** z for 95% confidence. */
private const val Z = 1.96
