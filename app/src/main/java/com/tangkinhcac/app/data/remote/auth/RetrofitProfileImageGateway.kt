package com.tangkinhcac.app.data.remote.auth

import com.tangkinhcac.app.data.local.auth.AuthTokenStore
import com.tangkinhcac.app.data.repository.ProfileImageKind
import com.tangkinhcac.app.data.repository.ProfileImageRepository
import com.tangkinhcac.app.data.repository.ProfileImageRepository.Error
import com.tangkinhcac.app.data.repository.ProfileImageRepository.Result
import com.tangkinhcac.app.data.repository.ProfileImageUnavailable
import com.tangkinhcac.app.data.repository.ProfileImageUpload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import retrofit2.Retrofit
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale

internal class RetrofitProfileImageGateway(
    retrofit: Retrofit,
    private val tokenStore: AuthTokenStore,
    private val publicClient: OkHttpClient = OkHttpClient.Builder().followRedirects(false).build(),
) : ProfileImageRepository {
    private val api = retrofit.create(AuthApi::class.java)

    override fun upload(
        kind: ProfileImageKind,
        image: ProfileImageUpload,
        done: (Result) -> Unit,
    ) {
        val extension =
            when (image.mimeType) {
                "image/jpeg" -> "jpg"
                "image/png" -> "png"
                "image/webp" -> "webp"
                else -> null
            }
        if (extension == null || image.bytes.isEmpty() || image.bytes.size > MAX_BYTES) {
            done(Result.Failure(Error.INVALID_IMAGE))
            return
        }
        val path = kind.name.lowercase(Locale.ROOT)
        api
            .uploadProfileImage(
                path,
                MultipartBody.Part.createFormData(
                    "image",
                    "$path.$extension",
                    image.bytes.toRequestBody(image.mimeType.toMediaType()),
                ),
            ).enqueue(
                object : Callback<CurrentUserApiResponse> {
                    override fun onResponse(
                        call: Call<CurrentUserApiResponse>,
                        response: Response<CurrentUserApiResponse>,
                    ) {
                        if (response.isSuccessful) {
                            val user = runCatching { requireNotNull(response.body()).data.toUserAccount() }.getOrNull()
                            val url =
                                when (kind) {
                                    ProfileImageKind.AVATAR -> user?.avatarUrl
                                    ProfileImageKind.COVER -> user?.coverUrl
                                }
                            if (user != null && !url.isNullOrBlank()) {
                                done(Result.Success(user))
                            } else {
                                done(Result.Failure(Error.SERVER))
                            }
                        } else {
                            if (response.code() == 401) tokenStore.clear()
                            done(
                                Result.Failure(
                                    when (response.code()) {
                                        401 -> Error.UNAUTHENTICATED
                                        422 -> Error.INVALID_IMAGE
                                        429 -> Error.RATE_LIMITED
                                        else -> Error.SERVER
                                    },
                                    if (response.code() ==
                                        429
                                    ) {
                                        response.headers()["Retry-After"]?.toLongOrNull()?.coerceIn(1, 3600) ?: 60
                                    } else {
                                        0
                                    },
                                ),
                            )
                        }
                    }

                    override fun onFailure(
                        call: Call<CurrentUserApiResponse>,
                        error: Throwable,
                    ) {
                        done(Result.Failure(if (error is IOException) Error.NETWORK else Error.SERVER))
                    }
                },
            )
    }

    override suspend fun image(url: String): ByteArray =
        withContext(Dispatchers.IO) {
            publicClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) throw ProfileImageUnavailable(response.code in setOf(403, 404))
                val body = response.body ?: throw IOException("Missing profile image")
                require(body.contentLength() <= MAX_BYTES)
                val output = ByteArrayOutputStream()
                body.byteStream().use { stream ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        require(output.size() + count <= MAX_BYTES)
                        output.write(buffer, 0, count)
                    }
                }
                output.toByteArray()
            }
        }

    private companion object {
        const val MAX_BYTES = 5 * 1024 * 1024
    }
}
