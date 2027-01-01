package com.tangkinhcac.app.feature.library

import android.content.ComponentName
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.tangkinhcac.app.TangKinhCacApplication
import java.io.IOException

@OptIn(UnstableApi::class)
class AudiobookPlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var progressTracker: AudiobookProgressTracker? = null
    private val progressHandler = Handler(Looper.getMainLooper())
    private val checkpoint =
        object : Runnable {
            override fun run() {
                session?.player?.let { player -> if (player.isPlaying) progressTracker?.save(player) }
                progressHandler.postDelayed(this, 5000L)
            }
        }

    override fun onCreate() {
        super.onCreate()
        val repository = (application as TangKinhCacApplication).audiobookRepository
        // Media items carry only audiobook://<book>/<track>; the signed URL is resolved per request,
        // so seeks and track changes after the ~5 minute expiry fetch a fresh signature first.
        val dataSource =
            ResolvingDataSource.Factory(DefaultHttpDataSource.Factory()) { spec ->
                val uri = spec.uri
                val trackId = uri.lastPathSegment?.toLongOrNull()
                if (uri.scheme != SCHEME || trackId == null) throw IOException("Unsupported audiobook URI")
                spec.withUri(repository.streamUrl(uri.host.orEmpty(), uri.getQueryParameter(VOICE), trackId).toUri())
            }
        val player =
            ExoPlayer
                .Builder(this)
                .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    true,
                ).setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .setSeekBackIncrementMs(SEEK_INCREMENT_MS)
                .setSeekForwardIncrementMs(SEEK_INCREMENT_MS)
                .build()
        progressTracker =
            AudiobookProgressTracker((application as TangKinhCacApplication).progressRepository).also {
                player.addListener(it)
            }
        progressHandler.postDelayed(checkpoint, 5000L)
        player.addListener(
            object : Player.Listener {
                private var refreshed = false

                override fun onPlaybackStateChanged(playbackState: Int) {
                    // Stop and clear can share onEvents; save before the queue loses its current item.
                    progressTracker?.save(player)
                    if (playbackState == Player.STATE_READY) refreshed = false
                }

                override fun onPlayerError(error: PlaybackException) {
                    // INVALID_MEDIA_SIGNATURE: drop cached signatures and resume at the same position once.
                    val code = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
                    if (code == 403 && !refreshed) {
                        refreshed = true
                        repository.forgetStreamUrls()
                        player.prepare()
                    }
                }
            },
        )
        session =
            MediaSession
                .Builder(this, player)
                .setCallback(
                    object : MediaSession.Callback {
                        // Rebuild the URI from the media id so items work whether or not the
                        // controller's local configuration crosses the session boundary.
                        override fun onAddMediaItems(
                            mediaSession: MediaSession,
                            controller: MediaSession.ControllerInfo,
                            mediaItems: MutableList<MediaItem>,
                        ): ListenableFuture<MutableList<MediaItem>> =
                            Futures.immediateFuture(
                                mediaItems.mapTo(mutableListOf()) { it.buildUpon().setUri(it.mediaId).build() },
                            )
                    },
                ).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        progressHandler.removeCallbacks(checkpoint)
        session?.run {
            progressTracker?.save(player)
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    companion object {
        private const val SCHEME = "audiobook"
        private const val SEEK_INCREMENT_MS = 15_000L
        internal const val PROGRESS_USER_ID = "progress_user_id"
        internal const val VOICE = "voice"

        fun mediaId(
            bookSlug: String,
            voice: String?,
            trackId: Long,
        ) = "$SCHEME://$bookSlug/$trackId" + voice?.let { "?$VOICE=$it" }.orEmpty()

        fun playingVoice(player: Player): String? =
            player.currentMediaItem
                ?.mediaId
                ?.toUri()
                ?.getQueryParameter(VOICE)

        fun isPlayingBook(
            player: Player,
            bookSlug: String,
        ) = player.mediaItemCount > 0 && player.getMediaItemAt(0).mediaId.startsWith("$SCHEME://$bookSlug/")
    }
}

/** Connects a controller for this fragment's view lifetime; [onConnected] runs on the main thread. */
internal fun Fragment.connectAudiobookController(onConnected: (MediaController) -> Unit) {
    val context = requireContext()
    val token = SessionToken(context, ComponentName(context, AudiobookPlaybackService::class.java))
    val future = MediaController.Builder(context, token).buildAsync()
    future.addListener(
        { runCatching { future.get() }.getOrNull()?.let(onConnected) },
        ContextCompat.getMainExecutor(context),
    )
    viewLifecycleOwner.lifecycle.addObserver(
        object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) = MediaController.releaseFuture(future)
        },
    )
}
