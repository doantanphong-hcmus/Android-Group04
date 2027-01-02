package com.tangkinhcac.app.feature.article

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.model.ArticleAuthor
import com.tangkinhcac.app.data.repository.ArticleRepository
import com.tangkinhcac.app.data.repository.ArticleSource
import com.tangkinhcac.app.data.repository.CommunityResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class ArticleFeed { EXPLORE, FOLLOWING }

internal enum class ArticleSection { LATEST, FOLLOWING, SUGGESTED, WRITERS, RESULTS }

internal sealed interface ArticleRow {
    data class Hero(
        val items: List<Article>,
    ) : ArticleRow

    data class Section(
        val section: ArticleSection,
    ) : ArticleRow

    data class Item(
        val article: Article,
    ) : ArticleRow

    data class Writer(
        val writer: ArticleAuthor,
    ) : ArticleRow

    /** Closes the list while the next page loads, or after it failed. */
    data class Status(
        val failure: CommunityResult.Failure?,
    ) : ArticleRow
}

internal data class ArticleListUiState(
    val feed: ArticleFeed = ArticleFeed.EXPLORE,
    val query: String = "",
    /** Results replace the feed once the query is long enough for the server. */
    val searching: Boolean = false,
    val rows: List<ArticleRow> = emptyList(),
    val hasDraft: Boolean = false,
    val loading: Boolean = true,
    val failure: CommunityResult.Failure? = null,
    val notice: ArticleNotice? = null,
)

