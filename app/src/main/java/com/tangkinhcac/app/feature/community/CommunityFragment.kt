package com.tangkinhcac.app.feature.community

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.findNavController
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.model.CommunityNotification
import com.tangkinhcac.app.data.repository.CommunityFeed
import com.tangkinhcac.app.ui.applySystemBarPadding
import kotlinx.coroutines.launch

class CommunityFragment : Fragment(R.layout.fragment_community) {
    private val follows: CommunityFollowViewModel by activityViewModels {
        viewModelFactory { initializer { CommunityFollowViewModel(communityApp.communityRepository) } }
    }
    private val viewModel: CommunityFeedViewModel by viewModels {
        viewModelFactory {
            initializer {
                CommunityFeedViewModel(
                    communityApp.communityRepository,
                    communityApp.authRepository,
                    arguments?.getBoolean("notifications") == true,
                )
            }
        }
    }
    private var previous: CommunityFeedState? = null
    private var choosingTopic = false
    private var rowsAdapter: CommunityRowsAdapter? = null
    private var rowsView: RecyclerView? = null

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        previous = null
        rowsAdapter = CommunityRowsAdapter()
        rowsView = communityList(view, checkNotNull(rowsAdapter))
        rowsView?.apply {
            clipToPadding = false
            setPadding(0, 0, 0, dp(if (viewModel.notificationsOnly) 16 else 80))
            if (viewModel.notificationsOnly) {
                addItemDecoration(
                    DividerItemDecoration(context, DividerItemDecoration.VERTICAL).apply {
                        setDrawable(
                            android.graphics.drawable.GradientDrawable().apply {
                                setColor(ContextCompat.getColor(context, R.color.community_border))
                                setSize(1, dp(1))
                            },
                        )
                    },
                )
            }
            addOnScrollListener(
                object : RecyclerView.OnScrollListener() {
                    override fun onScrolled(
                        recyclerView: RecyclerView,
                        dx: Int,
                        dy: Int,
                    ) {
                        if (dy >= 0) prefetchVisibleRows()
                    }
                },
            )
        }
        if (parentFragment !is com.tangkinhcac.app.feature.home.HomeFragment) view.applySystemBarPadding()
        view.findViewById<View>(R.id.community_screen_back).apply {
            isVisible = arguments != null
            setOnClickListener { requireActivity().findNavController(R.id.main_nav_host).navigateUp() }
        }
        view.findViewById<View>(R.id.community_feed_toolbar).isVisible = arguments != null
        view.findViewById<View>(R.id.community_screen_menu).setOnClickListener {
            if (viewModel.notificationsOnly) {
                MaterialAlertDialogBuilder(requireContext())
                    .setItems(arrayOf(getString(R.string.social_refresh))) { _, _ -> viewModel.refresh() }
                    .show()
            } else {
                showFeedMenu()
            }
        }
        view.findViewById<View>(R.id.community_notifications_header).isVisible = viewModel.notificationsOnly
        view.findViewById<View>(R.id.notification_read_all).setOnClickListener { viewModel.readAll() }
        view.findViewById<View>(R.id.community_create_post).apply {
            isVisible = !viewModel.notificationsOnly
            setOnClickListener { openCommunityEditor() }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { follows.updates.collect(viewModel::followUpdated) }
                viewModel.state.collect { render(view, it) }
            }
        }
        if (viewModel.state.value.page == 0 && !viewModel.state.value.isLoading) {
            val feed =
                arguments?.getString("feed")?.let { runCatching { CommunityFeed.valueOf(it) }.getOrNull() }
                    ?: CommunityFeed.PUBLIC
            viewModel.select(feed, arguments?.getString("key").orEmpty())
        }
    }

    override fun onResume() {
        super.onResume()
        if (viewModel.state.value.page > 0) viewModel.refresh()
    }

    override fun onDestroyView() {
        rowsView?.clearOnScrollListeners()
        rowsView?.adapter = null
        rowsView = null
        rowsAdapter = null
        previous = null
        super.onDestroyView()
    }

    private fun showFeedMenu() {
        val labels =
            arrayOf(
                R.string.social_search,
                R.string.social_own_posts,
                R.string.community_create_save_draft,
                R.string.social_saved,
                R.string.community_notification_content_description,
                R.string.social_refresh,
            )
        MaterialAlertDialogBuilder(requireContext())
            .setItems(labels.map(::getString).toTypedArray()) { _, index ->
                when (index) {
                    0 -> {
                        val query = communityInput(R.string.social_search)
                        MaterialAlertDialogBuilder(requireContext())
                            .setTitle(R.string.social_search)
                            .setView(query)
                            .setPositiveButton(R.string.social_search) { _, _ ->
                                viewModel.select(CommunityFeed.SEARCH, query.text.toString())
                            }.setNegativeButton(R.string.social_cancel, null)
                            .show()
                    }
                    1 -> viewModel.select(CommunityFeed.OWN)
                    2 -> viewModel.select(CommunityFeed.DRAFTS)
                    3 -> viewModel.select(CommunityFeed.SAVED)
                    4 -> openCommunityNotifications()
                    5 -> viewModel.refresh()
                }
            }.show()
    }

    private fun feedHeader(state: CommunityFeedState): View {
        val header =
            LayoutInflater.from(requireContext()).inflate(
                R.layout.view_community_feed_header,
                communityColumn(),
                false,
            )
        header.findViewById<View>(R.id.community_composer).setOnClickListener { openCommunityEditor() }
        header.findViewById<View>(R.id.community_feed_menu).setOnClickListener { showFeedMenu() }
        val tabs =
            listOf(
                R.id.community_tab_timeline to CommunityFeed.PUBLIC,
                R.id.community_tab_explore to CommunityFeed.DISCOVER,
                R.id.community_tab_following to CommunityFeed.FOLLOWING,
                R.id.community_tab_topics to CommunityFeed.TOPIC,
            )
        tabs.forEach { (id, feed) ->
            header.findViewById<TextView>(id).apply {
                val selected = state.feed == feed
                isSelected = selected
                setBackgroundResource(if (selected) R.drawable.bg_community_tab_selected else 0)
                setTextColor(
                    ContextCompat.getColor(
                        context,
                        if (selected) android.R.color.white else R.color.community_text_primary,
                    ),
                )
                if (selected) setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
                setOnClickListener {
                    if (feed == CommunityFeed.TOPIC) {
                        choosingTopic = true
                        viewModel.loadTopics()
                    } else {
                        viewModel.select(feed)
                    }
                }
            }
        }
        header.findViewById<View>(R.id.community_tab_underline).isVisible = state.feed == CommunityFeed.PUBLIC
        return header
    }

    private fun render(
        root: View,
        state: CommunityFeedState,
    ) {
        follows.identify(state.userId)
        if (!state.isLoading && (state.profile != previous?.profile || previous?.isLoading == true)) {
            state.profile?.let(follows::remember)
        }
        if (state.feed == CommunityFeed.FOLLOWING &&
            !state.isLoading &&
            state.error == null &&
            (previous?.isLoading == true || previous?.feed != state.feed)
        ) {
            follows.rememberFollowing(state.posts.map { it.author.id })
        }

        root.findViewById<View>(R.id.community_screen_progress).isVisible = state.isLoading && state.page == 0
        root.findViewById<View>(R.id.community_feed_append_progress).isVisible = state.isLoading && state.page > 0
        root.findViewById<TextView>(R.id.community_screen_title).text =
            when {
                viewModel.notificationsOnly -> getString(R.string.community_notification_content_description)
                state.profile != null -> state.profile.author.fullName
                state.feed == CommunityFeed.SEARCH -> state.key
                state.feed == CommunityFeed.TOPIC ->
                    state.topics
                        .firstOrNull { it.slug == state.key }
                        ?.name
                        .orEmpty()
                state.feed == CommunityFeed.OWN -> getString(R.string.social_own_posts)
                state.feed == CommunityFeed.DRAFTS -> getString(R.string.community_create_save_draft)
                state.feed == CommunityFeed.SAVED -> getString(R.string.social_saved)
                state.feed == CommunityFeed.FOLLOWING -> getString(R.string.community_tab_following)
                state.feed == CommunityFeed.DISCOVER -> getString(R.string.community_tab_explore)
                else -> getString(R.string.community_title)
            }
        root.findViewById<View>(R.id.community_feed_toolbar).isVisible =
            arguments != null ||
            state.feed in
            setOf(
                CommunityFeed.SEARCH,
                CommunityFeed.OWN,
                CommunityFeed.DRAFTS,
                CommunityFeed.SAVED,
                CommunityFeed.TOPIC,
            )
        communityStatus(root, state.error, !state.isLoading && state.posts.isEmpty() && state.notifications.isEmpty()) {
            viewModel.retry()
        }
        if (viewModel.notificationsOnly) {
            root.findViewById<TextView>(R.id.community_screen_status).apply {
                gravity = android.view.Gravity.START
                setPadding(dp(20), dp(12), dp(20), dp(12))
            }
            root.findViewById<View>(R.id.notification_read_all).apply {
                isEnabled = 0L !in state.busy
                alpha = if (isEnabled) 1f else 0.45f
            }
            if (state.error == null && !state.isLoading && state.notifications.isEmpty()) {
                root.findViewById<TextView>(R.id.community_screen_status).apply {
                    text = getString(R.string.notification_empty_message)
                    gravity = android.view.Gravity.CENTER
                    setPadding(dp(32), dp(48), dp(32), dp(48))
                    contentDescription = text
                }
            }
        }
        if (previous?.feed != state.feed ||
            previous?.posts != state.posts ||
            previous?.notifications != state.notifications ||
            previous?.profile != state.profile ||
            previous?.busy != state.busy ||
            previous?.userId != state.userId
        ) {
            renderEntries(state)
        }
        if (choosingTopic && state.topicsLoaded) {
            choosingTopic = false
            if (state.topics.isEmpty()) {
                MaterialAlertDialogBuilder(requireContext())
                    .setMessage(R.string.social_empty)
                    .setPositiveButton(R.string.social_close, null)
                    .show()
            } else {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.community_tab_topics)
                    .setItems(state.topics.map { it.name }.toTypedArray()) { _, index ->
                        viewModel.select(CommunityFeed.TOPIC, state.topics[index].slug)
                    }.show()
            }
        }
        if (choosingTopic && state.error != null) choosingTopic = false
        previous = state
    }

    private fun renderEntries(state: CommunityFeedState) {
        val rows = mutableListOf<CommunityRow>()
        if (!viewModel.notificationsOnly && state.feed != CommunityFeed.AUTHOR) {
            rows.add(CommunityRow("header", listOf(state.feed)) { feedHeader(state) })
        }
        state.profile?.let { profile ->
            rows.add(
                CommunityRow("profile", listOf(profile, state.userId, state.busy)) {
                    communityColumn().apply {
                        addView(
                            communityLabel(
                                getString(
                                    R.string.social_follow_counts,
                                    profile.followerCount.toString(),
                                    profile.followingCount.toString(),
                                ),
                            ),
                        )
                        if (profile.author.id != state.userId) {
                            addView(
                                communityButton(
                                    getString(
                                        if (profile.isFollowing) {
                                            R.string.social_unfollow
                                        } else {
                                            R.string.community_follow
                                        },
                                    ),
                                ) { viewModel.follow() }
                                    .apply { isEnabled = profile.author.id !in state.busy },
                            )
                        }
                    }
                },
            )
        }
        state.posts.forEach { post ->
            rows.add(
                CommunityRow("post:${post.id}", listOf(post, post.id in state.busy, state.userId)) {
                    communityPostView(communityColumn(), post, post.id in state.busy, {
                        viewModel.react(post, it)
                    }, follows, state.userId) {
                        if (post.author.id != state.userId) {
                            openCommunityAuthor(post.author.id)
                        } else {
                            MaterialAlertDialogBuilder(requireContext())
                                .setItems(
                                    arrayOf(getString(R.string.social_edit), getString(R.string.social_delete)),
                                ) { _, index ->
                                    if (index == 0) {
                                        openCommunityEditor(post.id)
                                    } else {
                                        communityConfirm(
                                            R.string.social_delete_post_confirm,
                                        ) { viewModel.deletePost(post.id) }
                                    }
                                }.show()
                        }
                    }
                },
            )
        }
        state.notifications.forEach { notification ->
            rows.add(
                CommunityRow("notification:${notification.id}", listOf(notification, notification.id in state.busy)) {
                    notificationView(notification, state)
                },
            )
        }
        val adapter = rowsAdapter ?: return
        val list = rowsView ?: return
        val hasChangedFeed = previous?.feed != state.feed || previous?.key != state.key
        adapter.submitList(rows) {
            if (rowsAdapter === adapter && rowsView === list) {
                if (hasChangedFeed) list.scrollToPosition(0)
                list.post { if (rowsView === list) prefetchVisibleRows() }
            }
        }
    }

    private fun prefetchVisibleRows() {
        val list = rowsView ?: return
        if (!viewLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        val layout = list.layoutManager as? LinearLayoutManager ?: return
        viewModel.prefetch(layout.findLastVisibleItemPosition(), rowsAdapter?.itemCount ?: 0)
    }

    private fun notificationView(
        notification: CommunityNotification,
        state: CommunityFeedState,
    ): View {
        return communityNotificationView(notification, notification.id in state.busy) {
            viewModel.read(notification) { latest ->
                if (!isResumed || !latest.isAvailable) return@read
                val postId = latest.postId
                if (postId != null) {
                    openCommunityPost(postId, latest.commentId)
                } else {
                    latest.actor?.let { openCommunityAuthor(it.id) }
                }
            }
        }
    }
}
