package com.tangkinhcac.app.feature.article

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.model.ArticleDraft
import com.tangkinhcac.app.data.model.ArticleInput
import com.tangkinhcac.app.data.repository.ArticleRepository
import com.tangkinhcac.app.data.repository.CommunityError
import com.tangkinhcac.app.data.repository.CommunityResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

internal data class ArticleEditorUiState(
    val draft: ArticleDraft = ArticleDraft(),
    val publishing: Boolean = false,
    val error: Error? = null,
    val notice: ArticleNotice.Failed? = null,
    val publishedId: Long? = null,
    /** True when changing a published article instead of writing a new one. */
    val editing: Boolean = false,
    /** The article as published; null for a new one, while loading, or after [loadFailure]. */
    val original: Article? = null,
    val loadFailure: CommunityResult.Failure? = null,
) {
    val ready get() = !editing || original != null

    /** Whether there are edits to a published article that leaving would lose. */
    val changed
        get() =
            original != null &&
                (
                    draft.title != original.title ||
                        draft.subtitle != original.subtitle ||
                        draft.body != original.body ||
                        draft.coverFile != original.coverImage
                )

    /** Addresses of the pictures already published, by name. */
    val pictures: Map<String, String>
        get() {
            val cover = original?.coverImage ?: return original?.images.orEmpty()
            return original.images + (cover to original.coverUrl.orEmpty())
        }

    enum class Error { TITLE_TOO_SHORT, BODY_TOO_SHORT, BODY_TOO_LONG, TOO_MANY_IMAGES, IMAGE }
}

