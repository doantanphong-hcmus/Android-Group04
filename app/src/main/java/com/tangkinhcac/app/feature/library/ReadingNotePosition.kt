package com.tangkinhcac.app.feature.library

import com.tangkinhcac.app.data.model.ReadingNote
import com.tangkinhcac.app.data.repository.ReaderChapter
import kotlin.math.abs

internal fun readingNotePosition(
    chapters: List<ReaderChapter>,
    note: ReadingNote,
): ReadingPosition? {
    if (note.quote.isBlank()) return null
    val index =
        if (note.chapterId.isNotBlank()) {
            chapters.indexOfFirst { it.id == note.chapterId }
        } else {
            note.chapterIndex
        }
    val chapter = chapters.getOrNull(index) ?: return null
    if (note.startOffset >= 0 && chapter.text.startsWith(note.quote, note.startOffset)) {
        return ReadingPosition(index, note.startOffset)
    }
    var offset = chapter.text.indexOf(note.quote)
    var closest = -1
    while (offset >= 0) {
        if (closest < 0 || abs(offset.toLong() - note.startOffset) < abs(closest.toLong() - note.startOffset)) {
            closest = offset
        }
        offset = chapter.text.indexOf(note.quote, offset + 1)
    }
    return closest.takeIf { it >= 0 }?.let { ReadingPosition(index, it) }
}
