package com.tangkinhcac.app.feature.library

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.addCallback
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import com.tangkinhcac.app.R
import com.tangkinhcac.app.feature.home.HomeFragment

class AudiobookFragment : Fragment(R.layout.fragment_audiobook) {
    private var displayState = AudiobookDisplayState()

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

        val bookId = requireArguments().getString(ARG_BOOK_ID).orEmpty()
        val book = LibrarySearchCatalog.books.firstOrNull { it.id == bookId }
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
        super.onSaveInstanceState(outState)
    }

    override fun onDestroyView() {
        setLightStatusBar(true)
        super.onDestroyView()
    }

    private fun minimize() {
        (parentFragment as? HomeFragment)?.minimizeAudiobook()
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

        fun newInstance(bookId: String): AudiobookFragment =
            AudiobookFragment().apply {
                arguments = Bundle().apply { putString(ARG_BOOK_ID, bookId) }
            }
    }
}

// shortcut: the player modes are local UI state until audiobook media is connected.
internal data class AudiobookDisplayState(
    val isDark: Boolean = false,
    val isDriving: Boolean = false,
) {
    fun toggleTheme() = copy(isDark = !isDark)

    fun enterDriving() = copy(isDriving = true)

    fun exitDriving() = copy(isDriving = false)
}
