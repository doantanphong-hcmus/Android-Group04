package com.tangkinhcac.app.feature.community

import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.findNavController
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.model.CommunityNotification
import com.tangkinhcac.app.data.repository.CommunityFeed
import com.tangkinhcac.app.ui.applySystemBarPadding
import kotlinx.coroutines.launch

class CommunityFragment : Fragment(R.layout.fragment_community_screen) {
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
        if (parentFragment !is com.tangkinhcac.app.feature.home.HomeFragment) view.applySystemBarPadding()
        view.findViewById<View>(R.id.community_screen_back).apply {
            isVisible = arguments != null
            setOnClickListener { requireActivity().findNavController(R.id.main_nav_host).navigateUp() }
        }
        view.findViewById<View>(R.id.community_screen_menu).setOnClickListener {
            if (viewModel.notificationsOnly) viewModel.readAll() else openCommunityNotifications()
        }
        view.findViewById<View>(R.id.community_screen_menu).isVisible =
            parentFragment !is com.tangkinhcac.app.feature.home.HomeFragment
        view.findViewById<View>(R.id.community_screen_menu).contentDescription =
            getString(
                if (viewModel.notificationsOnly) {
                    R.string.social_read_all
                } else {
                    R.string.community_notification_content_description
                },
            )
        val controls = view.findViewById<LinearLayout>(R.id.community_screen_controls)
        if (!viewModel.notificationsOnly) bindControls(controls)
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
        rowsView?.adapter = null
        rowsView = null
        rowsAdapter = null
        previous = null
        super.onDestroyView()
    }

    private fun bindControls(controls: LinearLayout) {
        if (arguments?.getString("feed") != "AUTHOR") {
            val feeds =
                listOf(
                    CommunityFeed.PUBLIC,
                    CommunityFeed.DISCOVER,
                    CommunityFeed.FOLLOWING,
                    CommunityFeed.OWN,
                    CommunityFeed.DRAFTS,
                    CommunityFeed.SAVED,
                )
            val labels =
                listOf(
                    R.string.community_tab_timeline,
                    R.string.community_tab_explore,
                    R.string.community_tab_following,
                    R.string.social_own_posts,
                    R.string.community_create_save_draft,
                    R.string.social_saved,
                )
            controls.addView(
                communityButton(getString(R.string.social_feed)) {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.social_feed)
                        .setItems(labels.map(::getString).toTypedArray()) { _, index -> viewModel.select(feeds[index]) }
                        .show()
                },
            )
            val searchRow = communityRow()
            val query = communityInput(R.string.social_search)
            query.setSingleLine()
            query.imeOptions = EditorInfo.IME_ACTION_SEARCH
            query.setText(
                viewModel.state.value.key
                    .takeIf { viewModel.state.value.feed == CommunityFeed.SEARCH }
                    .orEmpty(),
            )
            searchRow.addView(query, LinearLayout.LayoutParams(0, -2, 1f))
            searchRow.addView(
                communityButton(getString(R.string.social_search)) {
                    viewModel.select(CommunityFeed.SEARCH, query.text.toString())
                },
            )
            query.setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEARCH) {
                    viewModel.select(CommunityFeed.SEARCH, query.text.toString())
                    true
                } else {
                    false
                }
            }
            controls.addView(searchRow)
        }
        val actions = communityRow()
        actions.addView(communityButton(getString(R.string.community_create_title)) { openCommunityEditor() })
        actions.addView(
            communityButton(getString(R.string.community_tab_topics)) {
                choosingTopic = true
                viewModel.loadTopics()
            },
        )
        actions.addView(communityButton(getString(R.string.social_refresh)) { viewModel.refresh() })
        controls.addView(HorizontalScrollView(requireContext()).apply { addView(actions) })
    }

    private fun render(
        root: View,
        state: CommunityFeedState,
    ) {
        root.findViewById<View>(R.id.community_screen_progress).isVisible = state.isLoading
        root.findViewById<Button>(R.id.community_screen_more).apply {
            isVisible = state.hasMore
            isEnabled = !state.isLoading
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
        communityStatus(root, state.error, !state.isLoading && state.posts.isEmpty() && state.notifications.isEmpty()) {
            viewModel.refresh()
        }
        if (previous?.posts != state.posts ||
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
        rowsAdapter?.submitList(rows)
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
