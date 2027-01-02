package com.tangkinhcac.app.feature.article

import com.tangkinhcac.app.data.model.ArticleAuthor
import com.tangkinhcac.app.data.repository.ArticleSource
import com.tangkinhcac.app.data.repository.CommunityError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleListViewModelTest {
    private val repository =
        FakeArticleRepository().apply {
            pages[ArticleSource.LATEST] =
                listOf(listOf(testArticle(1), testArticle(2)), listOf(testArticle(2), testArticle(3)))
            featured = listOf(testArticle(1))
            writers = listOf(ArticleAuthor(7, "W", 1, false))
        }
    private val viewModel = ArticleListViewModel(repository, CoroutineScope(Dispatchers.Unconfined))
    private val state get() = viewModel.state.value
    private val items get() = state.rows.filterIsInstance<ArticleRow.Item>().map { it.article.id }

    @Test
    fun `explore leads with featured and does not repeat them`() {
        viewModel.refresh()
        assertEquals(ArticleRow.Hero(listOf(testArticle(1))), state.rows[0])
        assertEquals(ArticleRow.Section(ArticleSection.LATEST), state.rows[1])
        assertEquals(listOf(2L), items)
        assertFalse(state.loading)
    }

    @Test
    fun `next page is appended once, without duplicates, and stays after a refresh`() {
        viewModel.refresh()
        viewModel.prefetch(0, 100)
        assertEquals(listOf(2L), items)
        viewModel.prefetch(2, 3)
        assertEquals(listOf(2L, 3L), items)
        val calls = repository.asked.size
        viewModel.prefetch(3, 4)
        assertEquals(calls, repository.asked.size)
        viewModel.refresh()
        assertEquals(listOf(2L, 3L), items)
    }

    @Test
    fun `later pages are dropped once an article was edited or deleted`() {
        viewModel.refresh()
        viewModel.prefetch(2, 3)
        assertEquals(listOf(2L, 3L), items)
        repository.changes++
        viewModel.refresh()
        assertEquals(listOf(2L), items)
    }

    @Test
    fun `a failed next page keeps the list and retries that page only`() {
        viewModel.refresh()
        repository.fail("articles", CommunityError.NETWORK)
        viewModel.prefetch(2, 3)
        assertEquals(listOf(2L), items)
        assertEquals(CommunityError.NETWORK, (state.rows.last() as ArticleRow.Status).failure?.reason)
        repository.asked.clear()
        viewModel.retry()
        assertEquals(listOf("articles LATEST  2"), repository.asked)
        assertEquals(listOf(2L, 3L), items)
        assertNull(state.failure)
    }

    @Test
    fun `a failed first load shows the failure and can be retried`() {
        repository.fail("featured", CommunityError.NETWORK)
        viewModel.refresh()
        assertTrue(state.rows.isEmpty())
        assertEquals(CommunityError.NETWORK, state.failure?.reason)
        viewModel.retry()
        assertEquals(listOf(2L), items)
    }

    @Test
    fun `an answer for the tab left behind is dropped`() {
        repository.pages[ArticleSource.FOLLOWING] = listOf(listOf(testArticle(5)))
        repository.hold = true
        viewModel.refresh()
        viewModel.feed(ArticleFeed.FOLLOWING)
        repository.release()
        assertEquals(listOf(5L), items)
    }

    @Test
    fun `search waits for a pause and for two letters`() {
        repository.pages[ArticleSource.SEARCH] = listOf(listOf(testArticle(4)))
        viewModel.refresh()
        repository.asked.clear()
        viewModel.search("t")
        assertFalse(state.searching)
        viewModel.search("tâ")
        viewModel.search("tây ")
        assertTrue(state.searching && state.loading)
        assertTrue(repository.asked.isEmpty())
        val deadline = System.currentTimeMillis() + 5_000
        while (state.loading && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertEquals(listOf("articles SEARCH tây 1", "writers tây"), repository.asked)
        assertEquals(listOf(4L), items)
        viewModel.search("")
        assertFalse(state.searching)
        assertEquals(listOf(2L), items)
    }

    @Test
    fun `following a writer updates the button, and a failure is reported`() {
        viewModel.feed(ArticleFeed.FOLLOWING)
        repository.hold = true
        viewModel.follow(repository.writers[0])
        viewModel.follow(repository.writers[0])
        assertEquals(1, repository.asked.count { it == "follow 7 true" })
        repository.writers = listOf(ArticleAuthor(7, "W", 1, true))
        repository.release()
        assertEquals(ArticleRow.Writer(repository.writers[0]), state.rows.last())

        repository.fail("follow", CommunityError.NETWORK)
        viewModel.follow(repository.writers[0])
        assertTrue(state.notice is ArticleNotice.Failed)
    }
}
