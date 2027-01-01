package com.tangkinhcac.app.feature.library

import com.tangkinhcac.app.data.model.BookProgress
import com.tangkinhcac.app.data.repository.AudioTrack
import com.tangkinhcac.app.data.repository.ReaderChapter

internal data class ReadingPosition(
    val chapter: Int = 0,
    val offset: Int = 0,
    val completed: Boolean = false,
)

internal fun readingPosition(
    chapters: List<ReaderChapter>,
    progress: BookProgress?,
): ReadingPosition {
    if (progress == null) return ReadingPosition()
    val index = chapters.indexOfFirst { it.id == progress.chapterId }
    if (index < 0) return ReadingPosition()
    return ReadingPosition(
        index,
        progress.position.coerceIn(0L, chapters[index].text.length.toLong()).toInt(),
        progress.completed && index == chapters.lastIndex,
    )
}

internal fun readingFraction(
    chapters: List<ReaderChapter>,
    chapter: Int,
    offset: Int,
): Float {
    val total = chapters.sumOf { it.text.length.toLong() }
    if (total == 0L) return 0f
    val before = chapters.take(chapter).sumOf { it.text.length.toLong() }
    return ((before + offset.coerceIn(0, chapters[chapter].text.length)).toDouble() / total).toFloat()
}

internal fun listeningPosition(
    tracks: List<AudioTrack>,
    progress: BookProgress?,
): Pair<Int, Long> {
    if (progress == null || progress.completed) return 0 to 0L
    val index = tracks.indexOfFirst { it.id.toString() == progress.chapterId }
    if (index < 0) return 0 to 0L
    return index to progress.position.coerceIn(0L, (tracks[index].durationSeconds * 1000 - 1).coerceAtLeast(0L))
}

/** The part with the same sort order in another voice; durations differ, so the position is approximate. */
internal fun voiceSwitchPosition(
    tracks: List<AudioTrack>,
    sortOrder: Int?,
    positionMs: Long,
): Pair<Int, Long> {
    val index = tracks.indexOfFirst { it.sortOrder == sortOrder }
    if (index < 0) return 0 to 0L
    return index to positionMs.coerceIn(0L, (tracks[index].durationSeconds * 1000 - 1).coerceAtLeast(0L))
}