internal class ArticleEditorViewModel(
    private val repository: ArticleRepository,
    private val articleId: Long? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val _state =
        MutableStateFlow(
            if (articleId == null) ArticleEditorUiState(repository.draft()) else ArticleEditorUiState(editing = true),
        )
    val state: StateFlow<ArticleEditorUiState> = _state.asStateFlow()
    private var cleared = false

    init {
        load()
    }

    fun retryLoad() {
        if (_state.value.loadFailure == null) return
        _state.value = _state.value.copy(loadFailure = null)
        load()
    }

    private fun load() {
        if (articleId == null) return
        repository.article(articleId) { result ->
            _state.value =
                when (result) {
                    is CommunityResult.Success -> {
                        val article = result.value
                        if (article.mine) {
                            val loaded = _state.value.copy(original = article)
                            loaded.copy(
                                draft =
                                    ArticleDraft(
                                        title = article.title,
                                        subtitle = article.subtitle,
                                        body = article.body,
                                        coverFile = article.coverImage,
                                        uploads = loaded.published(),
                                    ),
                            )
                        } else {
                            _state.value.copy(loadFailure = CommunityResult.Failure(CommunityError.FORBIDDEN))
                        }
                    }
                    is CommunityResult.Failure -> _state.value.copy(loadFailure = result)
                }
        }
    }

    /** Pictures the server already has keep their names and are not uploaded again. */
    private fun ArticleEditorUiState.published() = pictures.keys.associateWith { it }

    fun title(value: String) = edit { it.copy(title = value) }

    fun subtitle(value: String) = edit { it.copy(subtitle = value) }

    fun body(value: String) = edit { it.copy(body = value) }

    fun setPrivate(private: Boolean) = edit { it.copy(isPrivate = private) }

    fun cover(file: String?) = edit { it.copy(coverFile = file) }

    fun imageFailed() {
        _state.value = _state.value.copy(error = ArticleEditorUiState.Error.IMAGE)
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null, notice = null)
    }

    fun discard() {
        if (_state.value.publishing || articleId != null) return
        repository.saveDraft(ArticleDraft())
        _state.value = ArticleEditorUiState()
    }

    /** Uploads the pictures one by one, then sends the article. A failure keeps the draft and what was uploaded. */
    fun publish() {
        val current = _state.value
        if (current.publishing || current.publishedId != null || (current.editing && !current.changed)) return
        val draft = current.draft
        val error =
            when {
                draft.title.trim().length < MIN_TITLE_LENGTH -> ArticleEditorUiState.Error.TITLE_TOO_SHORT
                ArticleMarkup.wordCount(ArticleMarkup.parse(draft.body)) < MIN_BODY_WORDS ->
                    ArticleEditorUiState.Error.BODY_TOO_SHORT
                draft.body.length > MAX_BODY_LENGTH -> ArticleEditorUiState.Error.BODY_TOO_LONG
                ArticleMarkup.imageNames(draft.body).size > MAX_BODY_IMAGES ->
                    ArticleEditorUiState.Error.TOO_MANY_IMAGES
                else -> null
            }
        if (error != null) {
            _state.value = current.copy(error = error)
            return
        }
        _state.value = current.copy(publishing = true, error = null, notice = null)
        save(draft.copy(publishKey = draft.publishKey ?: UUID.randomUUID().toString()))
        send()
    }

    override fun onCleared() {
        cleared = true
    }

    private fun send() {
        val draft = _state.value.draft
        val picture =
            (listOfNotNull(draft.coverFile) + ArticleMarkup.imageNames(draft.body))
                .firstOrNull { it !in draft.uploads } ?: return submit(draft)
        val file = repository.imageFile(picture)
        if (file == null) {
            _state.value = _state.value.copy(publishing = false, error = ArticleEditorUiState.Error.IMAGE)
            return
        }
        repository.uploadImage(file) { result ->
            // Leaving the editor stops here; the draft stays for later.
            if (cleared) return@uploadImage
            when (result) {
                is CommunityResult.Success -> {
                    save(draft.copy(uploads = draft.uploads + (picture to result.value)))
                    send()
                }
                is CommunityResult.Failure ->
                    if (result.reason == CommunityError.VALIDATION) {
                        _state.value = _state.value.copy(publishing = false, error = ArticleEditorUiState.Error.IMAGE)
                    } else {
                        failed(result)
                    }
            }
        }
    }

    private fun submit(draft: ArticleDraft) {
        val key = requireNotNull(draft.publishKey)
        val input =
            ArticleInput(
                title = draft.title.trim(),
                subtitle = draft.subtitle.trim(),
                body = ArticleMarkup.renameImages(draft.body, draft.uploads).trim(),
                coverImage = draft.coverFile?.let(draft.uploads::getValue),
                isPrivate = draft.isPrivate,
            )
        val done = { result: CommunityResult<Article> ->
            when (result) {
                is CommunityResult.Success -> {
                    // Also after the editor closed, unless the draft was changed since.
                    if (repository.draft().publishKey == key) repository.saveDraft(ArticleDraft())
                    _state.value = ArticleEditorUiState(publishedId = result.value.id)
                }
                is CommunityResult.Failure -> {
                    // The server drops unused pictures after a day, so a refused article uploads them again.
                    if (!cleared && result.fields.any { it == "body" || it == "cover_image" }) {
                        save(draft.copy(uploads = _state.value.published(), publishKey = null))
                    }
                    failed(result)
                }
            }
        }
        if (articleId == null) repository.publish(input, key, done) else repository.update(articleId, input, done)
    }

    private fun failed(failure: CommunityResult.Failure) {
        _state.value =
            _state.value.copy(publishing = false, notice = ArticleNotice.Failed(failure, ::publish))
    }

    private fun edit(change: (ArticleDraft) -> ArticleDraft) {
        val current = _state.value
        if (current.publishing || current.publishedId != null || !current.ready) return
        val changed = change(current.draft)
        if (changed == current.draft) return
        // A new text is a new article to the server, so it needs its own key.
        save(changed.copy(savedAt = clock(), publishKey = null))
        _state.value = _state.value.copy(error = null)
    }

    private fun save(draft: ArticleDraft) {
        // The device keeps one draft, for the next new article; edits to a published one must not replace it.
        if (articleId == null) repository.saveDraft(draft)
        _state.value = _state.value.copy(draft = draft)
    }

    companion object {
        const val MIN_TITLE_LENGTH = 10
        const val MIN_BODY_WORDS = 50
        const val MAX_BODY_LENGTH = 50_000
        const val MAX_BODY_IMAGES = 20

        fun factory(
            repository: ArticleRepository,
            articleId: Long?,
        ): ViewModelProvider.Factory =
            viewModelFactory { initializer { ArticleEditorViewModel(repository, articleId) } }
    }
}
