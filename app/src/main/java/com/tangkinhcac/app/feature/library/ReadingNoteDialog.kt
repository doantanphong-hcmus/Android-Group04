package com.tangkinhcac.app.feature.library

import android.app.Dialog
import android.os.Bundle
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import com.tangkinhcac.app.data.model.ReadingNote
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class ReadingNoteDialog : DialogFragment() {
    private var stateObservation: Job? = null
    private val note by lazy {
        requireArguments().let {
            ReadingNote(
                it.getLong("user"),
                it.getString("id").orEmpty(),
                it.getString("book").orEmpty(),
                it.getString("title").orEmpty(),
                it.getString("chapter").orEmpty(),
                it.getString("chapter_title").orEmpty(),
                it.getInt("index"),
                it.getInt("offset"),
                it.getString("quote").orEmpty(),
                it.getString("note").orEmpty(),
                it.getLong("updated"),
            )
        }
    }
    private val viewModel: ReadingNoteEditorViewModel by viewModels {
        viewModelFactory {
            initializer {
                ReadingNoteEditorViewModel(
                    (requireActivity().application as TangKinhCacApplication).readingNoteRepository,
                    note,
                )
            }
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val content = layoutInflater.inflate(R.layout.dialog_reading_note, null)
        content.findViewById<TextView>(R.id.reading_note_source).text = note.chapterTitle
        content.findViewById<TextView>(R.id.reading_note_quote).text = note.quote
        content.findViewById<EditText>(R.id.reading_note_input).setText(note.note)
        val builder =
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.reading_note_title)
                .setBackground(
                    android.graphics.drawable.GradientDrawable().apply {
                        setColor(ContextCompat.getColor(requireContext(), R.color.profile_surface))
                        cornerRadius = 24 * resources.displayMetrics.density
                    },
                ).setView(content)
                .setNegativeButton(R.string.reading_note_cancel, null)
                .setPositiveButton(R.string.reading_note_save, null)
        if (requireArguments().getBoolean("existing")) builder.setNeutralButton(R.string.reading_note_delete, null)
        return builder.create()
    }

    override fun onStart() {
        super.onStart()
        val alert = dialog as? AlertDialog ?: return
        val input = alert.findViewById<EditText>(R.id.reading_note_input) ?: return
        listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL).forEach {
            alert.getButton(it)?.setTextColor(ContextCompat.getColor(requireContext(), R.color.profile_accent))
        }
        alert.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { viewModel.save(input.text.toString()) }
        alert.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.reading_note_delete_question)
                .setNegativeButton(R.string.reading_note_cancel, null)
                .setPositiveButton(R.string.reading_note_delete) { _, _ -> viewModel.delete() }
                .show()
        }
        stateObservation?.cancel()
        stateObservation =
            lifecycleScope.launch {
                viewModel.state.collect { state ->
                    val saving = state == NoteEditorState.SAVING
                    isCancelable = !saving
                    input.isEnabled = !saving
                    listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)
                        .forEach { alert.getButton(it)?.isEnabled = !saving }
                    if (state == NoteEditorState.SAVED || state == NoteEditorState.DELETED) {
                        Toast
                            .makeText(
                                requireContext(),
                                if (state ==
                                    NoteEditorState.SAVED
                                ) {
                                    R.string.reading_note_saved
                                } else {
                                    R.string.reading_note_deleted
                                },
                                Toast.LENGTH_SHORT,
                            ).show()
                        dismiss()
                    } else if (state == NoteEditorState.ERROR) {
                        input.error = getString(R.string.reading_note_error)
                    }
                }
            }
    }

    override fun onStop() {
        stateObservation?.cancel()
        super.onStop()
    }

    companion object {
        const val TAG = "reading_note_editor"

        fun newInstance(
            note: ReadingNote,
            existing: Boolean = false,
        ) = ReadingNoteDialog().apply {
            arguments =
                Bundle().apply {
                    putLong("user", note.userId)
                    putString("id", note.id)
                    putString("book", note.bookId)
                    putString("title", note.bookTitle)
                    putString("chapter", note.chapterId)
                    putString("chapter_title", note.chapterTitle)
                    putInt("index", note.chapterIndex)
                    putInt("offset", note.startOffset)
                    putString("quote", note.quote)
                    putString("note", note.note)
                    putLong("updated", note.updatedAt)
                    putBoolean("existing", existing)
                }
        }
    }
}
