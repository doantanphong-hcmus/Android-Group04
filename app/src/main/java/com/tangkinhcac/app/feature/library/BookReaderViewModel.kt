package com.tangkinhcac.app.feature.library

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tangkinhcac.app.data.model.BookProgress
import com.tangkinhcac.app.data.model.ProgressKind
import com.tangkinhcac.app.data.model.ReadingNote
import com.tangkinhcac.app.data.repository.BookReaderRepository
import com.tangkinhcac.app.data.repository.ProgressRepository
import com.tangkinhcac.app.data.repository.ReaderChapter
import com.tangkinhcac.app.data.repository.ReaderFailure
import com.tangkinhcac.app.data.repository.ReaderLoadException
import com.tangkinhcac.app.data.repository.ReadingNoteRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ReaderState {
    data object Loading : ReaderState

    data class Ready(
        val chapters: List<ReaderChapter>,
        val userId: Long,
        val progress: BookProgress?,
        val note: ReadingNote?,
    ) : ReaderState

    data class Error(
        val reason: ReaderFailure,
    ) : ReaderState
}

class BookReaderViewModel(
    private val repository: BookReaderRepository,
    private val bookId: String,
    private val progressRepository: ProgressRepository,
    private val bookTitle: String,
    private val restart: Boolean,
    private val notes: ReadingNoteRepository,
    private val noteId: String?,
) : ViewModel() {
    private val _state = MutableStateFlow<ReaderState>(ReaderState.Error(ReaderFailure.SERVER))
    val state = _state.asStateFlow()
    val hasSaveError = progressRepository.hasSaveError

    init {
        retry()
    }

    fun retry() {
        if (_state.value == ReaderState.Loading) return
        _state.value = ReaderState.Loading
        viewModelScope.launch {
            _state.value =
                try {
                    val userId = progressRepository.accountId()
                    val saved = if (restart) null else progressRepository.get(userId, bookId, ProgressKind.READING)
                    val note = noteId?.let { notes.get(userId, it) }?.takeIf { it.bookId == bookId }
                    ReaderState.Ready(repository.load(bookId), userId, saved, note)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: ReaderLoadException) {
                    if (error.reason == ReaderFailure.INVALID_FILE) {
                        Log.e("BookReader", "Cannot read EPUB for book=$bookId", error)
                    }
                    ReaderState.Error(error.reason)
                } catch (error: java.io.IOException) {
                    ReaderState.Error(ReaderFailure.NETWORK)
                } catch (error: Exception) {
                    ReaderState.Error(ReaderFailure.SERVER)
                }
        }
    }

    fun save(
        chapter: Int,
        offset: Int,
        completed: Boolean,
    ) {
        val ready = _state.value as? ReaderState.Ready ?: return
        val content = ready.chapters.getOrNull(chapter) ?: return
        val progress =
            BookProgress(
                userId = ready.userId,
                bookId = bookId,
                kind = ProgressKind.READING,
                title = bookTitle,
                chapterId = content.id,
                chapterTitle = content.title,
                chapterIndex = chapter,
                chapterCount = ready.chapters.size,
                position = offset.coerceIn(0, content.text.length).toLong(),
                duration = content.text.length.toLong(),
                fraction = if (completed) 1f else readingFraction(ready.chapters, chapter, offset),
                completed = completed,
                updatedAt = System.currentTimeMillis(),
            )
        progressRepository.save(progress)
        _state.value = ready.copy(progress = progress)
    }

    companion object {
        fun factory(
            repository: BookReaderRepository,
            bookId: String,
            progressRepository: ProgressRepository,
            bookTitle: String,
            restart: Boolean,
            notes: ReadingNoteRepository,
            noteId: String?,
        ): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    BookReaderViewModel(repository, bookId, progressRepository, bookTitle, restart, notes, noteId)
                }
            }
    }
}