internal class ArticleListViewModel(
    private val repository: ArticleRepository,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private data class Screen(
        val source: ArticleSource,
        val query: String = "",
    )

    private data class Content(
        val featured: List<Article> = emptyList(),
        val writers: List<ArticleAuthor> = emptyList(),
        val articles: List<Article> = emptyList(),
        val page: Int = 1,
        val lastPage: Int = 1,
    )

    private val _state = MutableStateFlow(ArticleListUiState())
    val state: StateFlow<ArticleListUiState> = _state.asStateFlow()

    /** What each feed last showed, so switching back is instant while it refreshes. */
    private var contents = emptyMap<Screen, Content>()
    private var changes = repository.changes

    /** Answers to an older request are dropped. */
    private var generation = 0
    private var loadingMore = false
    private var typing: Job? = null
    private var following = emptySet<Long>()

    private val screen: Screen
        get() {
            val query =
                _state.value.query
                    .trim()
                    .take(MAX_QUERY_LENGTH)
            return when {
                query.length >= MIN_QUERY_LENGTH -> Screen(ArticleSource.SEARCH, query)
                _state.value.feed == ArticleFeed.EXPLORE -> Screen(ArticleSource.LATEST)
                else -> Screen(ArticleSource.FOLLOWING)
            }
        }

    fun feed(feed: ArticleFeed) {
        if (feed == _state.value.feed) return
        _state.value = _state.value.copy(feed = feed)
        load()
    }

    fun search(query: String) {
        if (query == _state.value.query) return
        val before = screen
        _state.value = _state.value.copy(query = query)
        if (screen == before) return
        if (screen.source != ArticleSource.SEARCH) return load()
        begin()
        typing =
            viewModelScope.launch {
                delay(TYPING_PAUSE_MS)
                load()
            }
    }

    /** The draft and the articles may have changed while another screen was open. */
    fun refresh() {
        _state.value = _state.value.copy(hasDraft = !repository.draft().isEmpty)
        if (changes != repository.changes) {
            // Later pages are not reloaded, so they could keep showing a deleted article or an old title.
            changes = repository.changes
            contents = emptyMap()
        }
        if (typing?.isActive != true) load()
    }

    /** Loads the next page when the reader nears the end of the list. */
    fun prefetch(
        lastVisible: Int,
        total: Int,
    ) {
        if (lastVisible >= total - PREFETCH_ROWS) more()
    }

    fun retry() {
        if (loadingMore) {
            _state.value = _state.value.copy(failure = null)
            more()
        } else {
            load()
        }
    }

    fun follow(writer: ArticleAuthor) {
        if (writer.id in following) return
        following = following + writer.id
        repository.follow(writer.id, !writer.following) { result ->
            following = following - writer.id
            when (result) {
                is CommunityResult.Success -> {
                    val now = result.value.isFollowing
                    contents =
                        contents.mapValues { (_, content) ->
                            content.copy(
                                writers =
                                    content.writers.map { if (it.id == writer.id) it.copy(following = now) else it },
                            )
                        }
                    publish()
                    // The followed feed changes with it; other screens only show the button.
                    if (screen.source == ArticleSource.FOLLOWING) load()
                }
                is CommunityResult.Failure ->
                    _state.value = _state.value.copy(notice = ArticleNotice.Failed(result) { follow(writer) })
            }
        }
    }

    fun noticeShown() {
        _state.value = _state.value.copy(notice = null)
    }

    override fun onCleared() {
        generation++
    }

    private fun begin(): Int {
        typing?.cancel()
        loadingMore = false
        _state.value = _state.value.copy(loading = true, failure = null)
        publish()
        return ++generation
    }

    private fun load() {
        val run = begin()
        val target = screen
        var content = Content()
        var failure: CommunityResult.Failure? = null
        var waiting = 2

        fun <T> part(
            result: CommunityResult<T>,
            use: (T) -> Unit,
        ) {
            if (run != generation) return
            when (result) {
                is CommunityResult.Success -> use(result.value)
                is CommunityResult.Failure -> failure = failure ?: result
            }
            if (--waiting > 0) return
            if (failure == null) {
                contents =
                    contents.filterKeys { it.source != ArticleSource.SEARCH } +
                    (target to content.keepingPagesOf(contents[target], target))
            }
            _state.value = _state.value.copy(loading = false, failure = failure)
            publish()
        }

        repository.articles(target.source, target.query, 1) { result ->
            part(result) { content = content.copy(articles = it.items, lastPage = it.lastPage) }
        }
        if (target.source == ArticleSource.LATEST) {
            repository.featured { result -> part(result) { content = content.copy(featured = it) } }
        } else {
            repository.writers(target.query.ifEmpty { null }) { result ->
                part(result) { content = content.copy(writers = it) }
            }
        }
    }

    /** Pages already loaded stay, so coming back from an article keeps the place in the list. */
    private fun Content.keepingPagesOf(
        old: Content?,
        target: Screen,
    ): Content =
        // An unfollowed writer must leave the followed feed, so that one starts over.
        if (old == null || old.page == 1 || target.source == ArticleSource.FOLLOWING) {
            this
        } else {
            copy(articles = (articles + old.articles).distinctBy { it.id }, page = old.page)
        }

    private fun more() {
        val target = screen
        val content = contents[target] ?: return
        val current = _state.value
        if (current.loading || current.failure != null || content.page >= content.lastPage) return
        loadingMore = true
        _state.value = current.copy(loading = true)
        publish()
        val run = ++generation
        repository.articles(target.source, target.query, content.page + 1) { result ->
            if (run != generation) return@articles
            when (result) {
                is CommunityResult.Success -> {
                    loadingMore = false
                    val latest = contents.getValue(target)
                    contents = contents + (
                        target to
                            latest.copy(
                                articles = (latest.articles + result.value.items).distinctBy { it.id },
                                page = latest.page + 1,
                                lastPage = result.value.lastPage,
                            )
                    )
                    _state.value = _state.value.copy(loading = false)
                }
                is CommunityResult.Failure -> _state.value = _state.value.copy(loading = false, failure = result)
            }
            publish()
        }
    }

    private fun publish() {
        val target = screen
        val content = contents[target]
        val rows = content?.let { rows(target.source, it) }.orEmpty()
        val closing =
            if (rows.isNotEmpty() && (loadingMore || _state.value.failure != null)) {
                listOf(ArticleRow.Status(_state.value.failure))
            } else {
                emptyList()
            }
        _state.value =
            _state.value.copy(searching = target.source == ArticleSource.SEARCH, rows = rows + closing)
    }

    private fun rows(
        source: ArticleSource,
        content: Content,
    ): List<ArticleRow> {
        fun fresh(article: Article) = article.copy(progress = repository.progress(article))

        val featured = content.featured.map(::fresh)
        val shown = featured.map { it.id }.toSet()
        val articles = content.articles.filter { it.id !in shown }.map { ArticleRow.Item(fresh(it)) }
        val writers = content.writers.map(ArticleRow::Writer)
        return when (source) {
            ArticleSource.LATEST ->
                listOf(ArticleRow.Hero(featured)).filter { featured.isNotEmpty() } +
                    section(ArticleSection.LATEST, articles)
            ArticleSource.FOLLOWING ->
                section(ArticleSection.FOLLOWING, articles) + section(ArticleSection.SUGGESTED, writers)
            ArticleSource.SEARCH ->
                section(ArticleSection.WRITERS, writers) + section(ArticleSection.RESULTS, articles)
        }
    }

    private fun section(
        section: ArticleSection,
        rows: List<ArticleRow>,
    ): List<ArticleRow> = if (rows.isEmpty()) emptyList() else listOf(ArticleRow.Section(section)) + rows

    companion object {
        const val MIN_QUERY_LENGTH = 2
        const val MAX_QUERY_LENGTH = 100
        const val TYPING_PAUSE_MS = 400L
        const val PREFETCH_ROWS = 4

        fun factory(repository: ArticleRepository): ViewModelProvider.Factory =
            viewModelFactory { initializer { ArticleListViewModel(repository) } }
    }
}

/** Reaching the end of the text is rare to the pixel, so the last few percent count as read. */
internal const val READ_PERCENT = 95
