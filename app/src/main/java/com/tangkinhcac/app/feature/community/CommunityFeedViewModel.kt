package com.tangkinhcac.app.feature.community

import androidx.lifecycle.ViewModel
import com.tangkinhcac.app.data.model.CommunityNotification
import com.tangkinhcac.app.data.model.CommunityPost
import com.tangkinhcac.app.data.model.CommunityProfile
import com.tangkinhcac.app.data.model.CommunityTopic
import com.tangkinhcac.app.data.repository.AuthRepository
import com.tangkinhcac.app.data.repository.CommunityError
import com.tangkinhcac.app.data.repository.CommunityFeed
import com.tangkinhcac.app.data.repository.CommunityReaction
import com.tangkinhcac.app.data.repository.CommunityRepository
import com.tangkinhcac.app.data.repository.CommunityResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CommunityFeedState(
    val feed: CommunityFeed = CommunityFeed.PUBLIC,
    val key: String = "",
    val posts: List<CommunityPost> = emptyList(),
    val notifications: List<CommunityNotification> = emptyList(),
    val profile: CommunityProfile? = null,
    val topics: List<CommunityTopic> = emptyList(),
    val topicsLoaded: Boolean = false,
    val userId: Long? = null,
    val isLoading: Boolean = false,
    val page: Int = 0,
    val hasMore: Boolean = false,
    val failedPage: Int? = null,
    val busy: Set<Long> = emptySet(),
    val error: CommunityResult.Failure? = null,
)

