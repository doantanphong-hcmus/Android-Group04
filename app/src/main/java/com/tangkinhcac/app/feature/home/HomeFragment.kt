package com.tangkinhcac.app.feature.home

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.widget.AppCompatButton
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import com.tangkinhcac.app.feature.community.CommunityFragment
import com.tangkinhcac.app.feature.library.AudiobookFragment
import com.tangkinhcac.app.feature.library.LibraryFragment
import com.tangkinhcac.app.feature.library.LibrarySearchCatalog
import com.tangkinhcac.app.feature.rankings.RankingsActivity
import com.tangkinhcac.app.ui.applySystemBarPadding

class HomeFragment : Fragment(R.layout.fragment_home) {
    private var selectedTabId = R.id.navigation_home
    private var audiobookId: String? = null

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)

        val homeRoot = view.findViewById<View>(R.id.home_root)
        homeRoot.applySystemBarPadding()

        // shortcut: temporary prototype entry point, remove when Rankings joins the production navigation flow.
        view.findViewById<AppCompatButton>(R.id.open_rankings_test_button).setOnClickListener {
            startActivity(Intent(requireContext(), RankingsActivity::class.java))
        }
        val logoutButton = view.findViewById<AppCompatButton>(R.id.profile_logout_button)
        logoutButton.setOnClickListener {
            logoutButton.isEnabled = false
            val repository = (requireActivity().application as TangKinhCacApplication).authRepository
            repository.signOut {
                activity?.runOnUiThread {
                    if (isAdded && findNavController().currentDestination?.id == R.id.homeFragment) {
                        val options = NavOptions.Builder().setPopUpTo(R.id.homeFragment, true).build()
                        findNavController().navigate(R.id.loginFragment, null, options)
                    }
                }
            }
        }

        selectedTabId = savedInstanceState?.getInt(KEY_SELECTED_TAB_ID) ?: selectedTabId
        audiobookId = savedInstanceState?.getString(KEY_AUDIOBOOK_ID)
        val bottomNavigation = view.findViewById<BottomNavigationView>(R.id.bottom_navigation)
        bottomNavigation.selectedItemId = selectedTabId
        bottomNavigation.setOnItemSelectedListener { item ->
            selectedTabId = item.itemId
            showTab(item.itemId)
            true
        }
        bottomNavigation.setOnItemReselectedListener { item ->
            if (item.itemId == R.id.navigation_library) {
                childFragmentManager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
            }
        }

        showTab(selectedTabId)
        view.findViewById<View>(R.id.audiobook_mini_player).setOnClickListener {
            audiobookId?.let(::openAudiobook)
        }
        renderMiniPlayer()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(KEY_SELECTED_TAB_ID, selectedTabId)
        outState.putString(KEY_AUDIOBOOK_ID, audiobookId)
        super.onSaveInstanceState(outState)
    }

    fun openAudiobook(bookId: String) {
        val book = LibrarySearchCatalog.books.firstOrNull { it.id == bookId } ?: return
        audiobookId = book.id
        renderMiniPlayer(show = false)
        requireView().findViewById<BottomNavigationView>(R.id.bottom_navigation).isVisible = false
        val fragment = AudiobookFragment.newInstance(book.id)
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

    private fun renderMiniPlayer(show: Boolean = audiobookId != null) {
        val root = view ?: return
        val book = LibrarySearchCatalog.books.firstOrNull { it.id == audiobookId }
        root.findViewById<View>(R.id.audiobook_mini_player).isVisible = show && book != null
        if (book != null) {
            root.findViewById<ImageView>(R.id.audiobook_mini_cover).apply {
                setImageResource(book.coverResId)
                clipToOutline = true
            }
            root.findViewById<TextView>(R.id.audiobook_mini_title).text = book.title
        }
    }

    private fun showTab(itemId: Int) {
        childFragmentManager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        requireView().findViewById<View>(R.id.open_rankings_test_button).isVisible =
            itemId == R.id.navigation_home
        requireView().findViewById<View>(R.id.profile_logout_button).isVisible =
            itemId == R.id.navigation_profile
        val content = requireView().findViewById<FrameLayout>(R.id.main_content_container)
        content.setBackgroundColor(
            ContextCompat.getColor(
                requireContext(),
                if (itemId == R.id.navigation_library) R.color.library_background else android.R.color.white,
            ),
        )
        val fragment =
            when (itemId) {
                R.id.navigation_community -> CommunityFragment()
                R.id.navigation_library -> LibraryFragment()
                else -> EmptyTabFragment()
            }

        childFragmentManager
            .beginTransaction()
            .replace(R.id.main_content_container, fragment)
            .setPrimaryNavigationFragment(fragment)
            .commit()
    }

    companion object {
        private const val KEY_SELECTED_TAB_ID = "selected_tab_id"
        private const val KEY_AUDIOBOOK_ID = "audiobook_id"
    }
}
