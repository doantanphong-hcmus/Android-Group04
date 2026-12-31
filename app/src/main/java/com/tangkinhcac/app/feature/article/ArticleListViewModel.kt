package com.tangkinhcac.app.feature.article

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.repository.ArticleRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.Normalizer
import java.util.Locale

internal data class ArticleSummary(
    val article: Article,
    val minutes: Int,
    val excerpt: String,
    val comments: Int,
    /** Percent read, 0 when never opened. */
    val progress: Int,
) {
    val read get() = progress >= READ_PERCENT
}

internal data class ArticleWriter(
    val name: String,
    val articles: Int,
    val following: Boolean,
)

internal enum class ArticleFeed { EXPLORE, FOLLOWING }

internal enum class ArticleSection { LATEST, FOLLOWING, SUGGESTED, WRITERS, RESULTS }

internal sealed interface ArticleRow {
    data class Hero(
        val items: List<ArticleSummary>,
    ) : ArticleRow

    data class Section(
        val section: ArticleSection,
    ) : ArticleRow

    data class Item(
        val summary: ArticleSummary,
    ) : ArticleRow

    data class Writer(
        val writer: ArticleWriter,
    ) : ArticleRow
}

internal data class ArticleListUiState(
    val feed: ArticleFeed = ArticleFeed.EXPLORE,
    /** Non-blank while searching; results then replace the feed. */
    val query: String = "",
    val rows: List<ArticleRow> = emptyList(),
    val hasDraft: Boolean = false,
)

internal class ArticleListViewModel(
    private val repository: ArticleRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ArticleListUiState())
    val state: StateFlow<ArticleListUiState> = _state.asStateFlow()

    fun feed(feed: ArticleFeed) {
        _state.value = _state.value.copy(feed = feed)
        refresh()
    }

    fun search(query: String) {
        if (query == _state.value.query) return
        _state.value = _state.value.copy(query = query)
        refresh()
    }

    fun follow(
        author: String,
        following: Boolean,
    ) {
        repository.setFollowing(author, following)
        refresh()
    }

    fun refresh() {
        val progress = repository.readingProgress()
        val articles = repository.articles().map { summary(it, progress[it.id] ?: 0) }
        val followed = repository.followedAuthors()
        // The reader's own posts are not someone to follow.
        val writers =
            articles
                .filterNot { it.article.mine }
                .groupingBy { it.article.author }
                .eachCount()
                .map { (name, count) -> ArticleWriter(name, count, name in followed) }
                .sortedByDescending { it.articles }
        val current = _state.value
        val query = searchKey(current.query.trim())
        val rows =
            when {
                query.isNotEmpty() -> results(query, articles, writers)
                current.feed == ArticleFeed.FOLLOWING -> following(articles, writers, followed)
                else -> explore(articles)
            }
        _state.value = current.copy(rows = rows, hasDraft = !repository.draft().isEmpty)
    }

    private fun explore(articles: List<ArticleSummary>): List<ArticleRow> {
        val hero = articles.filter { it.article.featured }
        return buildList {
            if (hero.isNotEmpty()) add(ArticleRow.Hero(hero))
            section(ArticleSection.LATEST, articles.filter { it !in hero }.map(ArticleRow::Item))
        }
    }

    private fun following(
        articles: List<ArticleSummary>,
        writers: List<ArticleWriter>,
        followed: Set<String>,
    ): List<ArticleRow> =
        buildList {
            section(ArticleSection.FOLLOWING, articles.filter { it.article.author in followed }.map(ArticleRow::Item))
            section(ArticleSection.SUGGESTED, writers.filterNot { it.following }.map(ArticleRow::Writer))
        }

    /** Writers by name, articles by title, subtitle, author or text; accents and case do not matter. */
    private fun results(
        query: String,
        articles: List<ArticleSummary>,
        writers: List<ArticleWriter>,
    ): List<ArticleRow> =
        buildList {
            section(ArticleSection.WRITERS, writers.filter { query in searchKey(it.name) }.map(ArticleRow::Writer))
            val matches =
                articles.filter {
                    val article = it.article
                    query in searchKey("${article.title}\n${article.subtitle}\n${article.author}\n${article.body}")
                }
            section(ArticleSection.RESULTS, matches.map(ArticleRow::Item))
        }

    private fun MutableList<ArticleRow>.section(
        section: ArticleSection,
        rows: List<ArticleRow>,
    ) {
        if (rows.isEmpty()) return
        add(ArticleRow.Section(section))
        addAll(rows)
    }

    private fun summary(
        article: Article,
        progress: Int,
    ): ArticleSummary {
        val blocks = ArticleMarkup.parse(article.body)
        return ArticleSummary(
            article,
            ArticleMarkup.readingMinutes(blocks),
            ArticleMarkup.plain(article.subtitle).ifBlank { ArticleMarkup.excerpt(blocks) },
            repository.comments(article.id).size,
            progress,
        )
    }

    companion object {
        fun factory(repository: ArticleRepository): ViewModelProvider.Factory =
            viewModelFactory { initializer { ArticleListViewModel(repository) } }
    }
}

/** Past this point the reader has reached the closing lines. */
internal const val READ_PERCENT = 95

/** Lets "lam khe" find "Lâm Khê": Vietnamese readers often type without accents. */
internal fun searchKey(text: String): String =
    Normalizer
        .normalize(text.lowercase(Locale.ROOT).replace('đ', 'd'), Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")

private val COMBINING_MARKS = Regex("\\p{Mn}+")
