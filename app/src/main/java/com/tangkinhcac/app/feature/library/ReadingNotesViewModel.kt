package com.tangkinhcac.app.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tangkinhcac.app.data.model.ReadingNote
import com.tangkinhcac.app.data.repository.ReadingNoteRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ReadingNotesState(
    val entries: List<ReadingNote> = emptyList(),
    val isLoading: Boolean = false,
    val hasError: Boolean = false,
    val hasMore: Boolean = false,
)

class ReadingNotesViewModel(
    private val repository: ReadingNoteRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ReadingNotesState())
    val state = _state.asStateFlow()
    private var observation: Job? = null
    private var limit = 20

    fun refresh() {
        observation?.cancel()
        _state.value = ReadingNotesState(isLoading = true)
        observation =
            viewModelScope.launch {
                try {
                    val userId = repository.accountId()
                    repository.observe(userId, limit + 1).collect {
                        _state.value = ReadingNotesState(entries = it.take(limit), hasMore = it.size > limit)
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    _state.value = ReadingNotesState(hasError = true)
                }
            }
    }

    fun more() {
        if (state.value.isLoading || !state.value.hasMore) return
        limit += 20
        refresh()
    }
}