class CommunityFeedViewModel(
    private val repository: CommunityRepository,
    auth: AuthRepository,
    val notificationsOnly: Boolean = false,
) : ViewModel() {
    private val _state = MutableStateFlow(CommunityFeedState())
    val state = _state.asStateFlow()
    private var generation = 0
    private var cleared = false
    private var retryAt = 0L

    init {
        auth.getCurrentUser { result ->
            if (!cleared && result is AuthRepository.CurrentUserResult.Success) {
                _state.value = _state.value.copy(userId = result.user.id)
            }
        }
    }

    fun select(
        feed: CommunityFeed,
        key: String = "",
    ) {
        if (feed == CommunityFeed.SEARCH && key.trim().length !in 2..100) {
            fail(CommunityResult.Failure(CommunityError.VALIDATION))
            return
        }
        generation++
        _state.value =
            CommunityFeedState(
                feed = feed,
                key = key.trim(),
                userId = _state.value.userId,
                topics = _state.value.topics,
                topicsLoaded = _state.value.topicsLoaded,
            )
        refresh()
        if (feed == CommunityFeed.AUTHOR) {
            val request = generation
            repository.profile(key.toLong()) { result ->
                if (cleared || request != generation) return@profile
                when (result) {
                    is CommunityResult.Success -> _state.value = _state.value.copy(profile = result.value)
                    is CommunityResult.Failure -> fail(result)
                }
            }
        }
    }

    fun refresh() {
        generation++
        load(1, generation)
    }

    fun more() {
        val current = _state.value
        if (!current.isLoading &&
            System.currentTimeMillis() >= retryAt &&
            (current.hasMore || current.failedPage != null)
        ) {
            load(current.failedPage ?: (current.page + 1), generation)
        }
    }

    fun retry() {
        if (_state.value.failedPage != null) more() else refresh()
    }

    fun prefetch(
        lastVisibleRow: Int,
        totalRows: Int,
    ) {
        val current = _state.value
        if (current.error != null || current.failedPage != null || lastVisibleRow !in 0 until totalRows) return
        if (totalRows - lastVisibleRow - 1 <= 3) more()
    }

    private fun load(
        page: Int,
        request: Int,
    ) {
        _state.value = _state.value.copy(isLoading = true, error = null, failedPage = null)
        if (notificationsOnly) {
            repository.notifications(page) { result ->
                if (cleared || request != generation) return@notifications
                when (result) {
                    is CommunityResult.Success ->
                        _state.value =
                            _state.value.copy(
                                notifications =
                                    (
                                        (if (page == 1) emptyList() else _state.value.notifications) +
                                            result.value.items
                                    ).distinctBy { it.id },
                                page = result.value.page,
                                hasMore = result.value.page < result.value.lastPage && result.value.items.isNotEmpty(),
                                isLoading = false,
                            )
                    is CommunityResult.Failure -> fail(result, page)
                }
            }
        } else {
            val current = _state.value
            repository.posts(current.feed, current.key, page) { result ->
                if (cleared || request != generation) return@posts
                when (result) {
                    is CommunityResult.Success ->
                        _state.value =
                            _state.value.copy(
                                posts =
                                    ((if (page == 1) emptyList() else _state.value.posts) + result.value.items)
                                        .distinctBy { it.id },
                                page = result.value.page,
                                hasMore = result.value.page < result.value.lastPage && result.value.items.isNotEmpty(),
                                isLoading = false,
                            )
                    is CommunityResult.Failure -> fail(result, page)
                }
            }
        }
    }

    fun react(
        post: CommunityPost,
        reaction: CommunityReaction,
    ) {
        val currentPost = _state.value.posts.firstOrNull { it.id == post.id } ?: return
        if (!begin(post.id)) return
        val request = generation
        val enabled =
            when (reaction) {
                CommunityReaction.LIKE -> !currentPost.isLiked
                CommunityReaction.SAVE -> !currentPost.isSaved
                CommunityReaction.REPOST -> !currentPost.isReposted
            }
        repository.react(post.id, reaction, enabled) { result ->
            if (cleared) return@react
            _state.value = _state.value.copy(busy = _state.value.busy - post.id)
            if (request != generation) return@react
            when (result) {
                is CommunityResult.Success ->
                    _state.value =
                        _state.value.copy(
                            posts =
                                _state.value.posts
                                    .map { if (it.id == post.id) result.value else it }
                                    .filter { _state.value.feed != CommunityFeed.SAVED || it.isSaved },
                        )
                is CommunityResult.Failure -> {
                    if (result.reason == CommunityError.NOT_FOUND) {
                        _state.value = _state.value.copy(posts = _state.value.posts.filterNot { it.id == post.id })
                    }
                    fail(result)
                }
            }
        }
    }

    fun loadTopics() {
        repository.topics { result ->
            if (cleared) return@topics
            when (result) {
                is CommunityResult.Success ->
                    _state.value =
                        _state.value.copy(topics = result.value, topicsLoaded = true)
                is CommunityResult.Failure -> fail(result)
            }
        }
    }

    fun deletePost(id: Long) {
        val userId = _state.value.userId ?: return
        if (_state.value.posts
                .firstOrNull { it.id == id }
                ?.author
                ?.id != userId ||
            !begin(id)
        ) {
            return
        }
        repository.deletePost(id) { result ->
            if (cleared) return@deletePost
            _state.value = _state.value.copy(busy = _state.value.busy - id)
            when (result) {
                is CommunityResult.Success ->
                    _state.value =
                        _state.value.copy(posts = _state.value.posts.filterNot { it.id == id })
                is CommunityResult.Failure -> fail(result)
            }
        }
    }

    fun followUpdated(profile: CommunityProfile) {
        if (_state.value.profile
                ?.author
                ?.id == profile.author.id
        ) {
            _state.value = _state.value.copy(profile = profile)
        }
    }

    fun follow() {
        val profile = _state.value.profile ?: return
        if (!begin(profile.author.id)) return
        repository.follow(profile.author.id, !profile.isFollowing) { result ->
            if (cleared) return@follow
            _state.value = _state.value.copy(busy = _state.value.busy - profile.author.id)
            if (_state.value.profile
                    ?.author
                    ?.id != profile.author.id
            ) {
                return@follow
            }
            when (result) {
                is CommunityResult.Success -> _state.value = _state.value.copy(profile = result.value)
                is CommunityResult.Failure -> fail(result)
            }
        }
    }

    fun read(
        notification: CommunityNotification,
        open: (CommunityNotification) -> Unit,
    ) {
        if (!begin(notification.id)) return
        repository.readNotification(notification.id) { result ->
            if (cleared) return@readNotification
            _state.value = _state.value.copy(busy = _state.value.busy - notification.id)
            when (result) {
                is CommunityResult.Success -> {
                    _state.value =
                        _state.value.copy(
                            notifications =
                                _state.value.notifications.map {
                                    if (it.id == notification.id) result.value else it
                                },
                        )
                    open(result.value)
                }
                is CommunityResult.Failure -> fail(result)
            }
        }
    }

    fun readAll() {
        if (!begin(0)) return
        repository.readAllNotifications {
            if (cleared) return@readAllNotifications
            _state.value = _state.value.copy(busy = _state.value.busy - 0L)
            if (it is CommunityResult.Failure) fail(it) else refresh()
        }
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    private fun begin(id: Long): Boolean {
        if (System.currentTimeMillis() < retryAt || id in _state.value.busy) return false
        _state.value = _state.value.copy(busy = _state.value.busy + id, error = null)
        return true
    }

    private fun fail(
        error: CommunityResult.Failure,
        page: Int? = null,
    ) {
        if (error.reason ==
            CommunityError.RATE_LIMIT
        ) {
            retryAt = System.currentTimeMillis() + error.retryAfterSeconds * 1000
        }
        _state.value =
            _state.value.copy(
                isLoading = if (page != null) false else _state.value.isLoading,
                error = error,
                failedPage = page ?: _state.value.failedPage,
            )
    }

    override fun onCleared() {
        cleared = true
    }
}
