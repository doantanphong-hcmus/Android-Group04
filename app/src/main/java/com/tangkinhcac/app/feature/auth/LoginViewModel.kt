package com.tangkinhcac.app.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tangkinhcac.app.data.model.SocialProvider
import com.tangkinhcac.app.data.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LoginViewModel(
    private val authRepository: AuthRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun signIn(
        email: String,
        password: String,
    ) {
        // Ignore repeated taps while the authentication service is handling the current request.
        if (_uiState.value.isLoading) {
            return
        }

        val normalizedEmail = email.trim()
        val validationError = validate(normalizedEmail, password)

        if (validationError != null) {
            _uiState.value = LoginUiState(error = validationError)
            return
        }

        _uiState.value = LoginUiState(isLoading = true)

        authRepository.signIn(
            email = normalizedEmail,
            password = password,
            onResult = ::showResult,
        )
    }

    /** Blocks other sign-in attempts while the provider screen is open. Returns false if one is already running. */
    fun startSocialSignIn(): Boolean {
        if (_uiState.value.isLoading) {
            return false
        }
        _uiState.value = LoginUiState(isLoading = true)
        return true
    }

    fun completeSocialSignIn(
        provider: SocialProvider,
        providerToken: String,
    ) {
        _uiState.value = LoginUiState(isLoading = true)
        authRepository.signInWithProvider(provider, providerToken, ::showResult)
    }

    fun cancelSocialSignIn() {
        _uiState.value = LoginUiState()
    }

    fun failSocialSignIn(error: LoginUiState.Error = LoginUiState.Error.SOCIAL_SIGN_IN_FAILED) {
        _uiState.value = LoginUiState(error = error)
    }

    private fun showResult(result: AuthRepository.SignInResult) {
        _uiState.value =
            when (result) {
                AuthRepository.SignInResult.Success ->
                    LoginUiState(isAuthenticated = true)

                is AuthRepository.SignInResult.Failure ->
                    LoginUiState(error = result.reason.toUiError())
            }
    }

    fun clearError() {
        if (_uiState.value.error != null) {
            _uiState.value = _uiState.value.copy(error = null)
        }
    }

    private fun validate(
        email: String,
        password: String,
    ): LoginUiState.Error? =
        when {
            email.isEmpty() -> LoginUiState.Error.EMAIL_REQUIRED
            !EMAIL_PATTERN.matches(email) -> LoginUiState.Error.EMAIL_INVALID
            password.isEmpty() -> LoginUiState.Error.PASSWORD_REQUIRED
            else -> null
        }

    private fun AuthRepository.FailureReason.toUiError(): LoginUiState.Error =
        when (this) {
            AuthRepository.FailureReason.INVALID_CREDENTIALS -> LoginUiState.Error.INVALID_CREDENTIALS
            AuthRepository.FailureReason.INVALID_SOCIAL_TOKEN -> LoginUiState.Error.SOCIAL_SIGN_IN_FAILED
            AuthRepository.FailureReason.NETWORK -> LoginUiState.Error.NETWORK
            AuthRepository.FailureReason.TOO_MANY_REQUESTS -> LoginUiState.Error.TOO_MANY_REQUESTS
            AuthRepository.FailureReason.SERVICE_UNAVAILABLE -> LoginUiState.Error.SERVICE_UNAVAILABLE
            AuthRepository.FailureReason.UNKNOWN -> LoginUiState.Error.UNKNOWN
        }

    companion object {
        fun factory(authRepository: AuthRepository): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    LoginViewModel(authRepository)
                }
            }
    }
}
