package com.tangkinhcac.app.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tangkinhcac.app.data.repository.AudioTrack
import com.tangkinhcac.app.data.repository.AudiobookRepository
import com.tangkinhcac.app.data.repository.ReaderFailure
import com.tangkinhcac.app.data.repository.ReaderLoadException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AudiobookLoadState {
    data object Idle : AudiobookLoadState

    data object Loading : AudiobookLoadState

    data class Ready(
        val tracks: List<AudioTrack>,
    ) : AudiobookLoadState

    data class Error(
        val reason: ReaderFailure,
    ) : AudiobookLoadState
}

class AudiobookViewModel(
    private val repository: AudiobookRepository,
    private val bookId: String,
) : ViewModel() {
    private val _state = MutableStateFlow<AudiobookLoadState>(AudiobookLoadState.Idle)
    val state = _state.asStateFlow()

    fun load() {
        if (_state.value == AudiobookLoadState.Loading) return
        _state.value = AudiobookLoadState.Loading
        viewModelScope.launch {
            _state.value =
                try {
                    AudiobookLoadState.Ready(repository.tracks(bookId))
                } catch (error: CancellationException) {
                    throw error
                } catch (error: ReaderLoadException) {
                    AudiobookLoadState.Error(error.reason)
                } catch (error: Exception) {
                    AudiobookLoadState.Error(ReaderFailure.SERVER)
                }
        }
    }

    companion object {
        fun factory(
            repository: AudiobookRepository,
            bookId: String,
        ): ViewModelProvider.Factory = viewModelFactory { initializer { AudiobookViewModel(repository, bookId) } }
    }
}
