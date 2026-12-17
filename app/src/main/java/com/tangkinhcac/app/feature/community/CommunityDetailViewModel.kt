package com.tangkinhcac.app.feature.community

import androidx.lifecycle.ViewModel
import com.tangkinhcac.app.data.model.CommunityComment
import com.tangkinhcac.app.data.model.CommunityPost
import com.tangkinhcac.app.data.repository.AuthRepository
import com.tangkinhcac.app.data.repository.CommunityError
import com.tangkinhcac.app.data.repository.CommunityReaction
import com.tangkinhcac.app.data.repository.CommunityRepository
import com.tangkinhcac.app.data.repository.CommunityResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CommunityDetailState(
    val post: CommunityPost? = null,
    val thread: CommunityThread = CommunityThread(),
    val userId: Long? = null,
    val isLoading: Boolean = false,
    val commentsLoading: Boolean = false,
    val commentPage: Int = 0,
    val hasMore: Boolean = false,
    val busy: Set<String> = emptySet(),
    val error: CommunityResult.Failure? = null,
    val replyTo: CommunityComment? = null,
    val editing: CommunityComment? = null,
    val input: String = "",
    val isDeleted: Boolean = false,
)

class CommunityDetailViewModel(
    private val repository: CommunityRepository,
    auth: AuthRepository,
    private val postId: Long,
) : ViewModel() {
    private val _state = MutableStateFlow(CommunityDetailState())
    val state = _state.asStateFlow()
    private var generation = 0
    private var cleared = false
    private var retryAt = 0L

    init {
        auth.getCurrentUser {
            if (!cleared &&
                it is AuthRepository.CurrentUserResult.Success
            ) {
                _state.value = _state.value.copy(userId = it.user.id)
            }
        }
    }

    fun refresh() {
        if (_state.value.isLoading) return
        generation++
        val request = generation
        _state.value = _state.value.copy(isLoading = true, error = null)
        repository.post(postId) {
            if (cleared || request != generation) return@post
            when (it) {
                is CommunityResult.Success -> {
                    _state.value = _state.value.copy(post = it.value, isLoading = false)
                    loadComments(1)
                }
                is CommunityResult.Failure -> {
                    if (it.reason == CommunityError.NOT_FOUND) _state.value = _state.value.copy(post = null)
                    fail(it)
                }
            }
        }
    }

    fun moreComments() {
        if (!_state.value.commentsLoading && _state.value.hasMore) loadComments(_state.value.commentPage + 1)
    }

    private fun loadComments(page: Int) {
        val request = generation
        _state.value = _state.value.copy(commentsLoading = true)
        repository.comments(postId, page) {
            if (cleared || request != generation) return@comments
            when (it) {
                is CommunityResult.Success -> {
                    updateThread((if (page == 1) CommunityThread() else _state.value.thread).merge(it.value.items))
                    _state.value =
                        _state.value.copy(
                            commentPage = it.value.page,
                            hasMore = it.value.page < it.value.lastPage,
                            commentsLoading = false,
                        )
                }
                is CommunityResult.Failure -> fail(it)
            }
        }
    }

    fun replies(id: Long) {
        if (visibleComment(id) == null) return
        if (!begin("replies:$id")) return
        val request = generation
        val page = (_state.value.thread.replyPages[id] ?: 0) + 1
        repository.replies(id, page) {
            if (cleared) return@replies
            end("replies:$id")
            if (request != generation) return@replies
            when (it) {
                is CommunityResult.Success ->
                    updateThread(
                        _state.value.thread.merge(
                            it.value.items,
                            id,
                            page,
                            it.value.page < it.value.lastPage,
                        ),
                    )
                is CommunityResult.Failure -> fail(it)
            }
        }
    }

    fun input(text: String) {
        _state.value = _state.value.copy(input = text)
    }

    fun reply(comment: CommunityComment) {
        val current = visibleComment(comment.id) ?: return
        _state.value = _state.value.copy(replyTo = current, editing = null)
    }

    fun edit(comment: CommunityComment) {
        val current = visibleComment(comment.id) ?: return
        if (current.author?.id == _state.value.userId) {
            _state.value = _state.value.copy(editing = current, replyTo = null, input = current.body.orEmpty())
        }
    }

    fun cancelReply() {
        _state.value = _state.value.copy(replyTo = null, editing = null, input = "")
    }

    fun submitComment() {
        val current = _state.value
        if (current.post?.status != "published") return
        if (current.input.isBlank() || current.input.trim().length > 2000) {
            fail(CommunityResult.Failure(CommunityError.VALIDATION, setOf("body")))
            return
        }
        if (!begin("submit")) return
        repository.saveComment(postId, current.editing?.id, current.replyTo?.id, current.input) {
            if (cleared) return@saveComment
            end("submit")
            when (it) {
                is CommunityResult.Success -> {
                    val thread = _state.value.thread
                    val comment = it.value
                    val updated =
                        if (current.editing != null) {
                            thread.copy(
                                comments = thread.comments + (comment.id to comment.copy(replies = emptyList())),
                            )
                        } else {
                            val parentId = current.replyTo?.id
                            thread
                                .merge(
                                    listOf(comment),
                                    parentId,
                                    thread.replyPages[parentId] ?: 0,
                                    parentId in thread.moreReplies,
                                ).let { merged ->
                                    if (parentId ==
                                        null
                                    ) {
                                        merged.copy(roots = listOf(comment.id) + thread.roots)
                                    } else {
                                        merged
                                    }
                                }
                        }
                    _state.value = _state.value.copy(input = "", replyTo = null, editing = null, thread = updated)
                    val request = generation
                    repository.post(postId) { result ->
                        if (cleared || request != generation) return@post
                        when (result) {
                            is CommunityResult.Success -> _state.value = _state.value.copy(post = result.value)
                            is CommunityResult.Failure -> fail(result)
                        }
                    }
                }
                is CommunityResult.Failure -> fail(it)
            }
        }
    }

    fun like(comment: CommunityComment) {
        if (visibleComment(comment.id) == null) return
        if (comment.isDeleted || !begin("comment:${comment.id}")) return
        repository.likeComment(comment.id, !comment.isLiked) {
            if (cleared) return@likeComment
            end("comment:${comment.id}")
            if (visibleComment(comment.id) == null) return@likeComment
            when (it) {
                is CommunityResult.Success ->
                    _state.value =
                        _state.value.copy(
                            thread =
                                _state.value.thread.copy(
                                    comments =
                                        _state.value.thread.comments +
                                            (comment.id to it.value.copy(replies = emptyList())),
                                ),
                        )
                is CommunityResult.Failure -> fail(it)
            }
        }
    }

    fun deleteComment(comment: CommunityComment) {
        val userId = _state.value.userId ?: return
        if (visibleComment(comment.id) == null) return
        if (comment.author?.id != userId || comment.isDeleted || !begin("comment:${comment.id}")) return
        repository.deleteComment(comment.id) {
            if (cleared) return@deleteComment
            end("comment:${comment.id}")
            if (it is CommunityResult.Failure) {
                fail(it)
            } else {
                val thread = _state.value.thread
                updateThread(
                    thread.copy(
                        comments = thread.comments + (comment.id to comment.copy(isDeleted = true)),
                    ),
                )
                _state.value = _state.value.copy(isLoading = false, commentsLoading = false)
                refresh()
            }
        }
    }

    private fun visibleComment(id: Long): CommunityComment? =
        _state.value.thread
            .rows()
            .firstOrNull { it.first.id == id }
            ?.first

    private fun updateThread(thread: CommunityThread) {
        val visibleIds = thread.rows().mapTo(mutableSetOf()) { it.first.id }
        _state.value =
            _state.value.copy(
                thread = thread,
                replyTo = _state.value.replyTo?.takeIf { it.id in visibleIds },
                editing = _state.value.editing?.takeIf { it.id in visibleIds },
            )
    }

    fun react(reaction: CommunityReaction) {
        val post = _state.value.post ?: return
        if (!begin("post")) return
        val enabled =
            when (reaction) {
                CommunityReaction.LIKE -> !post.isLiked
                CommunityReaction.SAVE -> !post.isSaved
                CommunityReaction.REPOST -> !post.isReposted
            }
        repository.react(postId, reaction, enabled) {
            if (cleared) return@react
            end("post")
            when (it) {
                is CommunityResult.Success -> _state.value = _state.value.copy(post = it.value)
                is CommunityResult.Failure -> fail(it)
            }
        }
    }

    fun deletePost() {
        val userId = _state.value.userId ?: return
        if (_state.value.post
                ?.author
                ?.id != userId ||
            !begin("post")
        ) {
            return
        }
        repository.deletePost(postId) {
            if (cleared) return@deletePost
            end("post")
            if (it is CommunityResult.Failure) fail(it) else _state.value = _state.value.copy(isDeleted = true)
        }
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    private fun begin(key: String): Boolean {
        if (cleared || System.currentTimeMillis() < retryAt || key in _state.value.busy) return false
        _state.value = _state.value.copy(busy = _state.value.busy + key, error = null)
        return true
    }

    private fun end(key: String) {
        _state.value = _state.value.copy(busy = _state.value.busy - key)
    }

    private fun fail(error: CommunityResult.Failure) {
        if (error.reason ==
            CommunityError.RATE_LIMIT
        ) {
            retryAt = System.currentTimeMillis() + error.retryAfterSeconds * 1000
        }
        _state.value = _state.value.copy(error = error, isLoading = false, commentsLoading = false)
    }

    override fun onCleared() {
        cleared = true
    }
}
