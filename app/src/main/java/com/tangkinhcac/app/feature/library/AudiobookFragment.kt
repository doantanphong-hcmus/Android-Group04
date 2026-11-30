package com.tangkinhcac.app.feature.library

import android.content.res.ColorStateList
import android.os.Bundle
import android.text.format.DateUtils
import android.view.View
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.addCallback
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import com.tangkinhcac.app.data.repository.AudioTrack
import com.tangkinhcac.app.data.repository.ReaderFailure
import com.tangkinhcac.app.feature.home.HomeFragment
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DecimalFormat

@OptIn(UnstableApi::class)
class AudiobookFragment : Fragment(R.layout.fragment_audiobook) {
    private var displayState = AudiobookDisplayState()
    private val bookId by lazy { requireArguments().getString(ARG_BOOK_ID).orEmpty() }
    private val viewModel: AudiobookViewModel by viewModels {
        val application = requireActivity().application as TangKinhCacApplication
        AudiobookViewModel.factory(application.audiobookRepository, bookId)
    }
    private var controller: MediaController? = null
    private var playbackError: Snackbar? = null
    private var seeking = false
    private var tracks: List<AudioTrack> = emptyList()
    private var mockTrackIndex = 0
    private var mockPositionSeconds = 0
    private var mockFraction = 0f
    private var mockPlaying = false
    private var mockSpeed = 1f

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        displayState =
            AudiobookDisplayState(
                isDark = savedInstanceState?.getBoolean(KEY_DARK) ?: false,
                isDriving = savedInstanceState?.getBoolean(KEY_DRIVING) ?: false,
            )
        mockTrackIndex = savedInstanceState?.getInt(KEY_MOCK_TRACK) ?: 0
        mockPositionSeconds = savedInstanceState?.getInt(KEY_MOCK_POSITION) ?: 0
        mockPlaying = savedInstanceState?.getBoolean(KEY_MOCK_PLAYING) ?: false

        val book = LibrarySearchCatalog.books(resources).firstOrNull { it.id == bookId }
        if (book == null) {
            (parentFragment as? HomeFragment)?.minimizeAudiobook()
            return
        }

        listOf(R.id.audiobook_cover, R.id.audiobook_drive_cover).forEach { id ->
            view.findViewById<ImageView>(id).apply {
                setImageResource(book.coverResId)
                clipToOutline = true
            }
        }
        view.findViewById<TextView>(R.id.audiobook_book_title).text = book.title
        view.findViewById<TextView>(R.id.audiobook_author).text = book.author
        view.findViewById<TextView>(R.id.audiobook_drive_book_title).text = book.title
        if (book.id == "truyen-kieu") {
            bindPlayback(view, book)
        } else {
            view.findViewById<TextView>(R.id.audiobook_header_title).setText(R.string.audiobook_mock_title)
            bindMockPlayback(view)
        }

