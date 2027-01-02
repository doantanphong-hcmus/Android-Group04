package com.tangkinhcac.app.data.remote.payment

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.sun.net.httpserver.HttpServer
import com.tangkinhcac.app.data.local.auth.AuthTokenStore
import com.tangkinhcac.app.data.model.PaymentSelection
import com.tangkinhcac.app.data.remote.auth.AuthRequestInterceptor
import com.tangkinhcac.app.data.repository.PaymentResult
import com.tangkinhcac.app.feature.payment.PaymentFixtures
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

class RetrofitPaymentGatewayTest {
    private lateinit var server: HttpServer
    private lateinit var client: OkHttpClient
    private lateinit var gateway: RetrofitPaymentGateway
    private val executor = Executors.newSingleThreadExecutor()
    private var status = 200
    private var body = ""
    private var path = ""
    private var request = ""
    private var auth: String? = null
    private var calls = 0
    private var beforeResponse: (() -> Unit)? = null
    private val tokens =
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

    @Before fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = executor
        server.createContext("/") { exchange ->
            calls++
            path = exchange.requestURI.toString()
            request = exchange.requestBody.bufferedReader().use { it.readText() }
            auth = exchange.requestHeaders.getFirst("Authorization")
            beforeResponse?.invoke()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.responseHeaders.add("Retry-After", "17")
            val bytes = body.toByteArray(Charsets.UTF_8)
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
        gateway =
            RetrofitPaymentGateway(
                Retrofit
                    .Builder()
                    .baseUrl("http://127.0.0.1:${server.address.port}/api/v1/")
                    .client(client)
                    .callbackExecutor { it.run() }
                    .addConverterFactory(GsonConverterFactory.create())
                    .build(),
                tokens,
                Gson(),
            )
    }

    @After fun stop() {
        server.stop(0)
        executor.shutdownNow()
        client.dispatcher.executorService.shutdownNow()
        client.connectionPool.evictAll()
    }

    @Test fun `top up sends only an amount and preserves bank details and QR payload`() {
        body = """{"data":${PaymentFixtures.topUpJson()}}"""
        val result = await { done -> gateway.createTopUp(100000, done) }
        assertTrue(result is PaymentResult.Success)
        val order = (result as PaymentResult.Success).value
        assertEquals("/api/v1/payments/top-ups", path)
        assertEquals("Bearer test-token", auth)
        assertEquals(setOf("amount_vnd"), JsonParser.parseString(request).asJsonObject.keySet())
        assertEquals("EXACT SERVER QR PAYLOAD", order.instructions?.qrPayload)
        assertEquals("962470001", order.instructions?.accountNumber)
        assertEquals(100000L, order.amountVnd)
    }

    @Test fun `purchase sends a stable request id and never sends a client price`() {
        body = """{"data":${PaymentFixtures.paidOrderJson()}}"""
        val requestId = "898c54da-6f37-4a1c-b7cf-370ecf70d613"
        val result = await { done -> gateway.purchase(PaymentSelection(bookId = 12), null, requestId, done) }
        assertTrue(result is PaymentResult.Success)
        assertEquals("/api/v1/payments/purchases", path)
        val json = JsonParser.parseString(request).asJsonObject
        assertEquals(setOf("product_type", "book_id", "request_id"), json.keySet())
        assertEquals(requestId, json.get("request_id").asString)
        assertEquals(null, (result as PaymentResult.Success).value.expiresAt)
    }

    @Test fun `wallet keeps server denominations and a disabled top up flag`() {
        body = """{"data":{"balance_vnd":123000,"top_up_amounts_vnd":[50000,100000],"top_up_enabled":false}}"""
        val result = await { done -> gateway.wallet(done) } as PaymentResult.Success
        assertEquals("/api/v1/me/wallet", path)
        assertEquals(123000L, result.value.balanceVnd)
        assertEquals(listOf(50000L, 100000L), result.value.topUpAmountsVnd)
        assertFalse(result.value.topUpEnabled)
    }

    @Test fun `negative wallet balances and fractional amounts are rejected`() {
        for (balance in listOf("-1", "1.5")) {
            body = """{"data":{"balance_vnd":$balance,"top_up_amounts_vnd":[50000],"top_up_enabled":true}}"""
            assertEquals("SERVER", (await { done -> gateway.wallet(done) } as PaymentResult.Failure).code)
        }
    }

    @Test fun `late wallet responses cannot expose a previous accounts balance or clear new credentials`() {
        body = """{"data":{"balance_vnd":123000,"top_up_amounts_vnd":[50000],"top_up_enabled":true}}"""
        beforeResponse = { tokens.token = "new-account-token" }
        assertEquals("UNAUTHENTICATED", (await { done -> gateway.wallet(done) } as PaymentResult.Failure).code)
        tokens.token = "old-token"
        status = 401
        body = """{"error":{"code":"UNAUTHENTICATED"}}"""
        assertEquals("UNAUTHENTICATED", (await { done -> gateway.wallet(done) } as PaymentResult.Failure).code)
        assertEquals("new-account-token", tokens.token)
    }

