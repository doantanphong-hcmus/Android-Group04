package com.tangkinhcac.app.data.remote.article

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.sun.net.httpserver.HttpServer
import com.tangkinhcac.app.data.local.auth.AuthTokenStore
import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.model.ArticleComment
import com.tangkinhcac.app.data.model.ArticleInput
import com.tangkinhcac.app.data.model.CommentReportReason
import com.tangkinhcac.app.data.repository.ArticleSource
import com.tangkinhcac.app.data.repository.CommunityError
import com.tangkinhcac.app.data.repository.CommunityResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

class RetrofitArticleGatewayTest {
    private lateinit var server: HttpServer
    private lateinit var gateway: RetrofitArticleGateway
    private val tokenStore =
        object : AuthTokenStore {
            override var accountId: Long? = 1
            override var token: String? = "test-token"

            override fun save(token: String) = true

            override fun clear() {
                token = null
            }
        }

    @Volatile private var status = 200

    @Volatile private var response = ""

    @Volatile private var request = ""

    @Volatile private var key: String? = null

    @Volatile private var sent = ""

    @Before fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            request = exchange.requestMethod + " " + exchange.requestURI.toString().removePrefix("/api/v1/")
            key = exchange.requestHeaders.getFirst("Idempotency-Key")
            sent = exchange.requestBody.bufferedReader().use { it.readText() }
            val bytes = response.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val retrofit =
            Retrofit
                .Builder()
                .baseUrl("http://127.0.0.1:${server.address.port}/api/v1/")
                .callbackExecutor { it.run() }
                .addConverterFactory(GsonConverterFactory.create())
                .build()
        gateway = RetrofitArticleGateway(retrofit, tokenStore, Gson())
    }

    @After fun stop() = server.stop(0)

    private fun <T> await(call: ((CommunityResult<T>) -> Unit) -> Unit): CommunityResult<T> =
        CompletableFuture<CommunityResult<T>>().also { call(it::complete) }.get(5, TimeUnit.SECONDS)

    private fun <T> value(call: ((CommunityResult<T>) -> Unit) -> Unit): T =
        (await(call) as CommunityResult.Success).value

    @Test fun `article detail maps every field the reader shows`() {
        response = """{"data":$ARTICLE}"""
        val article = value<Article> { gateway.article(3, it) }
        assertEquals("GET articles/3", request)
        assertEquals("Lâm Khê", article.author.name)
        assertEquals(mapOf("a.jpg" to "http://host/a?signature=x"), article.images)
        assertEquals("http://host/c?signature=y", article.coverUrl)
        assertEquals(listOf(6, 2, 40), listOf(article.minutes, article.comments, article.progress))
        assertEquals(1_784_455_200_000, article.publishedAt)
    }

    @Test fun `lists omit the text and keep paging`() {
        val item = JsonParser.parseString(ARTICLE).asJsonObject
        listOf("body", "images").forEach(item::remove)
        item.add("cover_image", null)
        response = """{"data":[$item],"meta":{"current_page":2,"last_page":5}}"""
        val page = value { done -> gateway.articles(ArticleSource.SEARCH, "tây du", 2, done) }
        assertEquals("GET articles/search?q=t%C3%A2y%20du&page=2", request)
        assertEquals(listOf(2, 5), listOf(page.page, page.lastPage))
        assertEquals("", page.items.single().body)
        assertNull(page.items.single().coverUrl)
    }

    @Test fun `publishing sends the key and the server picture names`() {
        status = 201
        response = """{"data":$ARTICLE}"""
        value<Article> { gateway.publish(ArticleInput("T", "", "B", "c.jpg"), "key-1", it) }
        assertEquals("POST articles", request)
        assertEquals("key-1", key)
        assertEquals("c.jpg", JsonParser.parseString(sent).asJsonObject["cover_image"].asString)
    }

    @Test fun `visibility is sent only when publishing privately and has its own route afterwards`() {
        status = 201
        response = """{"data":$ARTICLE}"""
        value<Article> { gateway.publish(ArticleInput("T", "", "B", null), "key-1", it) }
        assertEquals("""{"title":"T","subtitle":"","body":"B"}""", sent)
        response = """{"data":${ARTICLE.replace("\"public\"", "\"private\"")}}"""
        assertTrue(
            value<Article> {
                gateway.publish(ArticleInput("T", "", "B", null, isPrivate = true), "key-2", it)
            }.isPrivate,
        )
        assertEquals("""{"title":"T","subtitle":"","body":"B","visibility":"private"}""", sent)
        status = 200
        assertTrue(value<Article> { gateway.setPrivate(3, true, it) }.isPrivate)
        assertEquals("PUT articles/3/visibility", request)
        assertEquals("""{"visibility":"private"}""", sent)
        response = """{"data":$ARTICLE}"""
        assertFalse(value<Article> { gateway.setPrivate(3, false, it) }.isPrivate)
        assertEquals("""{"visibility":"public"}""", sent)
    }

    @Test fun `editing sends the whole article and deleting expects no body`() {
        response = """{"data":$ARTICLE}"""
        value<Article> { gateway.update(3, ArticleInput("T", "", "B", "c.jpg"), it) }
        assertEquals("PATCH articles/3", request)
        assertEquals("""{"title":"T","subtitle":"","body":"B","cover_image":"c.jpg"}""", sent)
        value<Article> { gateway.update(3, ArticleInput("T", "", "B", null), it) }
        assertEquals("""{"title":"T","subtitle":"","body":"B"}""", sent)
        status = 204
        response = ""
        value<Unit> { gateway.delete(3, it) }
        assertEquals("DELETE articles/3", request)
    }

    @Test fun `pictures are uploaded as a file part`() {
        status = 201
        response = """{"data":{"name":"s.png","url":"http://host/s"}}"""
        val file = File.createTempFile("article", ".png").apply { writeText("pixels") }
        try {
            assertEquals("s.png", value<String> { gateway.uploadImage(file, it) })
        } finally {
            file.delete()
        }
        assertEquals("POST article-images", request)
        assertTrue(sent.contains("name=\"image\"") && sent.contains("image/png") && sent.contains("pixels"))
    }

    @Test fun `votes, reports and progress use their own routes`() {
        response =
            """{"data":{"id":9,"author":null,"body":"B","like_count":1,"dislike_count":0,"my_vote":1,
            "is_mine":false,"created_at":"2026-07-19T10:00:00Z"}}"""
        assertNull(value<ArticleComment> { gateway.vote(9, 1, it) }.author)
        assertEquals("PUT article-comments/9/vote", request)
        assertEquals("""{"value":1}""", sent)
        value<ArticleComment> { gateway.vote(9, 0, it) }
        assertEquals("DELETE article-comments/9/vote", request)
        status = 204
        response = ""
        value<Unit> { gateway.report(9, CommentReportReason.SPAM, "", it) }
        assertEquals("POST article-comments/9/reports", request)
        assertEquals("""{"reason":"spam"}""", sent)
        value<Unit> { gateway.saveProgress(3, 55, it) }
        assertEquals("PUT me/article-progress/3", request)
        assertEquals("""{"percent":55}""", sent)
    }

    @Test fun `a missing article differs from a broken answer`() {
        response = """{"data":{"id":3}}"""
        assertEquals(
            CommunityError.SERVER,
            (await<Article> { gateway.article(3, it) } as CommunityResult.Failure).reason,
        )
        status = 404
        response = """{"error":{"code":"RESOURCE_NOT_FOUND"}}"""
        assertEquals(
            CommunityError.NOT_FOUND,
            (await<Article> { gateway.article(3, it) } as CommunityResult.Failure).reason,
        )
    }

    private companion object {
        const val ARTICLE =
            """{"id":3,"title":"T","subtitle":"","excerpt":"E","reading_minutes":6,"body":"B",
            "cover_image":{"name":"c.jpg","url":"http://host/c?signature=y"},
            "images":[{"name":"a.jpg","url":"http://host/a?signature=x"}],
            "author":{"id":7,"full_name":"Lâm Khê","article_count":2,"is_following":true},
            "visibility":"public","is_mine":false,"comment_count":2,"progress_percent":40,"published_at":"2026-07-19T10:00:00Z"}"""
    }
}
