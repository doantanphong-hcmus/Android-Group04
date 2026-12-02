package com.tangkinhcac.app.community

import android.Manifest
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.navigation.findNavController
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.tangkinhcac.app.BuildConfig
import com.tangkinhcac.app.MainActivity
import com.tangkinhcac.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Run with -PTANG_KINH_CAC_API_BASE_URL=http://localhost:18080/api/v1/ on an isolated emulator. */
class CommunityFlowTest {
    @Test fun loginFeedNestedReplyReactionAndDraftUseTheApi() {
        assumeTrue(BuildConfig.API_BASE_URL == "http://localhost:18080/api/v1/")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        if (Build.VERSION.SDK_INT >= 37) {
            instrumentation.uiAutomation.grantRuntimePermission(
                instrumentation.targetContext.packageName,
                Manifest.permission.ACCESS_LOCAL_NETWORK,
            )
        }
        CommunityFixture().use { fixture ->
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                onView(withId(R.id.email_edit_text)).perform(replaceText("reader@example.test"))
                onView(withId(R.id.password_edit_text)).perform(replaceText("password123"), closeSoftKeyboard())
                onView(withId(R.id.login_button)).perform(click())
                waitUntil {
                    scenario.onActivity {
                        assertEquals(R.id.homeFragment, it.findNavController(R.id.main_nav_host).currentDestination?.id)
                    }
                }
                onView(withId(R.id.navigation_community)).perform(click())
                waitUntil { onView(withText("Server post")).check(matches(isDisplayed())) }
                screenshot("community-feed.png")
                onView(withText("Server post")).perform(click())
                waitUntil { onView(withText("Parent comment")).check(matches(isDisplayed())) }
                onView(withText("Nested reply")).check(matches(isDisplayed()))
                scenario.onActivity { activity ->
                    val parent = findText(activity.window.decorView, "Parent comment")?.parent as ViewGroup
                    checkNotNull(findText(parent, activity.getString(R.string.social_reply))).performClick()
                }
                onView(
                    withId(R.id.community_comment_input),
                ).perform(replaceText("Reply through API"), closeSoftKeyboard())
                onView(withText(R.string.social_send)).perform(click())
                waitUntil { onView(withText("Reply through API")).check(matches(isDisplayed())) }
                assertEquals(80L, fixture.lastParent)
                assertEquals(3, fixture.commentCount.get())
                onView(withId(R.id.community_post_like_count)).perform(click())
                waitUntil { onView(withId(R.id.community_post_like_count)).check(matches(withText("77"))) }
                screenshot("community-thread.png")
                onView(withId(R.id.community_screen_back)).perform(click())
                waitUntil { onView(withText("Server post")).check(matches(isDisplayed())) }
                scenario.onActivity { activity ->
                    checkNotNull(
                        findText(
                            activity.window.decorView,
                            activity.getString(R.string.community_create_title),
                        ) {
                            it is Button
                        },
                    ).performClick()
                }
                waitUntil { onView(withId(R.id.community_editor_input)).check(matches(isDisplayed())) }
                onView(
                    withId(R.id.community_editor_input),
                ).perform(replaceText("Saved draft through API"))
                onView(withText(R.string.community_create_save_draft)).perform(click())
                waitUntil {
                    scenario.onActivity {
                        assertEquals(R.id.homeFragment, it.findNavController(R.id.main_nav_host).currentDestination?.id)
                    }
                }
                assertEquals("draft", fixture.savedPost?.get("status")?.asString)
                assertEquals("Saved draft through API", fixture.savedPost?.get("body")?.asString)
                assertTrue(fixture.authenticatedCommunityRequests.get() > 0)
            }
        }
    }

    private fun waitUntil(assertion: () -> Unit) {
        val deadline = System.currentTimeMillis() + 10_000
        var last: Throwable? = null
        while (System.currentTimeMillis() < deadline) {
            try {
                assertion()
                return
            } catch (
                error: AssertionError,
            ) {
                last = error
            } catch (error: Exception) {
                last = error
            }
            Thread.sleep(100)
        }
        throw AssertionError("Timed out waiting for community UI", last)
    }

    private fun findText(
        root: View,
        text: String,
        accept: (View) -> Boolean = { true },
    ): TextView? {
        if (root is TextView && root.text.toString() == text && accept(root)) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findText(root.getChildAt(index), text, accept)?.let { return it }
            }
        }
        return null
    }

    private fun screenshot(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        android.os.ParcelFileDescriptor
            .AutoCloseInputStream(
                instrumentation.uiAutomation.executeShellCommand("screencap -p /data/local/tmp/$name"),
            ).use { it.readBytes() }
    }
}

