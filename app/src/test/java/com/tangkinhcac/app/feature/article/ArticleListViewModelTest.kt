package com.tangkinhcac.app.feature.article

import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.model.ArticleComment
import com.tangkinhcac.app.data.model.ArticleDraft
import com.tangkinhcac.app.data.model.CommentReportReason
import com.tangkinhcac.app.data.repository.ArticleRepository
import org.junit.Assert.assertEquals
import org.junit.Test

class ArticleListViewModelTest {
    private val repository =
        FakeArticleRepository(
            listOf(
                article("hero", author = "Lâm Khê", featured = true),
                article("plain", author = "Lâm Khê", title = "Tây Du Ký và đường thỉnh kinh"),
                article("other", author = "Hạ Vũ"),
                article("own", author = "Tôi", mine = true),
            ),
            progress = linkedMapOf("plain" to 40),
        )

    @Test
    fun `explore leads with featured, then the rest`() {
        val rows =
            ArticleListViewModel(repository)
                .apply { refresh() }
                .state.value.rows

        assertEquals(listOf("hero"), (rows[0] as ArticleRow.Hero).items.map { it.article.id })
        assertEquals(ArticleRow.Section(ArticleSection.LATEST), rows[1])
        assertEquals(listOf("plain", "other", "own"), rows.drop(2).map { (it as ArticleRow.Item).summary.article.id })
        assertEquals(1, (rows[2] as ArticleRow.Item).summary.comments)
        assertEquals(40, (rows[2] as ArticleRow.Item).summary.progress)
    }

    @Test
    fun `following shows followed writers' articles and suggests the others, never yourself`() {
        val viewModel = ArticleListViewModel(repository).apply { feed(ArticleFeed.FOLLOWING) }
        assertEquals(
            listOf(ArticleRow.Section(ArticleSection.SUGGESTED)) +
                listOf(ArticleWriter("Lâm Khê", 2, false), ArticleWriter("Hạ Vũ", 1, false)).map(ArticleRow::Writer),
            viewModel.state.value.rows,
        )

        viewModel.follow("Hạ Vũ", true)
        val rows = viewModel.state.value.rows
        assertEquals(ArticleRow.Section(ArticleSection.FOLLOWING), rows[0])
        assertEquals("other", (rows[1] as ArticleRow.Item).summary.article.id)
        assertEquals(
            listOf(ArticleRow.Section(ArticleSection.SUGGESTED), ArticleRow.Writer(ArticleWriter("Lâm Khê", 2, false))),
            rows.drop(2),
        )
    }

    @Test
    fun `search ignores accents and matches writers by name and articles by text`() {
        val viewModel = ArticleListViewModel(repository)
        viewModel.search("lam khe")
        val rows = viewModel.state.value.rows
        assertEquals(ArticleRow.Section(ArticleSection.WRITERS), rows[0])
        assertEquals(ArticleWriter("Lâm Khê", 2, false), (rows[1] as ArticleRow.Writer).writer)
        assertEquals(ArticleRow.Section(ArticleSection.RESULTS), rows[2])
        assertEquals(listOf("hero", "plain"), rows.drop(3).map { (it as ArticleRow.Item).summary.article.id })

        viewModel.search("  DUONG THINH ")
        assertEquals(
            listOf(ArticleRow.Section(ArticleSection.RESULTS), "plain"),
            viewModel.state.value.rows
                .map { (it as? ArticleRow.Item)?.summary?.article?.id ?: it },
        )

        viewModel.search("không có")
        assertEquals(emptyList<ArticleRow>(), viewModel.state.value.rows)
    }

    private fun article(
        id: String,
        author: String,
        title: String = id,
        featured: Boolean = false,
        mine: Boolean = false,
    ) = Article(
        id = id,
        title = title,
        subtitle = "",
        author = author,
        publishedAt = 0,
        body = "Một đoạn văn.",
        featured = featured,
        mine = mine,
    )
}

private class FakeArticleRepository(
    private val articles: List<Article>,
    private val progress: Map<String, Int>,
) : ArticleRepository {
    private val following = mutableSetOf<String>()

    override fun articles() = articles

    override fun article(id: String) = articles.firstOrNull { it.id == id }

    override fun draft() = ArticleDraft()

    override fun saveDraft(draft: ArticleDraft) = Unit

    override fun publish(
        draft: ArticleDraft,
        author: String,
    ) = error("unused")

    override fun saveImage(bytes: ByteArray) = error("unused")

    override fun imageFile(name: String) = null

    override var readerTextSize = 18

    override fun comments(articleId: String) =
        if (articleId == "plain") listOf(ArticleComment("c1", "Mộc Lan", "Hay.", 0)) else emptyList()

    override fun addComment(
        articleId: String,
        author: String,
        body: String,
    ) = error("unused")

    override fun vote(
        commentId: String,
        vote: Int,
    ) = Unit

    override fun report(
        commentId: String,
        reason: CommentReportReason,
        detail: String,
    ) = Unit

    override fun readingProgress() = progress

    override fun saveProgress(
        articleId: String,
        percent: Int,
    ) = Unit

    override fun followedAuthors() = following.toSet()

    override fun setFollowing(
        author: String,
        following: Boolean,
    ) {
        if (following) this.following += author else this.following -= author
    }
}
