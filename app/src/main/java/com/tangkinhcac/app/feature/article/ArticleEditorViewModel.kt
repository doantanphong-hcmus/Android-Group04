package com.tangkinhcac.app.feature.article

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tangkinhcac.app.data.model.ArticleDraft
import com.tangkinhcac.app.data.repository.ArticleRepository
import com.tangkinhcac.app.data.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class ArticleEditorUiState(
    val draft: ArticleDraft = ArticleDraft(),
    val error: Error? = null,
    val publishedId: String? = null,
) {
    enum class Error { TITLE_TOO_SHORT, BODY_TOO_SHORT, IMAGE }
}

internal class ArticleEditorViewModel(
    private val repository: ArticleRepository,
    authRepository: AuthRepository?,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val _state = MutableStateFlow(ArticleEditorUiState(repository.draft()))
    val state: StateFlow<ArticleEditorUiState> = _state.asStateFlow()
    private var author: String? = null

    init {
        authRepository?.getCurrentUser { result ->
            author = (result as? AuthRepository.CurrentUserResult.Success)?.user?.fullName?.takeIf(String::isNotBlank)
        }
    }

    fun title(value: String) = edit { it.copy(title = value) }

    fun subtitle(value: String) = edit { it.copy(subtitle = value) }

    fun body(value: String) = edit { it.copy(body = value) }

    fun cover(file: String?) = edit { it.copy(coverFile = file) }

    fun imageFailed() {
        _state.value = _state.value.copy(error = ArticleEditorUiState.Error.IMAGE)
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    fun discard() {
        repository.saveDraft(ArticleDraft())
        _state.value = ArticleEditorUiState()
    }

    fun publish(fallbackAuthor: String) {
        val draft = _state.value.draft
        val error =
            when {
                draft.title.trim().length < MIN_TITLE_LENGTH -> ArticleEditorUiState.Error.TITLE_TOO_SHORT
                ArticleMarkup.wordCount(ArticleMarkup.parse(draft.body)) < MIN_BODY_WORDS ->
                    ArticleEditorUiState.Error.BODY_TOO_SHORT
                else -> null
            }
        if (error != null || _state.value.publishedId != null) {
            _state.value = _state.value.copy(error = error)
            return
        }
        val article = repository.publish(draft, author ?: fallbackAuthor)
        _state.value = ArticleEditorUiState(publishedId = article.id)
    }

    private fun edit(change: (ArticleDraft) -> ArticleDraft) {
        if (_state.value.publishedId != null) return
        val draft = change(_state.value.draft).copy(savedAt = clock())
        if (draft.copy(savedAt = 0) == _state.value.draft.copy(savedAt = 0)) return
        repository.saveDraft(draft)
        _state.value = _state.value.copy(draft = draft, error = null)
    }

    companion object {
        const val MIN_TITLE_LENGTH = 10
        const val MIN_BODY_WORDS = 50

        fun factory(
            repository: ArticleRepository,
            authRepository: AuthRepository,
        ): ViewModelProvider.Factory =
            viewModelFactory { initializer { ArticleEditorViewModel(repository, authRepository) } }
    }
}
