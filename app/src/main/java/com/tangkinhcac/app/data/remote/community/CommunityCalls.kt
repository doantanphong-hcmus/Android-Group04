package com.tangkinhcac.app.data.remote.community

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.tangkinhcac.app.data.local.auth.AuthTokenStore
import com.tangkinhcac.app.data.repository.CommunityError
import com.tangkinhcac.app.data.repository.CommunityResult
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.io.IOException

/** Maps calls to [CommunityResult] the same way for every gateway that shares the Community error contract. */
internal abstract class CommunityCalls(
    private val tokenStore: AuthTokenStore,
    private val gson: Gson,
) {
    protected fun <T, R> Call<T>.mapped(
        done: (CommunityResult<R>) -> Unit,
        map: (T) -> R,
    ) {
        enqueue(
            object : Callback<T> {
                override fun onResponse(
                    call: Call<T>,
                    response: Response<T>,
                ) {
                    if (!response.isSuccessful) {
                        done(failure(response))
                        return
                    }
                    val result =
                        try {
                            CommunityResult.Success(map(requireNotNull(response.body())))
                        } catch (_: RuntimeException) {
                            CommunityResult.Failure(CommunityError.SERVER)
                        }
                    done(result)
                }

                override fun onFailure(
                    call: Call<T>,
                    error: Throwable,
                ) {
                    done(
                        CommunityResult.Failure(
                            if (error is IOException) CommunityError.NETWORK else CommunityError.SERVER,
                        ),
                    )
                }
            },
        )
    }

    protected fun Call<Unit>.empty(done: (CommunityResult<Unit>) -> Unit) {
        enqueue(
            object : Callback<Unit> {
                override fun onResponse(
                    call: Call<Unit>,
                    response: Response<Unit>,
                ) {
                    done(if (response.isSuccessful) CommunityResult.Success(Unit) else failure(response))
                }

                override fun onFailure(
                    call: Call<Unit>,
                    error: Throwable,
                ) {
                    done(
                        CommunityResult.Failure(
                            if (error is IOException) CommunityError.NETWORK else CommunityError.SERVER,
                        ),
                    )
                }
            },
        )
    }

    private fun failure(response: Response<*>): CommunityResult.Failure {
        val error =
            response.errorBody()?.use { body ->
                runCatching {
                    gson
                        .fromJson(
                            body.charStream(),
                            JsonObject::class.java,
                        )?.getAsJsonObject("error")
                }.getOrNull()
            }
        if (response.code() == 401) tokenStore.clear()
        return CommunityResult.Failure(
            reason =
                when (response.code()) {
                    401 -> CommunityError.SIGN_IN
                    403 -> CommunityError.FORBIDDEN
                    404 -> CommunityError.NOT_FOUND
                    409 -> CommunityError.CONFLICT
                    422 -> CommunityError.VALIDATION
                    429 -> CommunityError.RATE_LIMIT
                    else -> CommunityError.SERVER
                },
            fields = runCatching { error?.getAsJsonObject("fields")?.keySet().orEmpty() }.getOrDefault(emptySet()),
            retryAfterSeconds = response.headers()["Retry-After"]?.toLongOrNull()?.coerceAtLeast(1) ?: 60,
        )
    }
}
