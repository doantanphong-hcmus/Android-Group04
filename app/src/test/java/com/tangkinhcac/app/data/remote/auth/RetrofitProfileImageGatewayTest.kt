package com.tangkinhcac.app.data.remote.auth

import com.google.gson.Gson
import com.sun.net.httpserver.HttpServer
import com.tangkinhcac.app.data.local.auth.AuthTokenStore
import com.tangkinhcac.app.data.repository.ProfileImageKind
import com.tangkinhcac.app.data.repository.ProfileImageRepository
import com.tangkinhcac.app.data.repository.ProfileImageUpload
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class RetrofitProfileImageGatewayTest {
    private lateinit var server: HttpServer
    private lateinit var client: OkHttpClient
    private lateinit var publicClient: OkHttpClient
    private lateinit var gateway: RetrofitProfileImageGateway
    private var status = 200
    private var responseBody = ""
    private var path = ""
    private var authorization: String? = null
    private var contentType = ""
    private var body = ""
    private var requests = 0
    private val tokens =
        object : AuthTokenStore {
            override var accountId: Long? = null
            override var token: String? = "test-token"

            override fun save(token: String): Boolean = true.also { this.token = token }

            override fun clear() {
                token = null
            }
        }

    @Before fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            requests++
            path = "${exchange.requestMethod} ${exchange.requestURI}"
            authorization = exchange.requestHeaders.getFirst("Authorization")
            contentType = exchange.requestHeaders.getFirst("Content-Type").orEmpty()
            body = exchange.requestBody.bufferedReader().use { it.readText() }
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.responseHeaders.add("Retry-After", "17")
            val bytes = responseBody.toByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        client =
            OkHttpClient
                .Builder()
                .addInterceptor(
                    AuthRequestInterceptor(tokens),
                ).retryOnConnectionFailure(false)
                .build()
        publicClient = OkHttpClient.Builder().followRedirects(false).build()
        val retrofit =
            Retrofit
                .Builder()
                .baseUrl("http://127.0.0.1:${server.address.port}/api/v1/")
                .client(
                    client,
                ).callbackExecutor { it.run() }
                .addConverterFactory(GsonConverterFactory.create(Gson()))
                .build()
        gateway = RetrofitProfileImageGateway(retrofit, tokens, publicClient)
    }

    @After fun stop() {
        server.stop(0)
        listOf(client, publicClient).forEach {
            it.dispatcher.executorService.shutdownNow()
            it.connectionPool.evictAll()
        }
    }

    @Test fun `avatar and cover use authenticated POST multipart image and retain both server URLs`() {
        responseBody = userResponse()
        for (kind in ProfileImageKind.entries) {
            val result = upload(kind) as ProfileImageRepository.Result.Success
            assertEquals("POST /api/v1/me/${kind.name.lowercase(java.util.Locale.ROOT)}", path)
            assertEquals("Bearer test-token", authorization)
            assertTrue(contentType.startsWith("multipart/form-data; boundary="))
            assertTrue(body.contains("name=\"image\""))
            assertTrue(body.contains("Content-Type: image/png"))
            assertEquals("https://example.test/avatar?v=2&signature=signed", result.user.avatarUrl)
            assertEquals("https://example.test/cover?v=3&signature=signed", result.user.coverUrl)
        }
    }

    @Test fun `upload failures do not report success and preserve retry after without retrying`() {
        val errors =
            mapOf(
                401 to ProfileImageRepository.Error.UNAUTHENTICATED,
                422 to ProfileImageRepository.Error.INVALID_IMAGE,
                429 to ProfileImageRepository.Error.RATE_LIMITED,
                500 to ProfileImageRepository.Error.SERVER,
            )
        responseBody = "{}"
        errors.forEach { (code, reason) ->
            status = code
            val before = requests
            val result = upload(ProfileImageKind.AVATAR) as ProfileImageRepository.Result.Failure
            assertEquals(reason, result.reason)
            assertEquals(before + 1, requests)
            if (code == 429) assertEquals(17L, result.retryAfterSeconds)
        }
        assertNull(tokens.token)
        status = 200
        responseBody = userResponse().replace("https://example.test/avatar?v=2&signature=signed", "")
        val missingImage = upload(ProfileImageKind.AVATAR) as ProfileImageRepository.Result.Failure
        assertEquals(ProfileImageRepository.Error.SERVER, missingImage.reason)
    }

    @Test fun `unsupported empty and oversized uploads are rejected before HTTP`() {
        listOf(
            ProfileImageUpload(byteArrayOf(1), "image/gif"),
            ProfileImageUpload(byteArrayOf(), "image/png"),
            ProfileImageUpload(ByteArray(5 * 1024 * 1024 + 1), "image/jpeg"),
        ).forEach { image ->
            var result: ProfileImageRepository.Result? = null
            gateway.upload(ProfileImageKind.AVATAR, image) { result = it }
            assertEquals(
                ProfileImageRepository.Error.INVALID_IMAGE,
                (result as ProfileImageRepository.Result.Failure).reason,
            )
        }
        assertEquals(0, requests)
    }

    @Test fun `public signed image loads keep query parameters and never send bearer credentials`() =
        runBlocking {
            responseBody = "image bytes"
            val bytes =
                gateway.image(
                    "http://127.0.0.1:${server.address.port}/api/v1/users/7/avatar?v=2&signature=a%2Bb",
                )
            assertEquals("image bytes", bytes.toString(Charsets.UTF_8))
            assertEquals("GET /api/v1/users/7/avatar?v=2&signature=a%2Bb", path)
            assertNull(authorization)
        }

    @Test fun `removed and invalid signed images request one refresh rather than retrying the URL`() =
        runBlocking {
            responseBody = "{}"
            for (code in listOf(403, 404, 500)) {
                status = code
                val before = requests
                val failure =
                    runCatching {
                        gateway.image("http://127.0.0.1:${server.address.port}/api/v1/users/7/avatar?signature=signed")
                    }.exceptionOrNull() as com.tangkinhcac.app.data.repository.ProfileImageUnavailable
                assertEquals(code != 500, failure.shouldRefresh)
                assertEquals(before + 1, requests)
            }
        }

    @Test fun `auth user models preserve optional avatar and cover URLs`() {
        val user = Gson().fromJson(userResponse(), CurrentUserApiResponse::class.java).data.toUserAccount()
        assertEquals("https://example.test/avatar?v=2&signature=signed", user.avatarUrl)
        assertEquals("https://example.test/cover?v=3&signature=signed", user.coverUrl)
    }

    private fun upload(kind: ProfileImageKind): ProfileImageRepository.Result {
        val latch = CountDownLatch(1)
        val result = AtomicReference<ProfileImageRepository.Result>()
        gateway.upload(kind, ProfileImageUpload(byteArrayOf(1, 2, 3), "image/png")) {
            result.set(it)
            latch.countDown()
        }
        check(latch.await(5, TimeUnit.SECONDS))
        return result.get()
    }

    private fun userResponse() =
        """
        {"data":{"id":7,"full_name":"Reader","username":"reader","birth_date":"1990-01-01",
        "phone_number":"0900000000","email":"reader@example.test","role":"reader","membership":"standard",
        "avatar_url":"https://example.test/avatar?v=2&signature=signed",
        "cover_url":"https://example.test/cover?v=3&signature=signed"}}
        """.trimIndent()
}
