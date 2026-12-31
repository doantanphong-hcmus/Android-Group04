package com.tangkinhcac.app.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tangkinhcac.app.data.model.ReadingNote
import com.tangkinhcac.app.data.repository.ReadingNoteRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class NoteEditorState { EDITING, SAVING, SAVED, DELETED, ERROR }

class ReadingNoteEditorViewModel(
    private val repository: ReadingNoteRepository,
    private val note: ReadingNote,
) : ViewModel() {
    private val _state = MutableStateFlow(NoteEditorState.EDITING)
    val state = _state.asStateFlow()

    fun save(text: String) = change(false, text)

    fun delete() = change(true, "")

    private fun change(
        delete: Boolean,
        text: String,
    ) {
        if (state.value in setOf(NoteEditorState.SAVING, NoteEditorState.SAVED, NoteEditorState.DELETED)) return
        _state.value = NoteEditorState.SAVING
        viewModelScope.launch {
            try {
                if (delete) {
                    repository.delete(note.userId, note.id)
                } else {
                    repository.save(note.copy(note = text.trim(), updatedAt = System.currentTimeMillis()))
                }
                _state.value = if (delete) NoteEditorState.DELETED else NoteEditorState.SAVED
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _state.value = NoteEditorState.ERROR
            }
        }
    }
}
