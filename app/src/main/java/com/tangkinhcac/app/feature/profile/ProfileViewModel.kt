package com.tangkinhcac.app.feature.profile

import androidx.lifecycle.ViewModel
import com.tangkinhcac.app.data.model.CommunityProfile
import com.tangkinhcac.app.data.model.UserAccount
import com.tangkinhcac.app.data.repository.AuthRepository
import com.tangkinhcac.app.data.repository.CommunityRepository
import com.tangkinhcac.app.data.repository.CommunityResult
import com.tangkinhcac.app.data.repository.ProfileImageKind
import com.tangkinhcac.app.data.repository.ProfileImageRepository
import com.tangkinhcac.app.data.repository.ProfileImageUpload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ProfileState(
    val user: UserAccount? = null,
    val hasUserError: Boolean = false,
    val isLoading: Boolean = false,
    val kind: ProfileImageKind = ProfileImageKind.AVATAR,
    val selectedUri: String? = null,
    val isUploading: Boolean = false,
    val error: ProfileImageRepository.Error? = null,
    val retryAfterSeconds: Long = 0,
    val uploadVersion: Int = 0,
    val socialProfile: CommunityProfile? = null,
    val isLoadingSocial: Boolean = false,
    val hasSocialError: Boolean = false,
)

class ProfileViewModel(
    private val auth: AuthRepository,
    private val images: ProfileImageRepository,
    private val community: CommunityRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ProfileState())
    val state = _state.asStateFlow()
    private var generation = 0
    private var cleared = false
    private var isSubmitted = false
    private var retryAt = 0L
    private val refreshedImages = mutableSetOf<String>()
    private var socialGeneration = 0

    fun load() {
        if (_state.value.isUploading || _state.value.isLoading) return
        val request = ++generation
        _state.value = _state.value.copy(isLoading = true)
        auth.getCurrentUser { result ->
            if (cleared || request != generation) return@getCurrentUser
            _state.value =
                when (result) {
                    is AuthRepository.CurrentUserResult.Success ->
                        _state.value.copy(
                            user = result.user,
                            hasUserError = false,
                            isLoading = false,
                            socialProfile = _state.value.socialProfile?.takeIf { it.author.id == result.user.id },
                        )
                    else -> _state.value.copy(hasUserError = true, isLoading = false)
                }
            if (result is AuthRepository.CurrentUserResult.Success) refreshSocial()
        }
    }

    fun refreshSocial() {
        val userId = _state.value.user?.id ?: return
        val request = ++socialGeneration
        _state.value = _state.value.copy(isLoadingSocial = true, hasSocialError = false)
        community.profile(userId) { result ->
            if (cleared || request != socialGeneration || _state.value.user?.id != userId) return@profile
            _state.value =
                when (result) {
                    is CommunityResult.Success ->
                        _state.value.copy(socialProfile = result.value, isLoadingSocial = false, hasSocialError = false)
                    is CommunityResult.Failure -> _state.value.copy(isLoadingSocial = false, hasSocialError = true)
                }
        }
    }

    fun refreshImage(url: String) {
        if (!_state.value.isUploading && refreshedImages.add(url)) load()
    }

    fun choose(kind: ProfileImageKind) {
        if (_state.value.isUploading) return
        _state.value = _state.value.copy(kind = kind, selectedUri = null, error = null)
    }

    fun select(uri: String) {
        if (!_state.value.isUploading) _state.value = _state.value.copy(selectedUri = uri, error = null)
    }

    fun beginUpload(): Boolean {
        if (_state.value.selectedUri == null || _state.value.isUploading) return false
        val remaining = retryAt - System.currentTimeMillis()
        if (remaining > 0) {
            _state.value =
                _state.value.copy(
                    error = ProfileImageRepository.Error.RATE_LIMITED,
                    retryAfterSeconds = (remaining + 999) / 1000,
                )
            return false
        }
        generation++
        isSubmitted = false
        _state.value = _state.value.copy(isUploading = true, isLoading = false, error = null)
        return true
    }

    fun upload(image: ProfileImageUpload) {
        if (!_state.value.isUploading || isSubmitted) return
        isSubmitted = true
        images.upload(_state.value.kind, image) { result ->
            if (cleared || !isSubmitted) return@upload
            isSubmitted = false
            _state.value =
                when (result) {
                    is ProfileImageRepository.Result.Success ->
                        _state.value.copy(
                            user = result.user,
                            hasUserError = false,
                            selectedUri = null,
                            isUploading = false,
                            error = null,
                            uploadVersion = _state.value.uploadVersion + 1,
                        )
                    is ProfileImageRepository.Result.Failure -> {
                        retryAt = System.currentTimeMillis() + result.retryAfterSeconds * 1000
                        _state.value.copy(
                            isUploading = false,
                            error = result.reason,
                            retryAfterSeconds = result.retryAfterSeconds,
                        )
                    }
                }
        }
    }

    fun invalidImage() {
        if (isSubmitted) return
        _state.value = _state.value.copy(isUploading = false, error = ProfileImageRepository.Error.INVALID_IMAGE)
    }

    fun cancelPreparation() {
        if (isSubmitted) return
        _state.value = _state.value.copy(isUploading = false)
    }

    override fun onCleared() {
        cleared = true
    }
}
