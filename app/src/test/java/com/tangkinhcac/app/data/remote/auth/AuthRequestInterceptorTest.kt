package com.tangkinhcac.app.data.remote.auth

import com.sun.net.httpserver.HttpServer
import com.tangkinhcac.app.data.local.auth.AuthTokenStore
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.InetSocketAddress

class AuthRequestInterceptorTest {
    private val tokens =
        object : AuthTokenStore {
            override val token: String? = null
            override var accountId: Long? = null

            override fun save(token: String) = true

            override fun clear() = Unit
        }

    @Test fun sendsAppLanguage() {
        assertEquals("zh", sentLanguage { "zh" })
    }

    @Test fun omitsLanguageWhenUnknown() {
        assertNull(sentLanguage { null })
    }

    private fun sentLanguage(language: () -> String?): String? {
        var received: String? = null
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            received = exchange.requestHeaders.getFirst("Accept-Language")
            exchange.sendResponseHeaders(204, -1)
            exchange.close()
        }
        server.start()
        try {
            val client = OkHttpClient.Builder().addInterceptor(AuthRequestInterceptor(tokens, language)).build()
            val request = Request.Builder().url("http://127.0.0.1:${server.address.port}/").build()
            client.newCall(request).execute().close()
        } finally {
            server.stop(0)
        }
        return received
    }
}
