package com.tangkinhcac.app.data.repository

import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Call
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.io.IOException
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

data class AudioTrack(
    val id: Long,
    val title: String,
    val durationSeconds: Long,
    val mimeType: String,
    /** Same chapter across voices; track ids differ per voice. */
    val sortOrder: Int,
)

data class AudiobookVoice(
    val voice: String,
    val region: String,
    val gender: String,
)

class AudiobookRepository(
    retrofit: Retrofit,
) {
    private val api = retrofit.create(AudiobookApi::class.java)

    // Signed stream URLs are credentials: they stay in memory only and never reach MediaItems or logs.
    private val streamUrls = ConcurrentHashMap<Long, SignedUrl>()

    /** Generated narration voices, default first; empty for a human recording. */
    suspend fun voices(bookSlug: String): List<AudiobookVoice> =
        withContext(Dispatchers.IO) {
            require(bookSlug.matches(SLUG))
            execute { api.summary(bookSlug) }.data?.voices.orEmpty()
        }

    /** [voice] null plays the default voice, or the recording when the book has no voices. */
    suspend fun tracks(
        bookSlug: String,
        voice: String?,
    ): List<AudioTrack> = withContext(Dispatchers.IO) { fetch(bookSlug, voice) }

    /** Blocking; called on the player's loading thread before every stream request. */
    fun streamUrl(
        bookSlug: String,
        voice: String?,
        trackId: Long,
    ): String {
        streamUrls[trackId]?.takeIf { it.validUntil > System.currentTimeMillis() }?.let { return it.url }
        fetch(bookSlug, voice)
        return streamUrls[trackId]?.url ?: throw ReaderLoadException(ReaderFailure.UNAVAILABLE)
    }

    fun forgetStreamUrls() = streamUrls.clear()

    private fun fetch(
        bookSlug: String,
        voice: String?,
    ): List<AudioTrack> {
        require(bookSlug.matches(SLUG) && (voice == null || voice.matches(VOICE)))
        val tracks = execute { api.tracks(bookSlug, voice) }.data.orEmpty()
        if (tracks.isEmpty()) throw ReaderLoadException(ReaderFailure.UNAVAILABLE)
        val fetchedAt = System.currentTimeMillis()
        // The server order is the playback order; never re-sort.
        return tracks.map { track ->
            streamUrls[track.id] = SignedUrl(track.streamUrl, validUntil(track.expiresAt, fetchedAt))
            AudioTrack(track.id, track.title, track.durationSeconds, track.mimeType, track.sortOrder)
        }
    }

    private fun <T> execute(call: () -> Call<T>): T {
        val response =
            try {
                call().execute()
            } catch (error: IOException) {
                throw ReaderLoadException(ReaderFailure.NETWORK, error)
            }
        if (!response.isSuccessful) {
            throw ReaderLoadException(
                when (response.code()) {
                    401 -> ReaderFailure.SIGN_IN
                    403 -> ReaderFailure.ACCESS_DENIED
                    // 404 also covers a voice the book does not have.
                    404 -> ReaderFailure.UNAVAILABLE
                    else -> ReaderFailure.SERVER
                },
            )
        }
        return response.body() ?: throw ReaderLoadException(ReaderFailure.SERVER)
    }

    private class SignedUrl(
        val url: String,
        val validUntil: Long,
    )

    companion object {
        private const val SERVER_EXPIRY_MARGIN_MS = 30_000L
        private const val LOCAL_LIFETIME_MS = 4 * 60_000L
        private val SLUG = Regex("[a-z0-9-]+")
        private val VOICE = Regex("[a-z_]+")

        // The local cap keeps refreshes working when the device clock lags the server's expires_at.
        internal fun validUntil(
            expiresAt: String?,
            fetchedAt: Long,
        ): Long {
            val serverExpiry =
                runCatching { Instant.parse(expiresAt).toEpochMilli() }.getOrDefault(fetchedAt) -
                    SERVER_EXPIRY_MARGIN_MS
            return minOf(serverExpiry, fetchedAt + LOCAL_LIFETIME_MS)
        }
    }
}

private interface AudiobookApi {
    @GET("books/{book}/audiobook")
    fun summary(
        @Path("book") book: String,
    ): Call<AudiobookSummaryEnvelope>

    @GET("books/{book}/audio-tracks")
    fun tracks(
        @Path("book") book: String,
        @Query("voice") voice: String?,
    ): Call<AudioTracksEnvelope>
}

private data class AudiobookSummaryEnvelope(
    val data: AudiobookSummaryResponse?,
)

private data class AudiobookSummaryResponse(
    val voices: List<AudiobookVoice>?,
)

private data class AudioTracksEnvelope(
    val data: List<AudioTrackResponse>?,
)

private data class AudioTrackResponse(
    val id: Long,
    val title: String,
    @SerializedName("sort_order") val sortOrder: Int,
    @SerializedName("duration_seconds") val durationSeconds: Long,
    @SerializedName("mime_type") val mimeType: String,
    @SerializedName("stream_url") val streamUrl: String,
    @SerializedName("expires_at") val expiresAt: String?,
)
