package com.tangkinhcac.app.feature.community

import androidx.lifecycle.ViewModel
import com.tangkinhcac.app.data.model.CommunityBook
import com.tangkinhcac.app.data.model.CommunityImage
import com.tangkinhcac.app.data.model.CommunityPostInput
import com.tangkinhcac.app.data.model.CommunityTopic
import com.tangkinhcac.app.data.model.CommunityUpload
import com.tangkinhcac.app.data.repository.AuthRepository
import com.tangkinhcac.app.data.repository.CommunityError
import com.tangkinhcac.app.data.repository.CommunityRepository
import com.tangkinhcac.app.data.repository.CommunityResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CommunityComposerState(
    val authorName: String? = null,
    val body: String = "",
    val visibility: String = "public",
    val published: Boolean = false,
    val book: CommunityBook? = null,
    val topics: List<CommunityTopic> = emptyList(),
    val selectedTopics: Set<String> = emptySet(),
    val images: List<CommunityImage> = emptyList(),
    val books: List<CommunityBook> = emptyList(),
    val bookPage: Int = 0,
    val moreBooks: Boolean = false,
    val booksLoading: Boolean = false,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isUploading: Boolean = false,
    val isPreparingImage: Boolean = false,
    val error: CommunityResult.Failure? = null,
    val saved: Boolean = false,
    val loaded: Boolean = false,
)

class CommunityComposerViewModel(
    private val repository: CommunityRepository,
    private val postId: Long?,
    auth: AuthRepository? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(CommunityComposerState(loaded = postId == null))
    val state = _state.asStateFlow()
    private val uploadedIds = mutableSetOf<Long>()
    private val removedIds = mutableSetOf<Long>()
    private var booksQuery = ""
    private var bookGeneration = 0
    private var cleared = false
    private var retryAt = 0L

    init {
        auth?.getCurrentUser {
            if (!cleared && it is AuthRepository.CurrentUserResult.Success) {
                _state.value = _state.value.copy(authorName = it.user.fullName)
            }
        }
    }

    fun load() {
        if (_state.value.isLoading) return
        repository.topics {
            if (cleared) return@topics
            if (it is CommunityResult.Success) _state.value = _state.value.copy(topics = it.value) else fail(it)
        }
        if (postId == null || _state.value.loaded) return
        _state.value = _state.value.copy(isLoading = true)
        repository.post(postId) {
            if (cleared) return@post
            when (it) {
                is CommunityResult.Success ->
                    _state.value =
                        _state.value.copy(
                            body = it.value.body,
                            visibility = it.value.visibility,
                            published = it.value.status == "published",
                            book = it.value.book,
                            images = it.value.images,
                            selectedTopics =
                                it.value.topics
                                    .map { it.slug }
                                    .toSet(),
                            isLoading = false,
                            loaded = true,
                        )
                is CommunityResult.Failure -> fail(it)
            }
        }
    }

    fun body(text: String) {
        _state.value = _state.value.copy(body = text)
    }

    fun visibility(value: String) {
        _state.value = _state.value.copy(visibility = value)
    }

    fun book(book: CommunityBook?) {
        _state.value = _state.value.copy(book = book)
    }

    fun topic(slug: String) {
        val selected = _state.value.selectedTopics
        if (slug !in selected &&
            selected.size >= 3
        ) {
            fail(CommunityResult.Failure(CommunityError.VALIDATION))
            return
        }
        _state.value = _state.value.copy(selectedTopics = if (slug in selected) selected - slug else selected + slug)
    }

    fun searchBooks(
        query: String,
        more: Boolean = false,
    ) {
        if (more && (_state.value.booksLoading || !_state.value.moreBooks)) return
        if (!more) {
            booksQuery = query.trim()
            bookGeneration++
        }
        val request = bookGeneration
        val page = if (more) _state.value.bookPage + 1 else 1
        _state.value = _state.value.copy(booksLoading = true)
        repository.books(booksQuery, page) {
            if (cleared || request != bookGeneration) return@books
            when (it) {
                is CommunityResult.Success ->
                    _state.value =
                        _state.value.copy(
                            books =
                                ((if (more) _state.value.books else emptyList()) + it.value.items).distinctBy {
                                    it.id
                                },
                            bookPage = it.value.page,
                            moreBooks = it.value.page < it.value.lastPage,
                            booksLoading = false,
                        )
                is CommunityResult.Failure -> {
                    _state.value = _state.value.copy(booksLoading = false)
                    fail(it)
                }
            }
        }
    }

    fun upload(image: CommunityUpload) {
        if (_state.value.isUploading || _state.value.isSaving || !canWrite()) return
        if (_state.value.images.size >= 5) {
            fail(CommunityResult.Failure(CommunityError.VALIDATION))
            return
        }
        _state.value = _state.value.copy(isUploading = true, error = null)
        repository.upload(image) {
            if (it is CommunityResult.Success) uploadedIds.add(it.value.id)
            if (cleared) {
                if (it is CommunityResult.Success) {
                    repository.deleteImage(it.value.id) { }
                }
                return@upload
            }
            _state.value = _state.value.copy(isUploading = false)
            when (it) {
                is CommunityResult.Success -> _state.value = _state.value.copy(images = _state.value.images + it.value)
                is CommunityResult.Failure -> fail(it)
            }
        }
    }

    fun removeImage(id: Long) {
        if (_state.value.isSaving) return
        _state.value = _state.value.copy(images = _state.value.images.filterNot { it.id == id })
        if (uploadedIds.remove(id)) {
            repository.deleteImage(id) { }
        } else {
            removedIds.add(id)
        }
    }

    fun save(publish: Boolean) {
        val current = _state.value
        if (!current.loaded ||
            current.isSaving ||
            current.isUploading ||
            current.isPreparingImage ||
            !canWrite()
        ) {
            return
        }
        val status = if (publish || current.published) "published" else "draft"
        val input =
            CommunityPostInput(
                status,
                current.visibility,
                current.body.trim(),
                current.book?.id,
                current.selectedTopics.toList(),
                current.images.map { it.id },
            )
        if (input.body.length > 5000 || (status == "published" && input.body.isBlank() && input.imageIds.isEmpty())) {
            fail(CommunityResult.Failure(CommunityError.VALIDATION, setOf("body")))
            return
        }
        _state.value = current.copy(isSaving = true, error = null)
        repository.savePost(postId, input) {
            // A response can arrive after leaving the editor; never delete successfully attached images.
            if (it is CommunityResult.Success) {
                uploadedIds.clear()
                removedIds.forEach { id -> repository.deleteImage(id) { } }
                removedIds.clear()
            }
            if (cleared) return@savePost
            _state.value = _state.value.copy(isSaving = false)
            if (it is CommunityResult.Success) _state.value = _state.value.copy(saved = true) else fail(it)
        }
    }

    fun imageError() {
        fail(CommunityResult.Failure(CommunityError.VALIDATION, setOf("image")))
    }

    fun preparingImage(value: Boolean) {
        _state.value = _state.value.copy(isPreparingImage = value)
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    private fun canWrite() = System.currentTimeMillis() >= retryAt

    private fun fail(result: CommunityResult<*>) {
        if (result !is CommunityResult.Failure) return
        if (result.reason ==
            CommunityError.RATE_LIMIT
        ) {
            retryAt = System.currentTimeMillis() + result.retryAfterSeconds * 1000
        }
        _state.value = _state.value.copy(error = result, isLoading = false)
    }

    override fun onCleared() {
        cleared = true
        if (!_state.value.isSaving) {
            uploadedIds.forEach { repository.deleteImage(it) { } }
        }
    }
}
