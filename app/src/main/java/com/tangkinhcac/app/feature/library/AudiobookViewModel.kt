package com.tangkinhcac.app.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tangkinhcac.app.data.model.BookProgress
import com.tangkinhcac.app.data.model.ProgressKind
import com.tangkinhcac.app.data.repository.AudioTrack
import com.tangkinhcac.app.data.repository.AudiobookRepository
import com.tangkinhcac.app.data.repository.AudiobookVoice
import com.tangkinhcac.app.data.repository.ProgressRepository
import com.tangkinhcac.app.data.repository.ReaderFailure
import com.tangkinhcac.app.data.repository.ReaderLoadException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AudiobookLoadState {
    data object Idle : AudiobookLoadState

    data object Loading : AudiobookLoadState

    data class Ready(
        val tracks: List<AudioTrack>,
        val userId: Long,
        val progress: BookProgress?,
        val voices: List<AudiobookVoice>,
        /** Voice of [tracks]; null for a human recording. */
        val voice: String?,
    ) : AudiobookLoadState

    data class Error(
        val reason: ReaderFailure,
    ) : AudiobookLoadState
}

class AudiobookViewModel(
    private val repository: AudiobookRepository,
    private val bookId: String,
    private val progressRepository: ProgressRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<AudiobookLoadState>(AudiobookLoadState.Idle)
    val state = _state.asStateFlow()
    private var requestedVoice: String? = null
    private var job: Job? = null

    /** [voice] null keeps the last choice, then the saved voice, then the book's default. */
    fun load(voice: String? = null) {
        // A new voice replaces the load in flight, so the last saved choice wins.
        if (_state.value == AudiobookLoadState.Loading && voice == null) return
        if (voice != null) requestedVoice = voice
        _state.value = AudiobookLoadState.Loading
        job?.cancel()
        job =
            viewModelScope.launch {
                _state.value =
                    try {
                        val userId = progressRepository.accountId()
                        val saved = progressRepository.get(userId, bookId, ProgressKind.LISTENING)
                        val voices = repository.voices(bookId)
                        val chosen =
                            (requestedVoice ?: saved?.voice)?.takeIf { wanted -> voices.any { it.voice == wanted } }
                                ?: voices.firstOrNull()?.voice
                        AudiobookLoadState.Ready(repository.tracks(bookId, chosen), userId, saved, voices, chosen)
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
            progressRepository: ProgressRepository,
        ): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { AudiobookViewModel(repository, bookId, progressRepository) }
            }
    }
}

/** Region and gender are picked separately; keep the other half when the book has that pair. */
internal fun pickVoice(
    voices: List<AudiobookVoice>,
    current: AudiobookVoice,
    region: String = current.region,
    gender: String = current.gender,
): AudiobookVoice? =
    voices.firstOrNull { it.region == region && it.gender == gender } ?: voices.firstOrNull { it.region == region }
