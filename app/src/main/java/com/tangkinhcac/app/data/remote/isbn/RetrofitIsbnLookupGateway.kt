package com.tangkinhcac.app.data.remote.isbn

import com.google.gson.JsonObject
import com.tangkinhcac.app.data.local.auth.AuthTokenStore
import com.tangkinhcac.app.data.model.IsbnLookup
import com.tangkinhcac.app.data.repository.IsbnLookupRepository
import com.tangkinhcac.app.data.repository.IsbnLookupRepository.Outcome
import com.tangkinhcac.app.data.repository.IsbnLookupRepository.Reason
import kotlinx.coroutines.CancellationException
import retrofit2.Retrofit
import java.io.IOException
import java.io.InterruptedIOException

internal class RetrofitIsbnLookupGateway(
    retrofit: Retrofit,
    private val tokenStore: AuthTokenStore,
) : IsbnLookupRepository {
    private val api = retrofit.create(IsbnLookupApi::class.java)

    override suspend fun lookup(isbn: String): Outcome =
        try {
            val response = api.lookup(mapOf("isbn" to isbn))
            if (response.isSuccessful) {
                val result = requireNotNull(response.body()).getAsJsonObject("data").toLookup()
                require(result.isbn == isbn)
                Outcome.Success(result)
            } else {
                if (response.code() == 401) tokenStore.clear()
                Outcome.Failure(
                    when (response.code()) {
                        401 -> Reason.UNAUTHENTICATED
                        422 -> Reason.INVALID_ISBN
                        429 -> Reason.RATE_LIMITED
                        502 -> Reason.INVALID_RESPONSE
                        503 -> Reason.UNAVAILABLE
                        504 -> Reason.TIMEOUT
                        else -> Reason.UNAVAILABLE
                    },
                    response.headers()["Retry-After"]?.toIntOrNull()?.coerceIn(0, 3600)
                        ?: if (response.code() == 429) 60 else 0,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: InterruptedIOException) {
            Outcome.Failure(Reason.TIMEOUT)
        } catch (_: IOException) {
            Outcome.Failure(Reason.NETWORK)
        } catch (_: RuntimeException) {
            Outcome.Failure(Reason.INVALID_RESPONSE)
        }
}

internal fun JsonObject.toLookup(): IsbnLookup {
    val status = get("status").asString
    require(status in setOf("found", "not_found"))
    require(get("language").asString == "vi")
    val sources =
        getAsJsonArray("sources").map {
            val source = it.asJsonObject
            IsbnLookup.Source(
                source.get("id").asString,
                source.get("site_name").asString,
                source.optionalString("author"),
                source.get("kind").asString,
            )
        }
    require(sources.map { it.id }.distinct().size == sources.size)
    require(
        sources.all {
            it.kind in setOf("editorial_review", "reader_review", "publisher_description", "book_metadata")
        },
    )
    val sourceIds = sources.map { it.id }.toSet()

    fun JsonObject.statement(): IsbnLookup.Statement {
        val ids = getAsJsonArray("source_ids").map { it.asString }
        require(ids.isNotEmpty() && ids.all { it in sourceIds })
        return IsbnLookup.Statement(get("text").asString, get("basis").asString == "ai_inference", ids)
    }

    fun statements(key: String): List<IsbnLookup.Statement> =
        getAsJsonArray(key).map { it.asJsonObject.statement() }.also { require(it.size <= 3) }

    val reviews =
        getAsJsonArray("reviews").map {
            val review = it.asJsonObject
            val sourceId = review.get("source_id").asString
            val contentType = review.get("content_type").asString
            require(contentType in setOf("verbatim", "abridged", "translated", "translated_abridged"))
            require(sources.any { it.id == sourceId && it.kind in setOf("editorial_review", "reader_review") })
            IsbnLookup.Review(review.get("text").asString, contentType, sourceId)
        }
    require(reviews.size <= 4)
    val book =
        get("book").takeUnless { it.isJsonNull }?.asJsonObject?.let {
            IsbnLookup.Book(
                it.get("title").asString,
                it.getAsJsonArray("authors").map { author -> author.asString },
                it.optionalString("publisher"),
                it.get("publication_year").takeUnless { year -> year.isJsonNull }?.asInt,
                it.optionalString("edition"),
            )
        }
    require((status == "found") == (book != null))
    if (book != null) {
        val ids = getAsJsonObject("book").getAsJsonArray("source_ids").map { it.asString }
        require(ids.isNotEmpty() && ids.all { it in sourceIds })
    }
    return IsbnLookup(
        get("input_isbn").asString,
        book,
        get("introduction").takeUnless { it.isJsonNull }?.asJsonObject?.statement(),
        reviews,
        statements("praise"),
        statements("criticism"),
        statements("edition_notes"),
        getAsJsonArray("limitations").map { it.asString },
        sources,
    )
}

private fun JsonObject.optionalString(key: String): String? = get(key)?.takeUnless { it.isJsonNull }?.asString
