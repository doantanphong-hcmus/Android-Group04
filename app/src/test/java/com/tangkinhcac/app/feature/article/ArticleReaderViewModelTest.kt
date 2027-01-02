package com.tangkinhcac.app.feature.article

import com.tangkinhcac.app.data.model.CommentReportReason
import com.tangkinhcac.app.data.repository.ArticleSource
import com.tangkinhcac.app.data.repository.CommunityError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleReaderViewModelTest {
    private val repository =
        FakeArticleRepository().apply {
            pages[ArticleSource.LATEST] = listOf(listOf(testArticle(1, progress = 40, comments = 3)))
            commentPages =
                listOf(listOf(testComment(10), testComment(11, mine = true)), listOf(testComment(11), testComment(12)))
        }

    private fun open() = ArticleReaderViewModel(repository, null, 1)

    private val ArticleReaderViewModel.ids get() = state.value.comments.map { it.id }

    @Test
    fun `no connection is a failure to retry, not a missing article`() {
        repository.fail("article", CommunityError.NETWORK)
        val viewModel = open()
        assertEquals(
            CommunityError.NETWORK,
            viewModel.state.value.failure
                ?.reason,
        )
        viewModel.retry()
        assertNull(viewModel.state.value.failure)
        assertEquals(
            40,
            viewModel.state.value.article
                ?.progress,
        )
    }

    @Test
    fun `comments load page by page without duplicates`() {
        val viewModel = open()
        assertEquals(listOf(10L, 11L), viewModel.ids)
        repository.fail("comments", CommunityError.NETWORK)
        viewModel.moreComments()
        assertNotNull(viewModel.state.value.commentsFailure)
        viewModel.moreComments()
        assertEquals(listOf(10L, 11L, 12L), viewModel.ids)
        val calls = repository.asked.size
        viewModel.moreComments()
        assertEquals(calls, repository.asked.size)
    }

    @Test
    fun `a comment is shown and counted only once sent`() {
        val viewModel = open()
        viewModel.comment("   ")
        viewModel.comment("x".repeat(1001))
        repository.fail("addComment", CommunityError.NETWORK)
        viewModel.comment(" Hay ")
        assertTrue(viewModel.state.value.notice is ArticleNotice.Failed)
        assertEquals(listOf(10L, 11L), viewModel.ids)
        viewModel.comment(" Hay ")
        assertEquals(ArticleNotice.CommentSent, viewModel.state.value.notice)
        assertEquals(listOf(50L, 10L, 11L), viewModel.ids)
        assertEquals(
            4,
            viewModel.state.value.article
                ?.comments,
        )
        assertEquals(listOf("addComment Hay", "addComment Hay"), repository.asked.filter { "addComment" in it })
    }

    @Test
    fun `voting again takes it back and your own comment has no vote`() {
        val viewModel = open()
        viewModel.vote(viewModel.state.value.comments[0], 1)
        viewModel.vote(viewModel.state.value.comments[0], 1)
        viewModel.vote(viewModel.state.value.comments[1], 1)
        assertEquals(listOf("vote 10 1", "vote 10 0"), repository.asked.filter { it.startsWith("vote") })
        assertEquals(listOf(10L, 11L), viewModel.ids)
    }

    @Test
    fun `a reported comment disappears only after the server accepts it`() {
        val viewModel = open()
        val comment = viewModel.state.value.comments[0]
        repository.fail("report", CommunityError.NETWORK)
        viewModel.report(comment, CommentReportReason.SPAM, "")
        assertEquals(listOf(10L, 11L), viewModel.ids)
        viewModel.report(comment, CommentReportReason.SPAM, "")
        assertEquals(listOf(11L), viewModel.ids)
        assertEquals(
            2,
            viewModel.state.value.article
                ?.comments,
        )
    }

    @Test
    fun `an unchanged position is not sent`() {
        val viewModel = open()
        viewModel.saveProgress(40)
        viewModel.saveProgress(60)
        viewModel.saveProgress(60)
        assertEquals(listOf("progress 60"), repository.asked.filter { it.startsWith("progress") })
    }

    @Test
    fun `only the author can change who sees it, and a failure changes nothing`() {
        open().setPrivate(true)
        assertTrue(repository.asked.none { it.startsWith("setPrivate") })
        repository.pages[ArticleSource.LATEST] = listOf(listOf(testArticle(1).copy(mine = true)))
        val viewModel = open()
        repository.fail("setPrivate", CommunityError.NETWORK)
        viewModel.setPrivate(true)
        assertEquals(
            false,
            viewModel.state.value.article
                ?.isPrivate,
        )
        (viewModel.state.value.notice as ArticleNotice.Failed).retry()
        assertEquals(
            true,
            viewModel.state.value.article
                ?.isPrivate,
        )
    }

    @Test
    fun `only the author can delete, and a failure keeps the article open`() {
        open().delete()
        assertTrue(repository.asked.none { it.startsWith("delete") })
        repository.pages[ArticleSource.LATEST] = listOf(listOf(testArticle(1).copy(mine = true)))
        val viewModel = open()
        repository.fail("delete", CommunityError.NETWORK)
        viewModel.delete()
        assertFalse(viewModel.state.value.deleted)
        (viewModel.state.value.notice as ArticleNotice.Failed).retry()
        assertTrue(viewModel.state.value.deleted)
    }
}
