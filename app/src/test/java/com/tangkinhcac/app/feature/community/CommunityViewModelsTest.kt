package com.tangkinhcac.app.feature.community

import com.tangkinhcac.app.data.model.CommunityComment
import com.tangkinhcac.app.data.model.CommunityPage
import com.tangkinhcac.app.data.model.CommunityPostInput
import com.tangkinhcac.app.data.model.CommunityUpload
import com.tangkinhcac.app.data.repository.BackendCommunityRepository
import com.tangkinhcac.app.data.repository.CommunityError
import com.tangkinhcac.app.data.repository.CommunityFeed
import com.tangkinhcac.app.data.repository.CommunityReaction
import com.tangkinhcac.app.data.repository.CommunityResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityViewModelsTest {
    private val gateway = FakeCommunityGateway()
    private val repository = BackendCommunityRepository(gateway)

    @Test fun `composer displays the authenticated author`() {
        val model = CommunityComposerViewModel(repository, null, CommunityTestAuth())
        assertEquals("Reader", model.state.value.authorName)
    }

    @Test fun `switching feeds ignores late responses from the previous feed`() {
        val model = CommunityFeedViewModel(repository, CommunityTestAuth())
        model.select(CommunityFeed.PUBLIC)
        model.select(CommunityFeed.FOLLOWING)
        gateway.postRequests[1].done(CommunityResult.Success(CommunityPage(emptyList(), 1, 1)))
        gateway.postRequests[0].done(CommunityResult.Success(CommunityPage(listOf(gateway.currentPost), 1, 1)))
        assertEquals(CommunityFeed.FOLLOWING, model.state.value.feed)
        assertTrue(
            model.state.value.posts
                .isEmpty(),
        )
        assertFalse(model.state.value.isLoading)
    }

    @Test fun `repeated taps send one reaction and replace counts with server values`() {
        val model = CommunityFeedViewModel(repository, CommunityTestAuth())
        model.refresh()
        gateway.postRequests.last().done(CommunityResult.Success(CommunityPage(listOf(gateway.currentPost), 1, 1)))
        model.react(gateway.currentPost, CommunityReaction.LIKE)
        model.react(gateway.currentPost, CommunityReaction.LIKE)
        assertEquals(1, gateway.reactionCalls)
        gateway.reactionCallback?.invoke(
            CommunityResult.Success(gateway.currentPost.copy(isLiked = true, likeCount = 57)),
        )
        assertEquals(
            57,
            model.state.value.posts
                .single()
                .likeCount,
        )
    }

    @Test fun `pagination appends unique posts and can retry a failed page`() {
        val model = CommunityFeedViewModel(repository, CommunityTestAuth())
        model.refresh()
        gateway.postRequests.last().done(CommunityResult.Success(CommunityPage(listOf(gateway.currentPost), 1, 2)))
        model.more()
        gateway.postRequests.last().done(CommunityResult.Failure(CommunityError.NETWORK))
        model.more()
        assertEquals(2, gateway.postRequests.last().page)
        gateway.postRequests.last().done(
            CommunityResult.Success(
                CommunityPage(listOf(gateway.currentPost, gateway.currentPost.copy(id = 43)), 2, 2),
            ),
        )
        assertEquals(
            listOf(42L, 43L),
            model.state.value.posts
                .map { it.id },
        )
        assertFalse(model.state.value.hasMore)
    }

    @Test fun `near end prefetch loads one page and stops at the final page`() {
        val model = CommunityFeedViewModel(repository, CommunityTestAuth())
        model.refresh()
        gateway.postRequests.last().done(CommunityResult.Success(CommunityPage(listOf(gateway.currentPost), 1, 2)))
        model.prefetch(-1, 21)
        model.prefetch(10, 21)
        assertEquals(1, gateway.postRequests.size)
        repeat(10) { model.prefetch(17, 21) }
        assertEquals(2, gateway.postRequests.size)
        assertEquals(2, gateway.postRequests.last().page)
        assertEquals(listOf(gateway.currentPost), model.state.value.posts)
        gateway.postRequests.last().done(
            CommunityResult.Success(CommunityPage(listOf(gateway.currentPost.copy(id = 41)), 2, 2)),
        )
        model.prefetch(40, 41)
        model.more()
        assertEquals(2, gateway.postRequests.size)
    }

    @Test fun `failed append waits for manual retry and keeps the loaded page`() {
        val model = CommunityFeedViewModel(repository, CommunityTestAuth())
        model.refresh()
        gateway.postRequests.last().done(CommunityResult.Success(CommunityPage(listOf(gateway.currentPost), 1, 3)))
        model.prefetch(1, 2)
        gateway.postRequests.last().done(CommunityResult.Failure(CommunityError.NETWORK))
        repeat(5) { model.prefetch(1, 2) }
        assertEquals(2, gateway.postRequests.size)
        assertEquals(1, model.state.value.page)
        assertEquals(2, model.state.value.failedPage)
        assertEquals(listOf(gateway.currentPost), model.state.value.posts)
        model.retry()
        assertEquals(2, gateway.postRequests.last().page)
        assertTrue(model.state.value.isLoading)
        assertNull(model.state.value.failedPage)
    }

    @Test fun `refresh and feed changes discard in flight append responses`() {
        val model = CommunityFeedViewModel(repository, CommunityTestAuth())
        model.refresh()
        gateway.postRequests.last().done(CommunityResult.Success(CommunityPage(listOf(gateway.currentPost), 1, 4)))
        model.prefetch(1, 2)
        val oldAppend = gateway.postRequests.last()
        model.refresh()
        gateway.postRequests.last().done(
            CommunityResult.Success(CommunityPage(listOf(gateway.currentPost.copy(id = 100)), 1, 4)),
        )
        oldAppend.done(CommunityResult.Success(CommunityPage(listOf(gateway.currentPost.copy(id = 41)), 2, 4)))
        assertEquals(
            listOf(100L),
            model.state.value.posts
                .map { it.id },
        )
        assertEquals(1, model.state.value.page)
        model.prefetch(1, 2)
        val previousFeedAppend = gateway.postRequests.last()
        model.select(CommunityFeed.FOLLOWING)
        previousFeedAppend.done(CommunityResult.Failure(CommunityError.NETWORK))
        assertTrue(model.state.value.isLoading)
        assertNull(model.state.value.failedPage)
        assertEquals(CommunityFeed.FOLLOWING, model.state.value.feed)
    }

    @Test fun `server order is preserved rather than sorting by IDs or creation time`() {
        val model = CommunityFeedViewModel(repository, CommunityTestAuth())
        val newlyPublished = gateway.currentPost.copy(id = 7, createdAt = "2025-01-01T00:00:00Z")
        val olderPublished = gateway.currentPost.copy(id = 99, createdAt = "2026-12-01T00:00:00Z")
        model.refresh()
        gateway.postRequests.last().done(
            CommunityResult.Success(CommunityPage(listOf(newlyPublished, olderPublished), 1, 2)),
        )
        model.prefetch(2, 3)
        gateway.postRequests.last().done(
            CommunityResult.Success(CommunityPage(listOf(olderPublished, gateway.currentPost.copy(id = 50)), 2, 2)),
        )
        assertEquals(
            listOf(7L, 99L, 50L),
            model.state.value.posts
                .map { it.id },
        )
    }

    @Test fun `empty pages and rate limit failures cannot cause automatic request loops`() {
        val model = CommunityFeedViewModel(repository, CommunityTestAuth())
        model.refresh()
        gateway.postRequests.last().done(CommunityResult.Success(CommunityPage(listOf(gateway.currentPost), 1, 1000)))
        model.prefetch(1, 2)
        gateway.postRequests.last().done(CommunityResult.Success(CommunityPage(emptyList(), 2, 1000)))
        repeat(10) { model.prefetch(1, 2) }
        assertEquals(2, gateway.postRequests.size)
        assertFalse(model.state.value.hasMore)
        model.refresh()
        gateway.postRequests.last().done(CommunityResult.Failure(CommunityError.RATE_LIMIT, retryAfterSeconds = 60))
        model.retry()
        repeat(10) { model.prefetch(1, 2) }
        assertEquals(3, gateway.postRequests.size)
    }

    @Test fun `a failed refresh retries page one instead of appending to stale pages`() {
        val model = CommunityFeedViewModel(repository, CommunityTestAuth())
        model.refresh()
        gateway.postRequests.last().done(CommunityResult.Success(CommunityPage(listOf(gateway.currentPost), 1, 1)))
        model.refresh()
        gateway.postRequests.last().done(CommunityResult.Failure(CommunityError.NETWORK))
        model.retry()
        assertEquals(1, gateway.postRequests.last().page)
        assertEquals(listOf(gateway.currentPost), model.state.value.posts)
    }

    @Test fun `a reaction failure does not unlock an in flight page request`() {
        val model = CommunityFeedViewModel(repository, CommunityTestAuth())
        model.refresh()
        gateway.postRequests.last().done(CommunityResult.Success(CommunityPage(listOf(gateway.currentPost), 1, 3)))
        model.prefetch(1, 2)
        model.react(gateway.currentPost, CommunityReaction.LIKE)
        gateway.reactionCallback?.invoke(CommunityResult.Failure(CommunityError.NETWORK))
        model.more()
        assertTrue(model.state.value.isLoading)
        assertEquals(2, gateway.postRequests.size)
    }

    @Test fun `network failure keeps the existing feed visible`() {
        val model = CommunityFeedViewModel(repository, CommunityTestAuth())
        model.refresh()
        gateway.postRequests.last().done(CommunityResult.Success(CommunityPage(listOf(gateway.currentPost), 1, 1)))
        model.refresh()
        gateway.postRequests.last().done(CommunityResult.Failure(CommunityError.NETWORK))
        assertEquals(1, model.state.value.posts.size)
        assertEquals(
            CommunityError.NETWORK,
            model.state.value.error
                ?.reason,
        )
    }

    @Test fun `reply uses the chosen comment and refreshes the total from the post`() {
        val model = CommunityDetailViewModel(repository, CommunityTestAuth(), 42)
        model.refresh()
        model.reply(gateway.currentComments.single())
        model.input(" A reply ")
        model.submitComment()
        assertEquals(80L, gateway.commentParent)
        assertEquals("A reply", gateway.commentBody)
        assertEquals(
            31,
            model.state.value.post
                ?.commentCount,
        )
        assertEquals("", model.state.value.input)
    }

    @Test fun `deleted parents hide their complete reply branch even when the server retains it`() {
        val child = CommunityComment(81, 42, 80, gateway.author, body = "Reply")
        gateway.currentComments = listOf(gateway.currentComments.single().copy(replyCount = 1, replies = listOf(child)))
        val model = CommunityDetailViewModel(repository, CommunityTestAuth(), 42)
        model.refresh()
        model.reply(child)
        model.input("Unsent reply")
        model.deleteComment(gateway.currentComments.single())
        assertTrue(
            model.state.value.thread.comments
                .getValue(80)
                .isDeleted,
        )
        assertEquals(
            emptyList<Long>(),
            model.state.value.thread
                .rows()
                .map { it.first.id },
        )
        assertNull(model.state.value.replyTo)
        assertEquals("Unsent reply", model.state.value.input)
        model.reply(child)
        assertNull(model.state.value.replyTo)
        model.edit(child)
        assertNull(model.state.value.editing)
        model.reply(
            model.state.value.thread.comments
                .getValue(80),
        )
        assertNull(model.state.value.replyTo)
    }

    @Test fun `cannot delete another readers comment`() {
        val model = CommunityDetailViewModel(repository, CommunityTestAuth(), 42)
        model.deleteComment(gateway.currentComments.single().copy(author = gateway.author.copy(id = 99)))
        assertEquals(0, gateway.deleteCommentCalls)
    }

    @Test fun `failed publish preserves text and uploaded images for retry`() {
        val model = CommunityComposerViewModel(repository, null)
        model.body("My new post")
        model.upload(CommunityUpload(byteArrayOf(1), "image/jpeg"))
        model.save(true)
        gateway.saveCallback?.invoke(CommunityResult.Failure(CommunityError.NETWORK))
        assertEquals("My new post", model.state.value.body)
        assertEquals(1, model.state.value.images.size)
        assertFalse(model.state.value.isSaving)
        assertFalse(model.state.value.saved)
        model.save(true)
        assertEquals(listOf(1L), gateway.savedInput?.imageIds)
    }

    @Test fun `published posts cannot be changed back into drafts`() {
        val model = CommunityComposerViewModel(repository, 42)
        model.load()
        model.save(false)
        assertEquals("published", gateway.savedInput?.status)
    }

    @Test fun `removed attached images are deleted only after a successful update`() {
        gateway.currentPost =
            gateway.currentPost.copy(
                images =
                    listOf(
                        com.tangkinhcac.app.data.model
                            .CommunityImage(9, "https://example.test/image"),
                    ),
            )
        val model = CommunityComposerViewModel(repository, 42)
        model.load()
        model.removeImage(9)
        model.save(true)
        assertTrue(gateway.removedImages.isEmpty())
        gateway.saveCallback?.invoke(CommunityResult.Failure(CommunityError.NETWORK))
        assertTrue(gateway.removedImages.isEmpty())
        model.save(true)
        gateway.saveCallback?.invoke(CommunityResult.Success(gateway.currentPost.copy(images = emptyList())))
        assertEquals(listOf(9L), gateway.removedImages)
    }

    @Test fun `validation prevents invalid content from reaching the gateway`() {
        var result: CommunityResult<*>? = null
        repository.savePost(null, CommunityPostInput("published", "public", " ", null, emptyList(), emptyList())) {
            result =
                it
        }
        assertEquals(CommunityError.VALIDATION, (result as CommunityResult.Failure).reason)
        assertNull(gateway.savedInput)
        repository.saveComment(42, null, null, " ") { result = it }
        assertEquals(0, gateway.commentCalls)
        repository.upload(CommunityUpload(byteArrayOf(1), "image/svg+xml")) { result = it }
        assertEquals(0, gateway.uploadCalls)
    }

    @Test fun `feed deletion removes only an owned post after server confirmation`() {
        val model = CommunityFeedViewModel(repository, CommunityTestAuth())
        model.refresh()
        val other = gateway.currentPost.copy(id = 43, author = gateway.author.copy(id = 99))
        gateway.postRequests.last().done(
            CommunityResult.Success(CommunityPage(listOf(gateway.currentPost, other), 1, 1)),
        )
        model.deletePost(43)
        assertEquals(2, model.state.value.posts.size)
        model.deletePost(42)
        assertEquals(
            listOf(43L),
            model.state.value.posts
                .map { it.id },
        )
    }
}
