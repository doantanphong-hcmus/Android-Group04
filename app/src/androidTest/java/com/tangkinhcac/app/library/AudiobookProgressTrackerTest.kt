package com.tangkinhcac.app.library

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.tangkinhcac.app.data.model.BookProgress
import com.tangkinhcac.app.data.model.ProgressKind
import com.tangkinhcac.app.data.repository.ProgressRepository
import com.tangkinhcac.app.feature.library.AudiobookPlaybackService
import com.tangkinhcac.app.feature.library.AudiobookProgressTracker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

@OptIn(UnstableApi::class)
class AudiobookProgressTrackerTest {
    @Test
    fun playbackCheckpointsSurviveStopAndClearWithoutRecordingFailedStarts() {
        val saved = mutableListOf<BookProgress>()
        val repository =
            object : ProgressRepository {
                override val hasSaveError = MutableStateFlow(false)

                override suspend fun accountId() = 1L

                override suspend fun get(
                    userId: Long,
                    bookId: String,
                    kind: ProgressKind,
                ): BookProgress? = null

                override fun observe(
                    userId: Long,
                    kind: ProgressKind,
                    limit: Int,
                ) = flowOf(emptyList<BookProgress>())

                override fun save(progress: BookProgress) {
                    saved.add(progress)
                }
            }
        val items =
            listOf(10L, 20L).map { id ->
                MediaItem
                    .Builder()
                    .setMediaId(AudiobookPlaybackService.mediaId("book", id))
                    .setMediaMetadata(
                        MediaMetadata
                            .Builder()
                            .setAlbumTitle("Book")
                            .setTitle("Part $id")
                            .setDurationMs(
                                100000,
                            ).setExtras(Bundle().apply { putLong(AudiobookPlaybackService.PROGRESS_USER_ID, 1L) })
                            .build(),
                    ).build()
            }
        var playing = false
        var index = 0
        var position = 0L
        var state = Player.STATE_BUFFERING
        var cleared = false
        val player =
            Proxy.newProxyInstance(
                Player::class.java.classLoader,
                arrayOf(Player::class.java),
            ) { _, method, arguments ->
                when (method.name) {
                    "getCurrentMediaItem" -> if (cleared) null else items[index]
                    "isPlaying" -> playing
                    "getCurrentMediaItemIndex" -> index
                    "getMediaItemCount" -> items.size
                    "getMediaItemAt" -> items[arguments[0] as Int]
                    "getPlaybackState" -> state
                    "hasNextMediaItem" -> index < items.lastIndex
                    "getCurrentPosition" -> position
                    "getPlaybackParameters" -> PlaybackParameters(1.5f)
                    else -> error("Unexpected player method: ${method.name}")
                }
            } as Player
        val tracker = AudiobookProgressTracker(repository)
        tracker.save(player)
        assertTrue(saved.isEmpty())
        state = Player.STATE_READY
        playing = true
        position = 42500
        tracker.save(player)
        assertEquals(42500L, saved.last().position)
        assertEquals(1L, saved.last().userId)
        playing = false
        state = Player.STATE_IDLE
        position = 44500
        tracker.save(player)
        cleared = true
        tracker.save(player)
        assertEquals(44500L, saved.last().position)
        cleared = false
        index = 1
        position = 0
        state = Player.STATE_READY
        tracker.save(player)
        assertEquals("10", saved.last().chapterId)
        playing = true
        tracker.save(player)
        playing = false
        state = Player.STATE_ENDED
        tracker.save(player)
        assertTrue(saved.last().completed)
        assertEquals(1f, saved.last().fraction)
        assertEquals(1.5f, saved.last().speed)
    }
}
