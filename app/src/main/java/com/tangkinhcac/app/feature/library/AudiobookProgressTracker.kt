package com.tangkinhcac.app.feature.library

import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.tangkinhcac.app.data.model.BookProgress
import com.tangkinhcac.app.data.model.ProgressKind
import com.tangkinhcac.app.data.repository.ProgressRepository

@OptIn(UnstableApi::class)
internal class AudiobookProgressTracker(
    private val repository: ProgressRepository,
) : Player.Listener {
    private var startedMediaId: String? = null
    private var startedUserId: Long? = null

    override fun onEvents(
        player: Player,
        events: Player.Events,
    ) = save(player)

    fun save(player: Player) {
        val item = player.currentMediaItem
        if (item == null) {
            startedMediaId = null
            startedUserId = null
            return
        }
        val userId = item.mediaMetadata.extras?.getLong(AudiobookPlaybackService.PROGRESS_USER_ID) ?: return
        if (player.isPlaying) {
            startedMediaId = item.mediaId
            startedUserId = userId
        }
        // A failed preparation must not replace a valid checkpoint with position zero.
        if (startedMediaId != item.mediaId || startedUserId != userId) return
        val uri = item.mediaId.toUri()
        val bookId = uri.host ?: return
        val trackId = uri.lastPathSegment ?: return
        val index = player.currentMediaItemIndex
        val durations = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaMetadata.durationMs ?: 0L }
        val duration = durations.getOrNull(index)?.coerceAtLeast(0L) ?: return
        val completed = player.playbackState == Player.STATE_ENDED && !player.hasNextMediaItem()
        val position = if (completed) duration else player.currentPosition.coerceIn(0L, duration)
        val total = durations.sum()
        val fraction = if (total > 0) (durations.take(index).sum() + position).toDouble() / total else 0.0
        repository.save(
            BookProgress(
                userId = userId,
                bookId = bookId,
                kind = ProgressKind.LISTENING,
                title =
                    item.mediaMetadata.albumTitle
                        ?.toString()
                        .orEmpty(),
                chapterId = trackId,
                chapterTitle =
                    item.mediaMetadata.title
                        ?.toString()
                        .orEmpty(),
                chapterIndex = index,
                chapterCount = player.mediaItemCount,
                position = position,
                duration = duration,
                fraction = if (completed) 1f else fraction.toFloat().coerceIn(0f, 1f),
                completed = completed,
                updatedAt = System.currentTimeMillis(),
                speed = player.playbackParameters.speed,
                voice = uri.getQueryParameter(AudiobookPlaybackService.VOICE),
            ),
        )
    }
}