    @Test fun `quote VIP package uses documented query parameters without client prices`() {
        body = """{"data":${PaymentFixtures.quoteJson}}"""
        await { done -> gateway.quote(PaymentSelection(packageCode = "vip_1m"), null, done) }
        assertEquals("/api/v1/payments/quote?product_type=vip_package&package_code=vip_1m", path)
        assertFalse(path.contains("amount"))
    }

    @Test fun `promo code is sent and a quote that ignores it is rejected`() {
        val selection = PaymentSelection(bookId = 12)
        body = """{"data":${PaymentFixtures.quoteJson}}"""
        assertTrue(await { done -> gateway.quote(selection, "DOCGIAMOI", done) } is PaymentResult.Failure)
        assertEquals("/api/v1/payments/quote?product_type=book&book_id=12&promo_code=DOCGIAMOI", path)
        val quote = JsonParser.parseString(PaymentFixtures.quoteJson).asJsonObject
        quote.addProperty("discount_vnd", 11515)
        quote.addProperty("amount_vnd", 37485)
        quote.getAsJsonArray("discounts").add(
            JsonParser.parseString("""{"type":"promo_code","code":"DOCGIAMOI","percent":15,"amount_vnd":6615}"""),
        )
        body = """{"data":$quote}"""
        val result = await { done -> gateway.quote(selection, "DOCGIAMOI", done) } as PaymentResult.Success
        assertEquals(listOf(4900L, 6615L), result.value.discounts.map { it.amountVnd })
        body = """{"data":${PaymentFixtures.paidOrderJson()}}"""
        await { done -> gateway.purchase(selection, "DOCGIAMOI", "898c54da-6f37-4a1c-b7cf-370ecf70d613", done) }
        assertEquals(
            "DOCGIAMOI",
            JsonParser
                .parseString(request)
                .asJsonObject
                .get("promo_code")
                .asString,
        )
    }

    @Test fun `checkout disabled and rate limits return recoverable errors without replaying writes`() {
        status = 503
        body = """{"error":{"code":"CHECKOUT_DISABLED","request_id":"support-id"}}"""
        val result = await { done -> gateway.createTopUp(100000, done) } as PaymentResult.Failure
        assertEquals("CHECKOUT_DISABLED", result.code)
        assertEquals("support-id", result.requestId)
        assertEquals(17L, result.retryAfterSeconds)
        assertEquals(1, calls)
    }

    @Test fun `unauthorized clears local credentials`() {
        status = 401
        body = """{"error":{"code":"UNAUTHENTICATED"}}"""
        val result = await { done -> gateway.order("TKC7H2K9QXM", done) } as PaymentResult.Failure
        assertEquals("UNAUTHENTICATED", result.code)
        assertEquals(null, tokens.token)
    }

    @Test fun `paid without fulfilment or inconsistent amounts is never accepted as success`() {
        body = """{"data":${PaymentFixtures.orderJson.replace("\"pending\"", "\"paid\"")}}"""
        assertEquals("SERVER", (await { done -> gateway.order("TKC7H2K9QXM", done) } as PaymentResult.Failure).code)
        body = """{"data":${PaymentFixtures.orderJson.replace("\"discount_vnd\":4900", "\"discount_vnd\":4901")}}"""
        assertEquals("SERVER", (await { done -> gateway.order("TKC7H2K9QXM", done) } as PaymentResult.Failure).code)
    }

    @Test fun `review and refund states remain independent and preserve revoked fulfilment`() {
        val json = JsonParser.parseString(PaymentFixtures.orderJson).asJsonObject
        json.addProperty("status", "under_review")
        json.addProperty("review_reason", "amount_mismatch")
        json.addProperty("refund_status", "pending")
        json.add("instructions", com.google.gson.JsonNull.INSTANCE)
        val order = json.order()
        assertEquals("under_review", order.status)
        assertEquals("pending", order.refundStatus)
        assertEquals("amount_mismatch", order.reviewReason)
        assertEquals(null, order.instructions)
    }

    private fun <T> await(request: ((PaymentResult<T>) -> Unit) -> Unit): PaymentResult<T> {
        val latch = CountDownLatch(1)
        val result = AtomicReference<PaymentResult<T>>()
        request {
            result.set(it)
            latch.countDown()
        }
        assertTrue("API callback timed out", latch.await(5, TimeUnit.SECONDS))
        return result.get()
    }
}
