package com.tangkinhcac.app.feature.community

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.model.CommunityNotification
import com.tangkinhcac.app.data.repository.CommunityFeed
import com.tangkinhcac.app.ui.applySystemBarPadding
import kotlinx.coroutines.launch

class CommunityFragment : Fragment(R.layout.fragment_community) {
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
            setPadding(0, 0, 0, dp(80))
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
            if (viewModel.notificationsOnly) viewModel.readAll() else showFeedMenu()
        }
        view.findViewById<View>(R.id.community_screen_menu).contentDescription =
            getString(
                if (viewModel.notificationsOnly) {
                    R.string.social_read_all
                } else {
                    R.string.community_more_content_description
                },
            )
        view.findViewById<View>(R.id.community_create_post).apply {
            isVisible = !viewModel.notificationsOnly
            setOnClickListener { openCommunityEditor() }
        }
        view.findViewById<Button>(R.id.community_screen_more).setOnClickListener { viewModel.more() }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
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
        root.findViewById<View>(R.id.community_screen_progress).isVisible = state.isLoading
        root.findViewById<Button>(R.id.community_screen_more).apply {
            isVisible = state.hasMore || state.failedPage != null
            isEnabled = !state.isLoading
            setText(if (state.isLoading) R.string.social_loading else R.string.community_more_content_description)
        }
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
                    communityPostView(communityColumn(), post, post.id in state.busy, { viewModel.react(post, it) }) {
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
        val type =
            when (notification.type) {
                "comment" -> R.string.social_notification_comment
                "reply" -> R.string.social_notification_reply
                "post_like", "comment_like" -> R.string.social_notification_like
                "repost" -> R.string.social_notification_repost
                else -> R.string.social_notification_follow
            }
        val text =
            getString(
                R.string.social_notification_format,
                notification.actor?.fullName ?: getString(R.string.social_deleted_user),
                getString(type),
                communityTime(notification.createdAt),
            )
        return communityButton(text) {
            viewModel.read(notification) { latest ->
                if (!isResumed || !latest.isAvailable) return@read
                val postId = latest.postId
                if (postId != null) {
                    openCommunityPost(postId, latest.commentId)
                } else {
                    latest.actor?.let { openCommunityAuthor(it.id) }
                }
            }
        }.apply {
            isEnabled = notification.id !in state.busy
            alpha = if (notification.isAvailable) 1f else 0.55f
            if (notification.readAt == null) setTypeface(typeface, android.graphics.Typeface.BOLD)
            contentDescription =
                getString(
                    R.string.social_notification_status,
                    text,
                    getString(if (notification.readAt == null) R.string.social_unread else R.string.social_read),
                )
        }
    }
}