        view.findViewById<View>(R.id.audiobook_minimize).setOnClickListener { minimize() }
        view.findViewById<View>(R.id.audiobook_theme_toggle).setOnClickListener {
            displayState = displayState.toggleTheme()
            render(view)
        }
        view.findViewById<View>(R.id.audiobook_drive).setOnClickListener {
            displayState = displayState.enterDriving()
            render(view)
        }
        view.findViewById<View>(R.id.audiobook_drive_back).setOnClickListener {
            displayState = displayState.exitDriving()
            render(view)
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) {
            if (displayState.isDriving) {
                displayState = displayState.exitDriving()
                render(view)
            } else {
                minimize()
            }
        }
        render(view)
        view.findViewById<View>(R.id.audiobook_normal_screen).doOnLayout {
            expandCoverIntoAvailableSpace(view)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(KEY_DARK, displayState.isDark)
        outState.putBoolean(KEY_DRIVING, displayState.isDriving)
        outState.putInt(KEY_MOCK_TRACK, mockTrackIndex)
        outState.putInt(KEY_MOCK_POSITION, mockPositionSeconds)
        outState.putBoolean(KEY_MOCK_PLAYING, mockPlaying)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroyView() {
        controller = null
        playbackError = null
        setLightStatusBar(true)
        super.onDestroyView()
    }

    private fun minimize() {
        (parentFragment as? HomeFragment)?.minimizeAudiobook()
    }

    private fun bindPlayback(
        root: View,
        book: LibraryBook,
    ) {
        fun click(
            vararg ids: Int,
            action: (Player) -> Unit,
        ) = ids.forEach { id ->
            root.findViewById<View>(id).setOnClickListener {
                controller?.takeIf { AudiobookPlaybackService.isPlayingBook(it, book.id) }?.let(action)
                renderPlayback(root)
            }
        }
        click(R.id.audiobook_pause_icon, R.id.audiobook_drive_play) { Util.handlePlayPauseButtonAction(it) }
        click(R.id.audiobook_previous, R.id.audiobook_drive_previous) { it.seekToPreviousMediaItem() }
        click(R.id.audiobook_next, R.id.audiobook_drive_next) { it.seekToNextMediaItem() }
        click(R.id.audiobook_rewind, R.id.audiobook_drive_rewind) { it.seekBack() }
        click(R.id.audiobook_forward, R.id.audiobook_drive_forward) { it.seekForward() }
        click(R.id.audiobook_speed_button) { showSpeedPicker(it) }
        click(R.id.audiobook_contents_button) { showContents(it) }

        val seekListener =
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar,
                    progress: Int,
                    fromUser: Boolean,
                ) {
                    if (!fromUser) return
                    // Keyboard and TalkBack adjustments arrive without a touch gesture.
                    if (!seeking) controller?.seekTo(progress * 1000L)
                    renderPlayback(root, draggedSeconds = progress)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) {
                    seeking = true
                }

                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    seeking = false
                    controller?.seekTo(seekBar.progress * 1000L)
                }
            }
        listOf(R.id.audiobook_seek, R.id.audiobook_drive_seek).forEach {
            root.findViewById<SeekBar>(it).setOnSeekBarChangeListener(seekListener)
        }

        connectAudiobookController { connected ->
            controller = connected
            connected.addListener(
                object : Player.Listener {
                    override fun onEvents(
                        player: Player,
                        events: Player.Events,
                    ) = renderPlayback(root)
                },
            )
            val playing = AudiobookPlaybackService.isPlayingBook(connected, book.id)
            if (!playing && viewModel.state.value == AudiobookLoadState.Idle) viewModel.load()
            // Tracks that arrived before the controller connected; errors are shown by the collector.
            (viewModel.state.value as? AudiobookLoadState.Ready)?.let { renderLoad(root, book, it) }
            renderPlayback(root)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.state.collect { renderLoad(root, book, it) } }
                while (true) {
                    if (!seeking) renderPlayback(root)
                    delay(PROGRESS_REFRESH_MS)
                }
            }
        }
    }

    // shortcut: simulate controls and timing until these books have recorded audio on the backend.
    private fun bindMockPlayback(root: View) {
        val durations = intArrayOf(600, 720, 840)

        fun update() {
            val title = getString(R.string.audiobook_mock_part, mockTrackIndex + 1)
            listOf(R.id.audiobook_chapter, R.id.audiobook_drive_chapter).forEach {
                root.findViewById<TextView>(it).text = title
            }
            listOf(
                Triple(R.id.audiobook_seek, R.id.audiobook_elapsed, R.id.audiobook_duration),
                Triple(R.id.audiobook_drive_seek, R.id.audiobook_drive_elapsed, R.id.audiobook_drive_duration),
            ).forEach { (seekId, elapsedId, durationId) ->
                root.findViewById<SeekBar>(seekId).apply {
                    max = durations[mockTrackIndex]
                    progress = mockPositionSeconds
                }
                root.findViewById<TextView>(elapsedId).text = DateUtils.formatElapsedTime(mockPositionSeconds.toLong())
                root.findViewById<TextView>(durationId).text =
                    DateUtils.formatElapsedTime(durations[mockTrackIndex].toLong())
            }
            val icon = if (mockPlaying) R.drawable.ic_audiobook_pause_dark else R.drawable.ic_audiobook_play_dark
            val label = if (mockPlaying) R.string.audiobook_pause else R.string.audiobook_play
            root.findViewById<ImageView>(R.id.audiobook_pause_icon).apply {
                setImageResource(icon)
                contentDescription = getString(label)
            }
            root.findViewById<ImageView>(R.id.audiobook_drive_play_icon).setImageResource(icon)
            root.findViewById<TextView>(R.id.audiobook_drive_play_label).setText(label)
            listOf(R.id.audiobook_previous, R.id.audiobook_drive_previous).forEach {
                root.findViewById<View>(it).setAvailable(mockTrackIndex > 0)
            }
            listOf(R.id.audiobook_next, R.id.audiobook_drive_next).forEach {
                root.findViewById<View>(it).setAvailable(mockTrackIndex < durations.lastIndex)
            }
            root.findViewById<TextView>(R.id.audiobook_speed).text = speedLabel(mockSpeed)
        }

        fun changeTrack(index: Int) {
            mockTrackIndex = index.coerceIn(durations.indices)
            mockPositionSeconds = 0
            mockFraction = 0f
            update()
        }
        listOf(R.id.audiobook_pause_icon, R.id.audiobook_drive_play).forEach {
            root.findViewById<View>(it).setOnClickListener {
                mockPlaying = !mockPlaying
                update()
            }
        }
        listOf(R.id.audiobook_previous, R.id.audiobook_drive_previous).forEach {
            root.findViewById<View>(it).setOnClickListener { changeTrack(mockTrackIndex - 1) }
        }
        listOf(R.id.audiobook_next, R.id.audiobook_drive_next).forEach {
            root.findViewById<View>(it).setOnClickListener { changeTrack(mockTrackIndex + 1) }
        }
        listOf(R.id.audiobook_rewind, R.id.audiobook_drive_rewind).forEach {
            root.findViewById<View>(it).setOnClickListener {
                mockPositionSeconds = (mockPositionSeconds - 15).coerceAtLeast(0)
                update()
            }
        }
        listOf(R.id.audiobook_forward, R.id.audiobook_drive_forward).forEach {
            root.findViewById<View>(it).setOnClickListener {
                mockPositionSeconds = (mockPositionSeconds + 15).coerceAtMost(durations[mockTrackIndex])
                update()
            }
        }
        listOf(R.id.audiobook_seek, R.id.audiobook_drive_seek).forEach {
            root.findViewById<SeekBar>(it).setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        seekBar: SeekBar,
                        progress: Int,
                        fromUser: Boolean,
                    ) {
                        if (fromUser) {
                            mockPositionSeconds = progress
                            mockFraction = 0f
                            update()
                        }
                    }

                    override fun onStartTrackingTouch(seekBar: SeekBar) = Unit

                    override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
                },
            )
        }
        root.findViewById<View>(R.id.audiobook_speed_button).setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.audiobook_speed)
                .setSingleChoiceItems(
                    SPEEDS.map(::speedLabel).toTypedArray(),
                    SPEEDS.indexOf(mockSpeed),
                ) { dialog, which ->
                    mockSpeed = SPEEDS[which]
                    update()
                    dialog.dismiss()
                }.show()
        }
        root.findViewById<View>(R.id.audiobook_contents_button).setOnClickListener {
            val parts =
                durations
                    .mapIndexed { index, seconds ->
                        getString(
                            R.string.audiobook_contents_item,
                            getString(R.string.audiobook_mock_part, index + 1),
                            DateUtils.formatElapsedTime(seconds.toLong()),
                        )
                    }.toTypedArray()
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.audiobook_contents)
                .setSingleChoiceItems(parts, mockTrackIndex) { dialog, which ->
                    changeTrack(which)
                    dialog.dismiss()
                }.show()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(1000)
                    if (mockPlaying) {
                        mockFraction += mockSpeed
                        mockPositionSeconds += mockFraction.toInt()
                        mockFraction %= 1f
                        if (mockPositionSeconds >= durations[mockTrackIndex]) {
                            if (mockTrackIndex == durations.lastIndex) {
                                mockPositionSeconds = durations[mockTrackIndex]
                                mockPlaying = false
                            } else {
                                changeTrack(mockTrackIndex + 1)
                            }
                        }
                        update()
                    }
                }
            }
        }
        update()
    }

    private fun renderLoad(
        root: View,
        book: LibraryBook,
        state: AudiobookLoadState,
    ) {
        when (state) {
            is AudiobookLoadState.Ready -> {
                tracks = state.tracks
                val player = controller ?: return
                if (AudiobookPlaybackService.isPlayingBook(player, book.id)) return
                player.setMediaItems(state.tracks.map { mediaItem(book, it) })
                player.prepare()
                player.play()
            }

            is AudiobookLoadState.Error -> {
                val message =
                    when (state.reason) {
                        ReaderFailure.SIGN_IN -> R.string.audiobook_error_sign_in
                        ReaderFailure.UNAVAILABLE -> R.string.audiobook_error_unavailable
                        ReaderFailure.ACCESS_DENIED -> R.string.audiobook_error_access_denied
                        ReaderFailure.NETWORK -> R.string.audiobook_error_network
                        ReaderFailure.INVALID_FILE, ReaderFailure.SERVER -> R.string.audiobook_error_server
                    }
                Snackbar
                    .make(root, message, Snackbar.LENGTH_INDEFINITE)
                    .setAction(R.string.reader_retry) { viewModel.load() }
                    .show()
            }

            AudiobookLoadState.Idle, AudiobookLoadState.Loading -> Unit
        }
    }

    private fun renderPlayback(
        root: View,
        draggedSeconds: Int? = null,
    ) {
        val player = controller ?: return
        if (view == null || !AudiobookPlaybackService.isPlayingBook(player, bookId)) return
        val metadata = player.currentMediaItem?.mediaMetadata
        val chapterTitle = tracks.getOrNull(player.currentMediaItemIndex)?.title ?: metadata?.title
        listOf(R.id.audiobook_chapter, R.id.audiobook_drive_chapter).forEach {
            root.findViewById<TextView>(it).text = chapterTitle
        }

        val durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: metadata?.durationMs ?: 0L
        val durationSeconds = (durationMs / 1000).toInt()
        val positionSeconds = draggedSeconds ?: (player.currentPosition / 1000).toInt()
        listOf(
            Triple(R.id.audiobook_seek, R.id.audiobook_elapsed, R.id.audiobook_duration),
            Triple(R.id.audiobook_drive_seek, R.id.audiobook_drive_elapsed, R.id.audiobook_drive_duration),
        ).forEach { (seekId, elapsedId, durationId) ->
            root.findViewById<SeekBar>(seekId).apply {
                max = durationSeconds
                if (draggedSeconds == null) progress = positionSeconds
            }
            root.findViewById<TextView>(elapsedId).text = DateUtils.formatElapsedTime(positionSeconds.toLong())
            root.findViewById<TextView>(durationId).text = DateUtils.formatElapsedTime(durationSeconds.toLong())
        }

        val showPlay = Util.shouldShowPlayButton(player)
        val playLabel = getString(if (showPlay) R.string.audiobook_play else R.string.audiobook_pause)
        val playIcon = if (showPlay) R.drawable.ic_audiobook_play_dark else R.drawable.ic_audiobook_pause_dark
        root.findViewById<ImageView>(R.id.audiobook_pause_icon).apply {
            setImageResource(playIcon)
            contentDescription = playLabel
        }
        root.findViewById<ImageView>(R.id.audiobook_drive_play_icon).setImageResource(playIcon)
        root.findViewById<TextView>(R.id.audiobook_drive_play_label).text = playLabel

        listOf(R.id.audiobook_previous, R.id.audiobook_drive_previous).forEach {
            root.findViewById<View>(it).setAvailable(player.hasPreviousMediaItem())
        }
        listOf(R.id.audiobook_next, R.id.audiobook_drive_next).forEach {
            root.findViewById<View>(it).setAvailable(player.hasNextMediaItem())
        }
        val speed = player.playbackParameters.speed
        root.findViewById<TextView>(R.id.audiobook_speed).text =
            if (speed == 1f) getString(R.string.audiobook_speed) else speedLabel(speed)

        if (player.playerError == null) {
            playbackError?.dismiss()
        } else if (playbackError == null) {
            playbackError =
                Snackbar
                    .make(root, R.string.audiobook_error_playback, Snackbar.LENGTH_INDEFINITE)
                    .setAction(R.string.reader_retry) {
                        player.prepare()
                        player.play()
                    }.addCallback(
                        object : Snackbar.Callback() {
                            override fun onDismissed(
                                transientBottomBar: Snackbar,
                                event: Int,
                            ) {
                                if (playbackError === transientBottomBar) playbackError = null
                            }
                        },
                    ).also { it.show() }
        }
    }

    private fun showSpeedPicker(player: Player) {
        val current = SPEEDS.indexOf(player.playbackParameters.speed)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.audiobook_speed)
            .setSingleChoiceItems(SPEEDS.map(::speedLabel).toTypedArray(), current) { dialog, which ->
                player.setPlaybackSpeed(SPEEDS[which])
                dialog.dismiss()
            }.show()
    }

    private fun showContents(player: Player) {
        val parts =
            tracks
                .map { track ->
                    getString(
                        R.string.audiobook_contents_item,
                        track.title,
                        DateUtils.formatElapsedTime(track.durationSeconds),
                    )
                }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.audiobook_contents)
            .setSingleChoiceItems(parts, player.currentMediaItemIndex) { dialog, which ->
                if (which != player.currentMediaItemIndex) player.seekToDefaultPosition(which)
                player.play()
                dialog.dismiss()
            }.show()
    }

    private fun speedLabel(speed: Float) =
        getString(R.string.audiobook_speed_value, DecimalFormat("0.##").format(speed))

    private fun View.setAvailable(available: Boolean) {
        isEnabled = available
        alpha = if (available) 1f else DISABLED_ALPHA
    }

    private fun mediaItem(
        book: LibraryBook,
        track: AudioTrack,
    ): MediaItem {
        val id = AudiobookPlaybackService.mediaId(book.id, track.id)
        return MediaItem
            .Builder()
            .setMediaId(id)
            .setUri(id)
            .setMimeType(track.mimeType)
            .setMediaMetadata(
                MediaMetadata
                    .Builder()
                    .setTitle(track.title)
                    .setArtist(book.author)
                    .setAlbumTitle(book.title)
                    .setDurationMs(track.durationSeconds * 1000)
                    .build(),
            ).build()
    }

    private fun expandCoverIntoAvailableSpace(root: View) {
        val cover = root.findViewById<ImageView>(R.id.audiobook_cover)
        val controls = root.findViewById<View>(R.id.audiobook_playback_controls)
        val footer = root.findViewById<View>(R.id.audiobook_footer)
        val screen = root.findViewById<View>(R.id.audiobook_normal_screen)
        val controlsPosition = IntArray(2)
        val footerPosition = IntArray(2)
        controls.getLocationInWindow(controlsPosition)
        footer.getLocationInWindow(footerPosition)

        val density = resources.displayMetrics.density
        val gap = footerPosition[1] - (controlsPosition[1] + controls.height)
        val extraHeight = (gap - (24 * density).toInt()).coerceAtLeast(0)
        // Grow the cover into spare vertical space while keeping its 2:3 frame.
        val maxWidth = (screen.width - (48 * density).toInt()).coerceAtLeast(cover.width)
        val height = (cover.height + extraHeight).coerceAtMost(maxWidth * 3 / 2)
        if (height > cover.height) {
            cover.updateLayoutParams {
                width = height * 2 / 3
                this.height = height
            }
        }
    }

    private fun render(root: View) {
        val darkBackground = displayState.isDark || displayState.isDriving
        root.findViewById<View>(R.id.audiobook_normal_screen).isVisible = !displayState.isDriving
        root.findViewById<View>(R.id.audiobook_drive_screen).isVisible = displayState.isDriving
        root.findViewById<View>(R.id.audiobook_root).setBackgroundColor(
            color(if (darkBackground) R.color.audiobook_dark_background else R.color.audiobook_light_background),
        )
        setLightStatusBar(!darkBackground)
        val trackColor = if (displayState.isDark) R.color.audiobook_mini_track else R.color.library_border
        root.findViewById<SeekBar>(R.id.audiobook_seek).progressBackgroundTintList =
            ColorStateList.valueOf(color(trackColor))

        val foreground = color(if (displayState.isDark) R.color.audiobook_dark_text else R.color.audiobook_light_text)
        listOf(
            R.id.audiobook_header_title,
            R.id.audiobook_book_title,
            R.id.audiobook_author,
            R.id.audiobook_chapter,
            R.id.audiobook_elapsed,
            R.id.audiobook_duration,
            R.id.audiobook_speed,
            R.id.audiobook_timer,
            R.id.audiobook_contents,
            R.id.audiobook_drive_label,
        ).forEach { root.findViewById<TextView>(it).setTextColor(foreground) }

        setThemedIcon(
            root,
            R.id.audiobook_minimize_icon,
            R.drawable.ic_audiobook_minimize_light,
            R.drawable.ic_audiobook_minimize_dark,
        )
        setThemedIcon(
            root,
            R.id.audiobook_previous,
            R.drawable.ic_audiobook_previous_light,
            R.drawable.ic_audiobook_previous_dark,
        )
        setThemedIcon(
            root,
            R.id.audiobook_rewind,
            R.drawable.ic_audiobook_rewind_light,
            R.drawable.ic_audiobook_rewind_dark,
        )
        setThemedIcon(
            root,
            R.id.audiobook_forward,
            R.drawable.ic_audiobook_forward_light,
            R.drawable.ic_audiobook_forward_dark,
        )
        setThemedIcon(
            root,
            R.id.audiobook_next,
            R.drawable.ic_audiobook_next_light,
            R.drawable.ic_audiobook_next_dark,
        )
        setThemedIcon(
            root,
            R.id.audiobook_speed_icon,
            R.drawable.ic_audiobook_speed_light,
            R.drawable.ic_audiobook_speed_dark,
        )
        setThemedIcon(
            root,
            R.id.audiobook_timer_icon,
            R.drawable.ic_audiobook_timer_light,
            R.drawable.ic_audiobook_timer_dark,
        )
        setThemedIcon(
            root,
            R.id.audiobook_contents_icon,
            R.drawable.ic_audiobook_contents_light,
            R.drawable.ic_audiobook_contents_dark,
        )
        setThemedIcon(
            root,
            R.id.audiobook_drive_icon,
            R.drawable.ic_audiobook_drive_light,
            R.drawable.ic_audiobook_drive_dark,
        )
        root.findViewById<TextView>(R.id.audiobook_theme_toggle).apply {
            setText(if (displayState.isDark) R.string.audiobook_theme_sun else R.string.audiobook_theme_moon)
            setTextColor(foreground)
            contentDescription =
                getString(if (displayState.isDark) R.string.audiobook_switch_light else R.string.audiobook_switch_dark)
        }
    }

    private fun setThemedIcon(
        root: View,
        viewId: Int,
        lightIcon: Int,
        darkIcon: Int,
    ) {
        root.findViewById<ImageView>(viewId).setImageResource(if (displayState.isDark) darkIcon else lightIcon)
    }

    private fun color(id: Int) = ContextCompat.getColor(requireContext(), id)

    private fun setLightStatusBar(light: Boolean) {
        val window = requireActivity().window
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = light
    }

    companion object {
        private const val ARG_BOOK_ID = "book_id"
        private const val KEY_DARK = "dark"
        private const val KEY_DRIVING = "driving"
        private const val KEY_MOCK_TRACK = "mock_track"
        private const val KEY_MOCK_POSITION = "mock_position"
        private const val KEY_MOCK_PLAYING = "mock_playing"
        private const val PROGRESS_REFRESH_MS = 500L
        private const val DISABLED_ALPHA = 0.35f
        private val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

        fun newInstance(bookId: String): AudiobookFragment =
            AudiobookFragment().apply {
                arguments = Bundle().apply { putString(ARG_BOOK_ID, bookId) }
            }
    }
}

internal data class AudiobookDisplayState(
    val isDark: Boolean = false,
    val isDriving: Boolean = false,
) {
    fun toggleTheme() = copy(isDark = !isDark)

    fun enterDriving() = copy(isDriving = true)

    fun exitDriving() = copy(isDriving = false)
}
