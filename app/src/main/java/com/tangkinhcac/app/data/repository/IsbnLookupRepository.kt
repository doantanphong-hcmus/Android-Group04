package com.tangkinhcac.app.data.repository

import com.tangkinhcac.app.data.model.IsbnLookup

interface IsbnLookupRepository {
    suspend fun lookup(isbn: String): Outcome

    sealed interface Outcome {
        data class Success(
            val result: IsbnLookup,
        ) : Outcome

        data class Failure(
            val reason: Reason,
            val retryAfterSeconds: Int = 0,
            val requestId: String? = null,
        ) : Outcome
    }

    enum class Reason {
        INVALID_ISBN,
        UNAUTHENTICATED,
        RATE_LIMITED,
        INVALID_RESPONSE,
        UNAVAILABLE,
        TIMEOUT,
        NETWORK,
        SERVER_ERROR,
        UNEXPECTED_RESPONSE,
    }
}
