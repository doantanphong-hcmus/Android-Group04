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

    @Test fun `deleted parents keep their children according to the server contract`() {
        val child = CommunityComment(81, 42, 80, gateway.author, body = "Reply")
        gateway.currentComments = listOf(gateway.currentComments.single().copy(replyCount = 1, replies = listOf(child)))
        val model = CommunityDetailViewModel(repository, CommunityTestAuth(), 42)
        model.refresh()
        model.deleteComment(gateway.currentComments.single())
        assertTrue(
            model.state.value.thread.comments
                .getValue(80)
                .isDeleted,
        )
        assertEquals(
            listOf(80L, 81L),
            model.state.value.thread
                .rows()
                .map { it.first.id },
        )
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
