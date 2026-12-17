package com.tangkinhcac.app.data.remote.isbn

import com.google.gson.JsonParser
import com.sun.net.httpserver.HttpServer
import com.tangkinhcac.app.data.local.auth.AuthTokenStore
import com.tangkinhcac.app.data.remote.auth.AuthRequestInterceptor
import com.tangkinhcac.app.data.repository.IsbnLookupRepository.Outcome
import com.tangkinhcac.app.data.repository.IsbnLookupRepository.Reason
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.net.InetSocketAddress

class RetrofitIsbnLookupGatewayTest {
    @Test fun `found response maps book and review and rejects missing source references`() {
        val response =
            JsonParser
                .parseString(
                    """
                    {"status":"found","input_isbn":"9780306406157","language":"vi",
                    "book":{"title":"A book","authors":["An author"],"publisher":null,"publication_year":2026,
                    "edition":"Second edition","source_ids":["source"]},"introduction":null,
                    "reviews":[{"text":"A review","content_type":"translated","source_id":"source"}],
                    "praise":[],"criticism":[],"edition_notes":[],"limitations":[],
                    "sources":[{"id":"source","site_name":"A review site","author":null,"kind":"reader_review"}]}
                    """.trimIndent(),
                ).asJsonObject
        val result = response.toLookup()
        assertEquals("A book", result.book?.title)
        assertEquals(2026, result.book?.publicationYear)
        assertEquals("Second edition", result.book?.edition)
        assertEquals("translated", result.reviews.single().contentType)
        response.getAsJsonArray("reviews")[0].asJsonObject.addProperty("source_id", "unknown")
        assertThrows(IllegalArgumentException::class.java) { response.toLookup() }
    }

    @Test fun `authenticated lookup uses actual input and preserves not found as success`() =
        runBlocking {
            val body =
                """
                {"data":{"status":"not_found","input_isbn":"9780306406157","language":"vi","book":null,
                "introduction":null,"reviews":[],"praise":[],"criticism":[],"edition_notes":[],
                "limitations":["No public record"],"sources":[]}}
                """.trimIndent()
            withGateway(200, body) { gateway, request ->
                val result = gateway.lookup("9780306406157") as Outcome.Success
                assertNull(result.result.book)
                assertEquals(listOf("No public record"), result.result.limitations)
                assertEquals("POST /api/v1/books/isbn-lookup", request[0])
                assertEquals("Bearer test-token", request[1])
                assertEquals("{\"isbn\":\"9780306406157\"}", request[2])
            }
        }

    @Test fun `service errors are distinct from not found and never retried`() =
        runBlocking {
            val failures =
                mapOf(
                    401 to Reason.UNAUTHENTICATED,
                    422 to Reason.INVALID_ISBN,
                    429 to Reason.RATE_LIMITED,
                    500 to Reason.SERVER_ERROR,
                    502 to Reason.INVALID_RESPONSE,
                    503 to Reason.UNAVAILABLE,
                    504 to Reason.TIMEOUT,
                    404 to Reason.UNEXPECTED_RESPONSE,
                    403 to Reason.UNEXPECTED_RESPONSE,
                )
            failures.forEach { (status, reason) ->
                withGateway(status, "{}") { gateway, request ->
                    val result = gateway.lookup("9780306406157") as Outcome.Failure
                    assertEquals(reason, result.reason)
                    if (status == 429) assertEquals(17, result.retryAfterSeconds)
                    assertEquals("1", request[3])
                }
            }
            withGateway(200, "{\"data\":{}}") { gateway, _ ->
                assertEquals(Reason.INVALID_RESPONSE, (gateway.lookup("9780306406157") as Outcome.Failure).reason)
            }
        }

    @Test fun `internal errors retain a support identifier without exposing provider messages`() =
        runBlocking {
            withGateway(
                500,
                """{"error":{"code":"INTERNAL_SERVER_ERROR","message":"Private provider details","request_id":"body-id"}}""",
            ) { gateway, request ->
                val result = gateway.lookup("9780306406157") as Outcome.Failure
                assertEquals(Reason.SERVER_ERROR, result.reason)
                assertEquals("body-id", result.requestId)
                assertEquals(0, result.retryAfterSeconds)
                assertEquals("1", request[3])
            }
        }

