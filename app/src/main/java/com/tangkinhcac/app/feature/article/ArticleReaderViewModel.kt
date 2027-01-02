package com.tangkinhcac.app.feature.article

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.model.ArticleComment
import com.tangkinhcac.app.data.model.CommentReportReason
import com.tangkinhcac.app.data.repository.ArticleRepository
import com.tangkinhcac.app.data.repository.AuthRepository
import com.tangkinhcac.app.data.repository.CommunityResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class ArticleReaderUiState(
    /** Null while loading or after [failure]. */
    val article: Article? = null,
    val failure: CommunityResult.Failure? = null,
    val blocks: List<ArticleBlock> = emptyList(),
    val tableOfContents: List<ArticleBlock.Heading> = emptyList(),
    val textSize: Int = 18,
    val comments: List<ArticleComment> = emptyList(),
    val hasMoreComments: Boolean = true,
    val commentsLoading: Boolean = false,
    val commentsFailure: CommunityResult.Failure? = null,
    val sending: Boolean = false,
    /** The signed-in reader's name, null until known. */
    val me: String? = null,
    val notice: ArticleNotice? = null,
    val deleted: Boolean = false,
)

internal class ArticleReaderViewModel(
    private val repository: ArticleRepository,
    authRepository: AuthRepository?,
    private val articleId: Long,
) : ViewModel() {
    private val _state =
        MutableStateFlow(
            ArticleReaderUiState(
                textSize = repository.readerTextSize.takeIf { it in TEXT_SIZES } ?: TEXT_SIZES[1],
            ),
        )
    val state: StateFlow<ArticleReaderUiState> = _state.asStateFlow()
    private var commentPage = 0

    /** Comment ids, the follow button and the author's own actions waiting for an answer; a second tap meanwhile is ignored. */
    private val busy = mutableSetOf<Long>()

    init {
        load()
        authRepository?.getCurrentUser { result ->
            val name = (result as? AuthRepository.CurrentUserResult.Success)?.user?.fullName
            _state.value = _state.value.copy(me = name?.takeIf(String::isNotBlank))
        }
    }

    fun retry() {
        if (_state.value.failure == null) return
        _state.value = _state.value.copy(failure = null)
        load()
    }

    private fun load() {
        repository.article(articleId) { result ->
            when (result) {
                is CommunityResult.Success -> {
                    val article = result.value.copy(progress = repository.progress(result.value))
                    val blocks = ArticleMarkup.parse(article.body)
                    _state.value =
                        _state.value.copy(
                            article = article,
                            blocks = blocks,
                            tableOfContents = ArticleMarkup.tableOfContents(blocks),
                        )
                    moreComments()
                }
                is CommunityResult.Failure -> _state.value = _state.value.copy(failure = result)
            }
        }
    }

    /** Cycles the body size through the range readability studies favour on phones. */
    fun cycleTextSize() {
        val sizes = TEXT_SIZES
        val next = sizes[(sizes.indexOf(_state.value.textSize) + 1) % sizes.size]
        repository.readerTextSize = next
        _state.value = _state.value.copy(textSize = next)
    }

    fun moreComments() {
        val current = _state.value
        if (current.commentsLoading || !current.hasMoreComments) return
        _state.value = current.copy(commentsLoading = true, commentsFailure = null)
        repository.comments(articleId, commentPage + 1) { result ->
            val state = _state.value.copy(commentsLoading = false)
            _state.value =
                when (result) {
                    is CommunityResult.Success -> {
                        commentPage = result.value.page
                        state.copy(
                            comments = (state.comments + result.value.items).distinctBy { it.id },
                            hasMoreComments = result.value.page < result.value.lastPage,
                        )
                    }
                    is CommunityResult.Failure -> state.copy(commentsFailure = result)
                }
        }
    }

    /** The input is cleared only once the server has the comment. */
    fun comment(body: String) {
        val text = body.trim()
        val current = _state.value
        if (current.article == null || current.sending || text.isEmpty() || text.length > MAX_COMMENT_LENGTH) return
        _state.value = current.copy(sending = true)
        repository.addComment(articleId, text) { result ->
            val state = _state.value.copy(sending = false)
            _state.value =
                when (result) {
                    is CommunityResult.Success ->
                        state
                            .copy(
                                comments = listOf(result.value) + state.comments,
                                notice = ArticleNotice.CommentSent,
                            ).countingComments(1)
                    is CommunityResult.Failure -> state.copy(notice = ArticleNotice.Failed(result) { comment(body) })
                }
        }
    }

    /** Tapping the active vote again takes it back; your own comments cannot be voted on. */
    fun vote(
        comment: ArticleComment,
        vote: Int,
    ) {
        if (comment.mine || !busy.add(comment.id)) return
        repository.vote(comment.id, if (comment.myVote == vote) 0 else vote) { result ->
            busy -= comment.id
            val state = _state.value
            _state.value =
                when (result) {
                    // In place: re-ranking on every tap would move comments out from under the reader's finger.
                    is CommunityResult.Success ->
                        state.copy(comments = state.comments.map { if (it.id == comment.id) result.value else it })
                    is CommunityResult.Failure ->
                        state.copy(notice = ArticleNotice.Failed(result) { vote(comment, vote) })
                }
        }
    }

    /** The reported comment then disappears for this reader. */
    fun report(
        comment: ArticleComment,
        reason: CommentReportReason,
        detail: String,
    ) {
        if (comment.mine || !canReport(reason, detail) || !busy.add(comment.id)) return
        repository.report(comment.id, reason, detail.trim()) { result ->
            busy -= comment.id
            val state = _state.value
            _state.value =
                when (result) {
                    is CommunityResult.Success ->
                        state
                            .copy(
                                comments = state.comments.filter { it.id != comment.id },
                                notice = ArticleNotice.Reported,
                            ).countingComments(-1)
                    is CommunityResult.Failure ->
                        state.copy(notice = ArticleNotice.Failed(result) { report(comment, reason, detail) })
                }
        }
    }

    fun toggleFollow() {
        val author = _state.value.article?.author ?: return
        if (!busy.add(FOLLOW)) return
        repository.follow(author.id, !author.following) { result ->
            busy -= FOLLOW
            val state = _state.value
            _state.value =
                when (result) {
                    is CommunityResult.Success ->
                        state.copy(
                            article =
                                state.article?.copy(author = author.copy(following = result.value.isFollowing)),
                        )
                    is CommunityResult.Failure ->
                        state.copy(notice = ArticleNotice.Failed(result, ::toggleFollow))
                }
        }
    }

    /** Only the author's own article; the server has the final say. */
    fun setPrivate(private: Boolean) {
        if (_state.value.article?.mine != true || !busy.add(MANAGE)) return
        repository.setPrivate(articleId, private) { result ->
            busy -= MANAGE
            val state = _state.value
            _state.value =
                when (result) {
                    is CommunityResult.Success ->
                        state.copy(
                            article = state.article?.copy(isPrivate = result.value.isPrivate),
                            notice = ArticleNotice.AudienceChanged,
                        )
                    is CommunityResult.Failure ->
                        state.copy(notice = ArticleNotice.Failed(result) { setPrivate(private) })
                }
        }
    }

    /** Only the author's own article; the server has the final say. */
    fun delete() {
        if (_state.value.article?.mine != true || !busy.add(MANAGE)) return
        repository.delete(articleId) { result ->
            busy -= MANAGE
            val state = _state.value
            _state.value =
                when (result) {
                    is CommunityResult.Success -> state.copy(deleted = true)
                    is CommunityResult.Failure -> state.copy(notice = ArticleNotice.Failed(result, ::delete))
                }
        }
    }

    fun noticeShown() {
        _state.value = _state.value.copy(notice = null)
    }

    /** Best effort: a lost position is not worth interrupting anyone, and the next one replaces it. */
    fun saveProgress(percent: Int) {
        val article = _state.value.article ?: return
        if (percent == article.progress) return
        repository.saveProgress(articleId, percent) {}
        _state.value = _state.value.copy(article = article.copy(progress = percent))
    }

    private fun ArticleReaderUiState.countingComments(change: Int) =
        copy(article = article?.let { it.copy(comments = (it.comments + change).coerceAtLeast(0)) })

    companion object {
        val TEXT_SIZES = listOf(16, 18, 20)
        const val MAX_COMMENT_LENGTH = 1000
        private const val FOLLOW = 0L
        private const val MANAGE = -1L

        fun factory(
            repository: ArticleRepository,
            authRepository: AuthRepository,
            articleId: Long,
        ): ViewModelProvider.Factory =
            viewModelFactory { initializer { ArticleReaderViewModel(repository, authRepository, articleId) } }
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
