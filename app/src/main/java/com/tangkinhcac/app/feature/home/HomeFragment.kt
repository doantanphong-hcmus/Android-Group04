package com.tangkinhcac.app.feature.home

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import com.tangkinhcac.app.feature.article.ArticleListFragment
import com.tangkinhcac.app.feature.community.CommunityFragment
import com.tangkinhcac.app.feature.community.openCommunityNotifications
import com.tangkinhcac.app.feature.library.AudiobookFragment
import com.tangkinhcac.app.feature.library.AudiobookPlaybackService
import com.tangkinhcac.app.feature.library.CatalogFragment
import com.tangkinhcac.app.feature.library.LibraryFragment
import com.tangkinhcac.app.feature.library.LibrarySearchCatalog
import com.tangkinhcac.app.feature.library.connectAudiobookController
import com.tangkinhcac.app.feature.profile.ProfileFragment
import com.tangkinhcac.app.feature.rankings.RankingsActivity
import com.tangkinhcac.app.ui.applySystemBarPadding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class HomeFragment : Fragment(R.layout.fragment_home) {
    private var selectedTabId = R.id.navigation_home
    private var audiobookId: String? = null
    private var controller: MediaController? = null
    private var seeking = false
    private var seekingMediaId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        childFragmentManager.addOnBackStackChangedListener {
            renderHeaderActions()
        }
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)

        val homeRoot = view.findViewById<View>(R.id.home_root)
        homeRoot.applySystemBarPadding()
        view.findViewById<View>(R.id.home_notification_button).setOnClickListener { openCommunityNotifications() }

        view.findViewById<View>(R.id.home_rankings_button).setOnClickListener {
            startActivity(Intent(requireContext(), RankingsActivity::class.java))
        }
        selectedTabId = savedInstanceState?.getInt(KEY_SELECTED_TAB_ID) ?: selectedTabId
        audiobookId = savedInstanceState?.getString(KEY_AUDIOBOOK_ID)
        val bottomNavigation = view.findViewById<BottomNavigationView>(R.id.bottom_navigation)
        val restoredHiddenTab = bottomNavigation.menu.findItem(selectedTabId)?.isVisible != true
        if (restoredHiddenTab) selectedTabId = R.id.navigation_home
        bottomNavigation.selectedItemId = selectedTabId
        bottomNavigation.setOnItemSelectedListener { item ->
            selectedTabId = item.itemId
            showTab(item.itemId)
            true
        }
        bottomNavigation.setOnItemReselectedListener { item ->
            if (item.itemId == R.id.navigation_home || item.itemId == R.id.navigation_library) {
                childFragmentManager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
            }
        }

        if (restoredHiddenTab || childFragmentManager.findFragmentById(R.id.main_content_container) == null) {
            showTab(selectedTabId)
        } else {
            renderHeaderActions()
        }
        view.findViewById<View>(R.id.audiobook_mini_player).setOnClickListener {
            audiobookId?.let(::openAudiobook)
        }
        bindMiniPlayback(view)
        renderMiniPlayer()
    }

    override fun onViewStateRestored(savedInstanceState: Bundle?) {
        super.onViewStateRestored(savedInstanceState)
        val navigation = requireView().findViewById<BottomNavigationView>(R.id.bottom_navigation)
        // The navigation view can restore its previous selection after the fragment has selected a visible tab.
        if (navigation.menu.findItem(navigation.selectedItemId)?.isVisible != true) {
            navigation.selectedItemId = R.id.navigation_home
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(KEY_SELECTED_TAB_ID, selectedTabId)
        outState.putString(KEY_AUDIOBOOK_ID, audiobookId)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroyView() {
        controller = null
        seeking = false
        seekingMediaId = null
        super.onDestroyView()
    }

    fun openCatalog() {
        requireView().findViewById<BottomNavigationView>(R.id.bottom_navigation).selectedItemId = R.id.navigation_home
    }

    fun openAudiobook(
        bookId: String,
        title: String = "",
        author: String = "",
    ) {
        val book = LibrarySearchCatalog.books(resources).firstOrNull { it.id == bookId }
        audiobookId = bookId
        controller
            ?.takeIf {
                it.playbackState == Player.STATE_ENDED && AudiobookPlaybackService.isPlayingBook(it, bookId)
            }?.clearMediaItems()
        renderMiniPlayer(show = false)
        requireView().findViewById<BottomNavigationView>(R.id.bottom_navigation).isVisible = false
        val fragment =
            AudiobookFragment.newInstance(
                bookId,
                title.ifEmpty {
                    book?.title.orEmpty()
                },
                author.ifEmpty { book?.author.orEmpty() },
            )
        childFragmentManager
            .beginTransaction()
            .replace(R.id.main_content_container, fragment)
            .setPrimaryNavigationFragment(fragment)
            .addToBackStack(null)
            .commit()
    }

    fun minimizeAudiobook() {
        // Return to the tab root so the mini player sits directly above Bottom Navigation.
        childFragmentManager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        requireView().findViewById<BottomNavigationView>(R.id.bottom_navigation).isVisible = true
        renderMiniPlayer()
    }

    fun setProfileNavigationVisible(visible: Boolean) {
        view?.findViewById<BottomNavigationView>(R.id.bottom_navigation)?.isVisible = visible
    }

    fun signOutFromProfile() {
        // The next account must not inherit this account's audiobook queue.
        controller?.run {
            stop()
            clearMediaItems()
        }
        val repository = (requireActivity().application as TangKinhCacApplication).authRepository
        (requireActivity().application as TangKinhCacApplication).audiobookRepository.forgetStreamUrls()
        repository.signOut {
            activity?.runOnUiThread {
                if (isAdded && findNavController().currentDestination?.id == R.id.homeFragment) {
                    val options = NavOptions.Builder().setPopUpTo(R.id.homeFragment, true).build()
                    findNavController().navigate(R.id.loginFragment, null, options)
                }
            }
        }
    }

    private fun renderMiniPlayer(show: Boolean = audiobookId != null) {
        val root = view ?: return
        val book = LibrarySearchCatalog.books(resources).firstOrNull { it.id == audiobookId }
        val expanded = childFragmentManager.findFragmentById(R.id.main_content_container) is AudiobookFragment
        root.findViewById<View>(R.id.audiobook_mini_player).isVisible = show && audiobookId != null && !expanded
        root.findViewById<ImageView>(R.id.audiobook_mini_cover).apply {
            setImageResource(book?.coverResId ?: R.drawable.ic_library)
            clipToOutline = true
        }
        root.findViewById<TextView>(R.id.audiobook_mini_title).text =
            book?.title ?: controller?.currentMediaItem?.mediaMetadata?.albumTitle
        renderMiniPlayback()
    }

    private fun bindMiniPlayback(root: View) {
        root.findViewById<View>(R.id.audiobook_mini_previous).setOnClickListener {
            miniPlayer()?.seekToPreviousMediaItem()
            renderMiniPlayback()
        }
        root.findViewById<View>(R.id.audiobook_mini_close).setOnClickListener {
            val player = miniPlayer()
            audiobookId = null
            seeking = false
            seekingMediaId = null
            player?.stop()
            player?.clearMediaItems()
            renderMiniPlayer(show = false)
        }
        root.findViewById<SeekBar>(R.id.audiobook_mini_progress).setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar,
                    progress: Int,
                    fromUser: Boolean,
                ) {
                    if (fromUser && !seeking) miniPlayer()?.seekTo(progress * 1000L)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) {
                    seeking = true
                    seekingMediaId = miniPlayer()?.currentMediaItem?.mediaId
                }

                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    val player = miniPlayer()
                    if (player?.currentMediaItem?.mediaId == seekingMediaId) {
                        player?.seekTo(seekBar.progress * 1000L)
                    }
                    seeking = false
                    seekingMediaId = null
                    renderMiniPlayback()
                }
            },
        )
        root.findViewById<View>(R.id.audiobook_mini_play).setOnClickListener {
            miniPlayer()?.let(Util::handlePlayPauseButtonAction)
            renderMiniPlayback()
        }
        root.findViewById<View>(R.id.audiobook_mini_next).setOnClickListener {
            miniPlayer()?.seekToNextMediaItem()
            renderMiniPlayback()
        }
        connectAudiobookController { connected ->
            controller = connected
            connected.addListener(
                object : Player.Listener {
                    override fun onEvents(
                        player: Player,
                        events: Player.Events,
                    ) = renderMiniPlayback()
                },
            )
            renderMiniPlayback()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    renderMiniPlayback()
                    delay(MINI_PROGRESS_REFRESH_MS)
                }
            }
        }
    }

    /** The shared player, only while it holds the book this mini player represents. */
    private fun miniPlayer(): Player? {
        val bookId = audiobookId ?: return null
        return controller?.takeIf { AudiobookPlaybackService.isPlayingBook(it, bookId) }
    }

    private fun renderMiniPlayback() {
        val root = view ?: return
        if (!root.findViewById<View>(R.id.audiobook_mini_player).isVisible) return
        val player = miniPlayer()
        root.findViewById<TextView>(R.id.audiobook_mini_title).text =
            player?.currentMediaItem?.mediaMetadata?.albumTitle
                ?: LibrarySearchCatalog.books(resources).firstOrNull { it.id == audiobookId }?.title
        root.findViewById<TextView>(R.id.audiobook_mini_chapter).text =
            player?.currentMediaItem?.mediaMetadata?.title
        val showPlay = player == null || Util.shouldShowPlayButton(player)
        root.findViewById<ImageView>(R.id.audiobook_mini_play).apply {
            setImageResource(if (showPlay) R.drawable.ic_audiobook_play_dark else R.drawable.ic_audiobook_pause_dark)
            contentDescription = getString(if (showPlay) R.string.audiobook_play else R.string.audiobook_pause)
        }
        root.findViewById<View>(R.id.audiobook_mini_previous).isVisible = player?.hasPreviousMediaItem() == true
        root.findViewById<View>(R.id.audiobook_mini_next).isVisible = player?.hasNextMediaItem() == true
        val duration =
            player?.duration?.takeIf { it != C.TIME_UNSET && it > 0 }
                ?: player
                    ?.currentMediaItem
                    ?.mediaMetadata
                    ?.durationMs
                    ?.takeIf { it > 0 }
        root.findViewById<SeekBar>(R.id.audiobook_mini_progress).apply {
            isEnabled = duration != null && player?.isCurrentMediaItemSeekable == true
            if (!seeking) {
                max = ((duration ?: 0) / 1000).toInt()
                progress = ((player?.currentPosition ?: 0) / 1000).toInt()
            }
        }
    }

    private fun showTab(itemId: Int) {
        childFragmentManager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        renderHeaderActions()
        val content = requireView().findViewById<FrameLayout>(R.id.main_content_container)
        content.setBackgroundColor(
            ContextCompat.getColor(
                requireContext(),
                if (itemId == R.id.navigation_library ||
                    itemId == R.id.navigation_home ||
                    itemId == R.id.navigation_article
                ) {
                    R.color.library_background
                } else if (itemId ==
                    R.id.navigation_profile
                ) {
                    R.color.profile_background
                } else {
                    android.R.color.white
                },
            ),
        )
        val fragment =
            when (itemId) {
                R.id.navigation_home -> CatalogFragment()
                R.id.navigation_community -> CommunityFragment()
                R.id.navigation_library -> LibraryFragment()
                R.id.navigation_article -> ArticleListFragment()
                else -> ProfileFragment()
            }

        childFragmentManager
            .beginTransaction()
            .replace(R.id.main_content_container, fragment)
            .setPrimaryNavigationFragment(fragment)
            .commit()
    }

    private fun renderHeaderActions() {
        if (childFragmentManager.findFragmentById(R.id.main_content_container) is AudiobookFragment) {
            view?.findViewById<View>(R.id.bottom_navigation)?.isVisible = false
            renderMiniPlayer(show = false)
        }
        view?.findViewById<View>(R.id.home_header_actions)?.isVisible =
            selectedTabId in setOf(R.id.navigation_home, R.id.navigation_community) &&
            childFragmentManager.backStackEntryCount == 0
    }

    companion object {
        private const val KEY_SELECTED_TAB_ID = "selected_tab_id"
        private const val KEY_AUDIOBOOK_ID = "audiobook_id"
        private const val MINI_PROGRESS_REFRESH_MS = 500L
    }
}