    @Test fun `HTML proxy errors preserve HTTP classification and prefer the request header`() =
        runBlocking {
            withGateway(
                500,
                "<html>Proxy failed</html>",
                headers = mapOf("X-Request-ID" to "proxy-id"),
            ) { gateway, _ ->
                val result = gateway.lookup("9780306406157") as Outcome.Failure
                assertEquals(Reason.SERVER_ERROR, result.reason)
                assertEquals("proxy-id", result.requestId)
            }
            withGateway(
                503,
                """{"error":{"code":"ISBN_LOOKUP_UNAVAILABLE","request_id":"body-id"}}""",
                headers = mapOf("X-Request-ID" to "header-id"),
            ) { gateway, _ ->
                val result = gateway.lookup("9780306406157") as Outcome.Failure
                assertEquals(Reason.UNAVAILABLE, result.reason)
                assertEquals("header-id", result.requestId)
            }
        }

    @Test fun `unknown errors and malformed request identifiers do not become busy messages`() =
        runBlocking {
            listOf("<html>Not found</html>", """{"error":{"request_id":"<private payload>"}}""").forEach { body ->
                withGateway(404, body, headers = mapOf("X-Request-ID" to "x".repeat(129))) { gateway, _ ->
                    val result = gateway.lookup("9780306406157") as Outcome.Failure
                    assertEquals(Reason.UNEXPECTED_RESPONSE, result.reason)
                    assertNull(result.requestId)
                }
            }
        }

    @Test fun `machine error codes are localized and rate limits retain a finite wait`() =
        runBlocking {
            withGateway(
                400,
                """{"error":{"code":"TOO_MANY_REQUESTS","request_id":"rate-id"}}""",
            ) { gateway, _ ->
                val result = gateway.lookup("9780306406157") as Outcome.Failure
                assertEquals(Reason.RATE_LIMITED, result.reason)
                assertEquals(60, result.retryAfterSeconds)
                assertEquals("rate-id", result.requestId)
            }
            withGateway(429, "{}", headers = mapOf("Retry-After" to "invalid")) { gateway, _ ->
                assertEquals(60, (gateway.lookup("9780306406157") as Outcome.Failure).retryAfterSeconds)
            }
        }

    private suspend fun withGateway(
        status: Int,
        body: String,
        headers: Map<String, String> = emptyMap(),
        check: suspend (RetrofitIsbnLookupGateway, List<String>) -> Unit,
    ) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val request = MutableList(4) { "" }
        var calls = 0
        server.createContext("/") { exchange ->
            request[0] = "${exchange.requestMethod} ${exchange.requestURI}"
            request[1] = exchange.requestHeaders.getFirst("Authorization")
            request[2] = exchange.requestBody.bufferedReader().use { it.readText() }
            request[3] = (++calls).toString()
            exchange.responseHeaders.add("Content-Type", "application/json")
            if (status == 429) exchange.responseHeaders.set("Retry-After", "17")
            headers.forEach { (name, value) -> exchange.responseHeaders.set(name, value) }
            val bytes = body.toByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val tokens =
            object : AuthTokenStore {
                override var accountId: Long? = null
                override var token: String? = "test-token"

                override fun save(token: String): Boolean = true.also { this.token = token }

                override fun clear() {
                    token = null
                }
            }
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor(AuthRequestInterceptor(tokens))
                .retryOnConnectionFailure(false)
                .build()
        try {
            val retrofit =
                Retrofit
                    .Builder()
                    .baseUrl("http://127.0.0.1:${server.address.port}/api/v1/")
                    .client(client)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build()
            check(RetrofitIsbnLookupGateway(retrofit, tokens), request)
            if (status == 401) assertNull(tokens.token)
        } finally {
            server.stop(0)
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdownNow()
        }
    }
}
