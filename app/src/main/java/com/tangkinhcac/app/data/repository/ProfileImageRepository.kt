package com.tangkinhcac.app.data.repository

import com.tangkinhcac.app.data.model.UserAccount
import java.io.IOException

enum class ProfileImageKind { AVATAR, COVER }

data class ProfileImageUpload(
    val bytes: ByteArray,
    val mimeType: String,
)

interface ProfileImageRepository {
    fun upload(
        kind: ProfileImageKind,
        image: ProfileImageUpload,
        done: (Result) -> Unit,
    )

    suspend fun image(url: String): ByteArray

    sealed interface Result {
        data class Success(
            val user: UserAccount,
        ) : Result

        data class Failure(
            val reason: Error,
            val retryAfterSeconds: Long = 0,
        ) : Result
    }

    enum class Error { INVALID_IMAGE, UNAUTHENTICATED, RATE_LIMITED, NETWORK, SERVER }
}

class ProfileImageUnavailable(
    val shouldRefresh: Boolean,
) : IOException("Profile image unavailable")
