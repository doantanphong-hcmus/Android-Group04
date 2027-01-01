package com.tangkinhcac.app.feature.library

import com.tangkinhcac.app.data.model.BookProgress
import com.tangkinhcac.app.data.model.ProgressKind
import com.tangkinhcac.app.data.repository.AudioTrack
import com.tangkinhcac.app.data.repository.ReaderChapter
import org.junit.Assert.assertEquals
import org.junit.Test

class BookProgressPositionsTest {
    private val chapters =
        listOf(ReaderChapter("One", "a".repeat(100), "one"), ReaderChapter("Two", "b".repeat(300), "two"))
    private val saved =
        BookProgress(1, "book", ProgressKind.READING, "Book", "two", "Two", 1, 2, 150, 300, 0.625f, false, 1)
    private val tracks =
        listOf(AudioTrack(10, "One", 100, "audio/mpeg", 1), AudioTrack(20, "Two", 200, "audio/mpeg", 2))

    @Test
    fun `reading uses chapter identity after chapters are reordered`() {
        assertEquals(ReadingPosition(0, 150), readingPosition(chapters.reversed(), saved))
    }

    @Test
    fun `reading clamps offsets when content becomes shorter`() {
        assertEquals(ReadingPosition(1, 300), readingPosition(chapters, saved.copy(position = 900)))
        assertEquals(ReadingPosition(1, 0), readingPosition(chapters, saved.copy(position = -1)))
    }

    @Test
    fun `missing chapters restart safely instead of selecting an unrelated chapter`() {
        assertEquals(ReadingPosition(), readingPosition(chapters, saved.copy(chapterId = "removed")))
        assertEquals(ReadingPosition(), readingPosition(chapters, null))
    }

    @Test
    fun `completion only restores on the current last chapter`() {
        assertEquals(ReadingPosition(1, 150, true), readingPosition(chapters, saved.copy(completed = true)))
        assertEquals(ReadingPosition(0, 150), readingPosition(chapters.reversed(), saved.copy(completed = true)))
    }

    @Test
    fun `reading fraction accounts for different chapter lengths`() {
        assertEquals(0.625f, readingFraction(chapters, 1, 150), 0.0001f)
        assertEquals(1f, readingFraction(chapters, 1, 900), 0.0001f)
        assertEquals(0f, readingFraction(listOf(ReaderChapter("Empty", "", "empty")), 0, 0), 0f)
    }

    @Test
    fun `listening resumes the track by id and keeps the timestamp`() {
        val audio = saved.copy(kind = ProgressKind.LISTENING, chapterId = "20", position = 125000)
        assertEquals(1 to 125000L, listeningPosition(tracks, audio))
        assertEquals(0 to 125000L, listeningPosition(tracks.reversed(), audio))
    }

    @Test
    fun `listening clamps beyond the end and restarts completed or missing tracks`() {
        val audio = saved.copy(kind = ProgressKind.LISTENING, chapterId = "20", position = 999999)
        assertEquals(1 to 199999L, listeningPosition(tracks, audio))
        assertEquals(0 to 0L, listeningPosition(tracks, audio.copy(completed = true)))
        assertEquals(0 to 0L, listeningPosition(tracks, audio.copy(chapterId = "removed")))
        assertEquals(0 to 0L, listeningPosition(tracks, null))
    }

    @Test
    fun `switching voice resumes the same part by sort order, clamped to its length`() {
        val otherVoice =
            listOf(AudioTrack(31, "Một", 90, "audio/mpeg", 1), AudioTrack(32, "Hai", 60, "audio/mpeg", 2))
        assertEquals(1 to 42_000L, voiceSwitchPosition(otherVoice, 2, 42_000L))
        assertEquals(1 to 59_999L, voiceSwitchPosition(otherVoice, 2, 150_000L))
        assertEquals(0 to 0L, voiceSwitchPosition(otherVoice, 7, 42_000L))
        assertEquals(0 to 0L, voiceSwitchPosition(otherVoice, null, 42_000L))
    }
}
