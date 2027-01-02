package com.tangkinhcac.app.feature.auth

import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.widget.AppCompatButton
import androidx.core.view.isVisible
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.facebook.CallbackManager
import com.facebook.FacebookCallback
import com.facebook.FacebookException
import com.facebook.login.LoginManager
import com.facebook.login.LoginResult
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.tangkinhcac.app.BuildConfig
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import com.tangkinhcac.app.data.model.SocialProvider
import com.tangkinhcac.app.ui.applySystemBarPadding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class LoginFragment : Fragment(R.layout.fragment_login) {
    private val viewModel: LoginViewModel by viewModels {
        val application = requireActivity().application as TangKinhCacApplication
        LoginViewModel.factory(application.authRepository)
    }

    private val facebookCallbackManager = CallbackManager.Factory.create()

    // The result reaches the callback registered in onViewCreated, also after the activity is recreated.
    private val facebookLogin =
        registerForActivityResult(
            LoginManager.getInstance().createLogInActivityResultContract(facebookCallbackManager),
        ) {}

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)

        val content = view.findViewById<View>(R.id.login_content)
        val emailInput = view.findViewById<TextInputLayout>(R.id.email_input)
        val passwordInput = view.findViewById<TextInputLayout>(R.id.password_input)
        val emailEditText = view.findViewById<TextInputEditText>(R.id.email_edit_text)
        val passwordEditText = view.findViewById<TextInputEditText>(R.id.password_edit_text)
        val loginButton = view.findViewById<AppCompatButton>(R.id.login_button)
        val googleButton = view.findViewById<ImageButton>(R.id.google_button)
        val facebookButton = view.findViewById<ImageButton>(R.id.facebook_button)
        val loginProgress = view.findViewById<ProgressBar>(R.id.login_progress)
        val loginError = view.findViewById<TextView>(R.id.login_error)
        val registerLink = view.findViewById<TextView>(R.id.register_link)

        content.applySystemBarPadding()

        loginButton.setOnClickListener {
            viewModel.signIn(
                email = emailEditText.text?.toString().orEmpty(),
                password = passwordEditText.text?.toString().orEmpty(),
            )
        }

        googleButton.setOnClickListener {
            if (viewModel.startSocialSignIn()) {
                viewLifecycleOwner.lifecycleScope.launch { signInWithGoogle() }
            }
        }

        LoginManager.getInstance().registerCallback(facebookCallbackManager, facebookCallback)
        facebookButton.setOnClickListener {
            if (viewModel.startSocialSignIn()) {
                facebookLogin.launch(FACEBOOK_PERMISSIONS)
            }
        }

        registerLink.setOnClickListener {
            findNavController().navigate(R.id.action_loginFragment_to_registerFragment)
        }

        passwordEditText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                loginButton.performClick()
                true
            } else {
                false
            }
        }

        // Collection stops with the Fragment view lifecycle, preventing updates to a destroyed view.
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    emailInput.isEnabled = !state.isLoading
                    passwordInput.isEnabled = !state.isLoading
                    loginButton.isEnabled = !state.isLoading
                    googleButton.isEnabled = !state.isLoading
                    facebookButton.isEnabled = !state.isLoading
                    loginButton.text =
                        if (state.isLoading) {
                            ""
                        } else {
                            getString(R.string.login_button)
                        }
                    loginProgress.isVisible = state.isLoading

                    loginError.text = state.error?.toMessage()
                    loginError.isVisible = state.error != null

                    if (
                        state.isAuthenticated &&
                        findNavController().currentDestination?.id == R.id.loginFragment
                    ) {
                        // The navigation action removes Login from the back stack after authentication.
                        findNavController().navigate(R.id.action_loginFragment_to_homeFragment)
                    }
                }
            }
        }
    }

    private suspend fun signInWithGoogle() {
        val request =
            GetCredentialRequest
                .Builder()
                .addCredentialOption(GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).build())
                .build()
        try {
            val credential =
                CredentialManager
                    .create(requireContext())
                    .getCredential(requireActivity(), request)
                    .credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                viewModel.completeSocialSignIn(
                    SocialProvider.GOOGLE,
                    GoogleIdTokenCredential.createFrom(credential.data).idToken,
                )
            } else {
                viewModel.failSocialSignIn()
            }
        } catch (exception: GetCredentialCancellationException) {
            // Google also reports a wrong package or SHA-1 as a cancellation, so leave a trace.
            Log.w(TAG, "Google sign-in was cancelled", exception)
            viewModel.cancelSocialSignIn()
        } catch (exception: NoCredentialException) {
            Log.w(TAG, "No Google account is available", exception)
            viewModel.failSocialSignIn(LoginUiState.Error.NO_GOOGLE_ACCOUNT)
        } catch (exception: GetCredentialException) {
            Log.w(TAG, "Google sign-in failed", exception)
            viewModel.failSocialSignIn()
        } catch (exception: GoogleIdTokenParsingException) {
            Log.w(TAG, "Google sign-in returned an unreadable credential", exception)
            viewModel.failSocialSignIn()
        } catch (exception: CancellationException) {
            // The view went away (for example on rotation); do not leave the ViewModel loading forever.
            viewModel.cancelSocialSignIn()
            throw exception
        }
    }

    private val facebookCallback =
        object : FacebookCallback<LoginResult> {
            override fun onSuccess(result: LoginResult) {
                val token = result.accessToken.token
                // Our server owns the session, so the SDK must not keep the Facebook token on the device.
                LoginManager.getInstance().logOut()
                viewModel.completeSocialSignIn(SocialProvider.FACEBOOK, token)
            }

            override fun onCancel() = viewModel.cancelSocialSignIn()

            override fun onError(error: FacebookException) {
                Log.w(TAG, "Facebook sign-in failed", error)
                viewModel.failSocialSignIn()
            }
        }

    private fun LoginUiState.Error.toMessage(): String =
        getString(
            when (this) {
                LoginUiState.Error.EMAIL_REQUIRED -> R.string.login_error_email_required
                LoginUiState.Error.EMAIL_INVALID -> R.string.login_error_email_invalid
                LoginUiState.Error.PASSWORD_REQUIRED -> R.string.login_error_password_required
                LoginUiState.Error.INVALID_CREDENTIALS -> R.string.login_error_invalid_credentials
                LoginUiState.Error.SOCIAL_SIGN_IN_FAILED -> R.string.login_error_social
                LoginUiState.Error.NO_GOOGLE_ACCOUNT -> R.string.login_error_no_google_account
                LoginUiState.Error.NETWORK -> R.string.login_error_network
                LoginUiState.Error.TOO_MANY_REQUESTS -> R.string.login_error_too_many_requests
                LoginUiState.Error.SERVICE_UNAVAILABLE -> R.string.login_error_service_unavailable
                LoginUiState.Error.UNKNOWN -> R.string.login_error_unknown
            },
        )

    private companion object {
        const val TAG = "LoginFragment"
        val FACEBOOK_PERMISSIONS = listOf("public_profile", "email")
    }
}
