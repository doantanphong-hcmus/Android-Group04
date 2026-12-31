package com.tangkinhcac.app.feature.community

import androidx.lifecycle.ViewModel
import com.tangkinhcac.app.data.model.CommunityProfile
import com.tangkinhcac.app.data.repository.CommunityError
import com.tangkinhcac.app.data.repository.CommunityRepository
import com.tangkinhcac.app.data.repository.CommunityResult
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

data class CommunityFollowState(
    val userId: Long? = null,
    val following: Map<Long, Boolean> = emptyMap(),
    val busy: Set<Long> = emptySet(),
)

class CommunityFollowViewModel(
    private val repository: CommunityRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(CommunityFollowState())
    val state = _state.asStateFlow()
    private val _updates = MutableSharedFlow<CommunityProfile>(extraBufferCapacity = 1)
    val updates = _updates.asSharedFlow()
    private var generation = 0
    private var retryAt = 0L

    fun identify(userId: Long?) {
        if (userId == null || userId == _state.value.userId) return
        generation++
        retryAt = 0
        _state.value = CommunityFollowState(userId = userId)
    }

    fun remember(profile: CommunityProfile) {
        if (_state.value.userId == null || profile.author.id in _state.value.busy) return
        _state.value =
            _state.value.copy(following = _state.value.following + (profile.author.id to profile.isFollowing))
    }

    fun rememberFollowing(ids: List<Long>) {
        if (_state.value.userId == null) return
        val known = ids.filterNot { it in _state.value.busy }.associateWith { true }
        _state.value = _state.value.copy(following = _state.value.following + known)
    }

    fun follow(
        authorId: Long,
        done: (CommunityResult.Failure?) -> Unit,
    ) {
        val current = _state.value
        if (current.userId == null ||
            authorId == current.userId ||
            authorId in current.busy ||
            current.following[authorId] == true
        ) {
            return
        }
        if (System.currentTimeMillis() < retryAt) {
            done(
                CommunityResult.Failure(
                    CommunityError.RATE_LIMIT,
                    retryAfterSeconds = (retryAt - System.currentTimeMillis()) / 1000 + 1,
                ),
            )
            return
        }
        val request = generation
        _state.value = current.copy(busy = current.busy + authorId)
        repository.follow(authorId, true) { result ->
            if (request != generation) return@follow
            _state.value = _state.value.copy(busy = _state.value.busy - authorId)
            when (result) {
                is CommunityResult.Success -> {
                    remember(result.value)
                    _updates.tryEmit(result.value)
                    done(null)
                }
                is CommunityResult.Failure -> {
                    if (result.reason == CommunityError.RATE_LIMIT) {
                        retryAt = System.currentTimeMillis() + result.retryAfterSeconds.coerceIn(1, 3600) * 1000
                    }
                    done(result)
                }
            }
        }
    }

    override fun onCleared() {
        generation++
    }
}
