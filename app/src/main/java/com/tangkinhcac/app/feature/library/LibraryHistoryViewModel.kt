package com.tangkinhcac.app.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tangkinhcac.app.data.model.BookProgress
import com.tangkinhcac.app.data.model.ProgressKind
import com.tangkinhcac.app.data.repository.ProgressRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class LibraryHistoryState(
    val kind: ProgressKind = ProgressKind.LISTENING,
    val entries: List<BookProgress> = emptyList(),
    val isLoading: Boolean = false,
    val hasError: Boolean = false,
    val hasSaveError: Boolean = false,
    val hasMore: Boolean = false,
)

class LibraryHistoryViewModel(
    private val repository: ProgressRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(LibraryHistoryState())
    val state = _state.asStateFlow()
    private var observation: Job? = null
    private var limit = PAGE_SIZE

    fun select(kind: ProgressKind) {
        if (state.value.kind == kind && observation?.isActive == true) return
        limit = PAGE_SIZE
        _state.value = LibraryHistoryState(kind = kind)
        refresh()
    }

    fun more() {
        if (state.value.isLoading || !state.value.hasMore) return
        limit += PAGE_SIZE
        refresh()
    }

    fun refresh() {
        observation?.cancel()
        _state.value = state.value.copy(isLoading = true, hasError = false)
        val kind = state.value.kind
        observation =
            viewModelScope.launch {
                try {
                    val userId = repository.accountId()
                    repository
                        .observe(userId, kind, limit + 1)
                        .combine(repository.hasSaveError) { entries, saveError ->
                            LibraryHistoryState(
                                kind = kind,
                                entries = entries.take(limit),
                                hasMore = entries.size > limit,
                                hasSaveError = saveError,
                            )
                        }.collect { _state.value = it }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    _state.value = state.value.copy(isLoading = false, hasError = true)
                }
            }
    }

    companion object {
        private const val PAGE_SIZE = 20
    }
}
