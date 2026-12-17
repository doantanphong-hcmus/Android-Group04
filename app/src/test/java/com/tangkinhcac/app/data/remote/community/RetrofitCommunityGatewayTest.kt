package com.tangkinhcac.app.data.remote.community

import com.google.gson.Gson
import com.sun.net.httpserver.HttpServer
import com.tangkinhcac.app.data.local.auth.AuthTokenStore
import com.tangkinhcac.app.data.model.CommunityPost
import com.tangkinhcac.app.data.model.CommunityPostInput
import com.tangkinhcac.app.data.remote.auth.AuthRequestInterceptor
import com.tangkinhcac.app.data.repository.CommunityError
import com.tangkinhcac.app.data.repository.CommunityFeed
import com.tangkinhcac.app.data.repository.CommunityResult
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class RetrofitCommunityGatewayTest {
    private lateinit var server: HttpServer
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var gateway: RetrofitCommunityGateway
    private lateinit var client: OkHttpClient
    private val tokenStore =
        object : AuthTokenStore {
            override var accountId: Long? = null
            override var token: String? = "test-token"

            override fun save(token: String): Boolean {
                this.token = token
                return true
            }

            override fun clear() {
                token = null
            }
        }
    private var status = 200
    private var responseBody = ""
    private var path = ""
    private var authorization: String? = null
    private var requestBody = ""

    @Before fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = executor
        server.createContext("/") { exchange ->
            path = exchange.requestURI.toString()
            authorization = exchange.requestHeaders.getFirst("Authorization")
            requestBody = exchange.requestBody.bufferedReader().use { it.readText() }
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.responseHeaders.add("Retry-After", "17")
            val bytes = responseBody.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        client = OkHttpClient.Builder().addInterceptor(AuthRequestInterceptor(tokenStore)).build()
        val retrofit =
            Retrofit
                .Builder()
                .baseUrl("http://127.0.0.1:${server.address.port}/api/v1/")
                .client(client)
                .callbackExecutor { it.run() }
                .addConverterFactory(GsonConverterFactory.create())
                .build()
        gateway = RetrofitCommunityGateway(retrofit, client, tokenStore, Gson())
    }

    @After fun stop() {
        server.stop(0)
        executor.shutdownNow()
        client.dispatcher.executorService.shutdownNow()
        client.connectionPool.evictAll()
    }

    @Test fun `requests authenticate and preserve pagination in following feed`() {
        responseBody = """{"data":[],"meta":{"current_page":2,"last_page":3}}"""
        val result = await { done -> gateway.posts(CommunityFeed.FOLLOWING, "", 2, done) }
        assertTrue(result is CommunityResult.Success)
        assertEquals("/api/v1/community/following-feed?page=2&per_page=20", path)
        assertEquals("Bearer test-token", authorization)
    }

    @Test fun `revoked token is cleared on unauthorized response`() {
        status = 401
        responseBody = """{"error":{"code":"UNAUTHENTICATED"}}"""
        val result = await<CommunityPost> { gateway.post(42, it) }
        assertEquals(CommunityError.SIGN_IN, (result as CommunityResult.Failure).reason)
        assertEquals(null, tokenStore.token)
    }

    @Test fun `validation maps field errors without exposing server messages`() {
        status = 422
        responseBody = """{"error":{"code":"VALIDATION_ERROR","fields":{"body":["Invalid"]}}}"""
        val result = await<CommunityPost> { gateway.post(42, it) } as CommunityResult.Failure
        assertEquals(CommunityError.VALIDATION, result.reason)
        assertEquals(setOf("body"), result.fields)
    }

    @Test fun `rate limiting preserves retry after instead of automatically retrying`() {
        status = 429
        responseBody = """{"error":{"code":"TOO_MANY_REQUESTS"}}"""
        val result = await<CommunityPost> { gateway.post(42, it) } as CommunityResult.Failure
        assertEquals(CommunityError.RATE_LIMIT, result.reason)
        assertEquals(17L, result.retryAfterSeconds)
    }

    @Test fun `malformed successful response becomes a recoverable server error`() {
        responseBody = """{"data":{"id":42}}"""
        val result = await<CommunityPost> { gateway.post(42, it) }
        assertEquals(CommunityError.SERVER, (result as CommunityResult.Failure).reason)
    }

    @Test fun `editing can explicitly detach a book and all images and topics`() {
        val body =
            RetrofitCommunityGateway.postBody(
                CommunityPostInput("draft", "private", "Draft", null, emptyList(), emptyList()),
                Gson(),
            )
        assertTrue(body.has("book_id") && body["book_id"].isJsonNull)
        assertEquals(0, body.getAsJsonArray("image_ids").size())
        assertEquals(0, body.getAsJsonArray("topic_slugs").size())
        status = 422
        responseBody = """{"error":{"code":"VALIDATION_ERROR"}}"""
        await<CommunityPost> {
            gateway.savePost(42, CommunityPostInput("draft", "private", "Draft", null, emptyList(), emptyList()), it)
        }
        val sent =
            com.google.gson.JsonParser
                .parseString(requestBody)
                .asJsonObject
        assertTrue(
            "PATCH must include an explicit null to detach a book",
            sent.has("book_id") && sent["book_id"].isJsonNull,
        )
    }

    @Test fun `protected images cannot send bearer credentials to another origin`() {
        assertTrue(
            RetrofitCommunityGateway.isSameOrigin("https://api.example.test/api/v1/", "https://api.example.test/image"),
        )
        assertFalse(
            RetrofitCommunityGateway.isSameOrigin("https://api.example.test/", "https://other.example.test/image"),
        )
        assertFalse(RetrofitCommunityGateway.isSameOrigin("https://api.example.test/", "http://api.example.test/image"))
    }

    @Test fun `deleted comments with nullable identity retain nested reply information`() {
        val json = """{"id":80,"post_id":42,"is_deleted":true,"author":null,"body":null,"reply_count":1,
            "created_at":"2026-11-30T08:00:00Z",
            "replies":[{"id":81,"post_id":42,"parent_id":80,"is_deleted":false,"body":"Reply",
            "created_at":"2026-11-30T08:05:00Z","replies":[]}]}"""
        val comment = Gson().fromJson(json, CommentApiModel::class.java).domain()
        assertTrue(comment.isDeleted)
        assertEquals(null, comment.author)
        assertEquals(81L, comment.replies.single().id)
    }

    private fun <T> await(request: ((CommunityResult<T>) -> Unit) -> Unit): CommunityResult<T> {
        val latch = CountDownLatch(1)
        val result = AtomicReference<CommunityResult<T>>()
        request {
            result.set(it)
            latch.countDown()
        }
        assertTrue("API callback timed out", latch.await(5, TimeUnit.SECONDS))
        return checkNotNull(result.get())
    }
}
