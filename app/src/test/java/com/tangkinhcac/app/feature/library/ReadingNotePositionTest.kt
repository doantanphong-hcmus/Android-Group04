package com.tangkinhcac.app.feature.library

import com.tangkinhcac.app.data.model.ReadingNote
import com.tangkinhcac.app.data.repository.ReaderChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadingNotePositionTest {
    private val note = ReadingNote(1, "note", "book", "Book", "chapter", "Chapter", 0, 6, "quote", "", 1)

    @Test fun `opens the stored quote by chapter id even when chapters reorder`() {
        val chapters = listOf(ReaderChapter("New", "text", "new"), ReaderChapter("Chapter", "hello quote", "chapter"))
        assertEquals(ReadingPosition(1, 6), readingNotePosition(chapters, note))
    }

    @Test fun `a changed chapter relocates to the nearest matching quote`() {
        val chapters = listOf(ReaderChapter("Chapter", "quote hello quote", "chapter"))
        assertEquals(ReadingPosition(0, 12), readingNotePosition(chapters, note.copy(startOffset = 10)))
    }

    @Test fun `missing passage or chapter does not silently open an unrelated position`() {
        assertNull(readingNotePosition(listOf(ReaderChapter("Chapter", "changed text", "chapter")), note))
        assertNull(readingNotePosition(listOf(ReaderChapter("Other", "hello quote", "other")), note))
    }

    @Test fun `selection offsets preserve UTF16 positions including surrogate pairs`() {
        val chapters = listOf(ReaderChapter("Chapter", "\uD83D\uDCDA quote", "chapter"))
        assertEquals(ReadingPosition(0, 3), readingNotePosition(chapters, note.copy(startOffset = 3)))
    }
}