private class CommunityFixture : AutoCloseable {
    private val socket = ServerSocket(18080)
    private val author = """{"id":7,"username":"reader","full_name":"Test Reader","avatar_url":null}"""
    private val user = """{"id":7,"username":"reader","full_name":"Test Reader","birth_date":"1990-01-01",
        "phone_number":"0900000000","email":"reader@example.test","role":"reader","membership":"standard"}"""
    val commentCount = AtomicInteger(2)
    val authenticatedCommunityRequests = AtomicInteger()

    @Volatile var lastParent: Long? = null

    @Volatile var savedPost: JsonObject? = null
    private var liked = false
    private var extraComment: JsonObject? = null
    private val worker =
        thread(name = "Community fixture", isDaemon = true) {
            while (!socket.isClosed) {
                try {
                    socket.accept().use { connection ->
                        connection.soTimeout = 5000
                        val reader = connection.getInputStream().bufferedReader()
                        val request = reader.readLine().split(' ')
                        val method = request[0]
                        val path = request[1].substringBefore('?')
                        val headers = mutableMapOf<String, String>()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            headers[line.substringBefore(':').lowercase()] = line.substringAfter(':').trim()
                        }
                        val body = CharArray(headers["content-length"]?.toIntOrNull() ?: 0)
                        var offset = 0
                        while (offset < body.size) {
                            val count = reader.read(body, offset, body.size - offset)
                            if (count < 0) break
                            offset += count
                        }
                        if (path.contains("/community/") &&
                            headers["authorization"] == "Bearer fixture-token"
                        ) {
                            authenticatedCommunityRequests.incrementAndGet()
                        }
                        val response = respond(method, path, String(body)).toByteArray(Charsets.UTF_8)
                        connection.getOutputStream().apply {
                            write(
                                "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${response.size}\r\nConnection: close\r\n\r\n"
                                    .toByteArray(),
                            )
                            write(response)
                            flush()
                        }
                    }
                } catch (_: SocketException) {
                    if (!socket.isClosed) throw IllegalStateException("Fixture connection failed")
                }
            }
        }

    private fun comment(
        id: Long,
        parent: Long?,
        body: String,
        replies: JsonArray = JsonArray(),
    ): JsonObject =
        JsonParser
            .parseString(
                """{"id":$id,"post_id":42,"parent_id":$parent,"author":$author,"body":"$body",
            "reply_to_author":null,"is_deleted":false,"like_count":0,"reply_count":${replies.size()},
            "is_liked":false,"replies":$replies,"created_at":"2026-11-30T08:00:00Z"}""",
            ).asJsonObject

    private fun post(): JsonObject =
        JsonParser
            .parseString(
                """{"id":42,"author":$author,"status":"published","visibility":"public",
        "body":"Server post","book":null,"topics":[],"images":[],"like_count":${if (liked) 77 else 0},
        "comment_count":${commentCount.get()},"repost_count":0,"is_liked":$liked,"is_saved":false,
        "is_reposted":false,"created_at":"2026-11-30T08:00:00Z"}""",
            ).asJsonObject

    private fun respond(
        method: String,
        path: String,
        body: String,
    ): String {
        if (path.endsWith(
                "/auth/login",
            )
        ) {
            return """{"data":{"token":"fixture-token","token_type":"Bearer","user":$user}}"""
        }
        if (path.endsWith("/auth/me")) return """{"data":$user}"""
        if (path.endsWith("/posts/42/like")) {
            liked = method == "PUT"
            return """{"data":${post()}}"""
        }
        if (path.endsWith("/posts/42/comments")) {
            if (method == "POST") {
                val input = JsonParser.parseString(body).asJsonObject
                lastParent = input.get("parent_id")?.asLong
                extraComment = comment(82, lastParent, input["body"].asString)
                commentCount.incrementAndGet()
                return """{"data":$extraComment}"""
            }
            val replies =
                JsonArray().apply {
                    add(comment(81, 80, "Nested reply"))
                    extraComment?.let(::add)
                }
            return page(JsonArray().apply { add(comment(80, null, "Parent comment", replies)) })
        }
        if (path.endsWith("/posts/42")) return """{"data":${post()}}"""
        if (path.endsWith("/community/posts")) {
            if (method ==
                "POST"
            ) {
                savedPost = JsonParser.parseString(body).asJsonObject
                return """{"data":${post()}}"""
            }
            return page(JsonArray().apply { add(post()) })
        }
        if (path.endsWith("/topics")) return """{"data":[{"slug":"poetry","name":"Poetry"}]}"""
        return page(JsonArray())
    }

    private fun page(items: JsonArray) = """{"data":$items,"meta":{"current_page":1,"last_page":1}}"""

    override fun close() {
        socket.close()
        worker.join(1000)
    }
}
