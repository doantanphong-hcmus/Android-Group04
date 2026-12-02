package com.tangkinhcac.app.feature.community

import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.model.CommunityComment
import com.tangkinhcac.app.ui.applySystemBarPadding
import kotlinx.coroutines.launch

class CommunityPostDetailFragment : Fragment(R.layout.fragment_community_screen) {
    private val viewModel: CommunityDetailViewModel by viewModels {
        viewModelFactory {
            initializer {
                CommunityDetailViewModel(
                    communityApp.communityRepository,
                    communityApp.authRepository,
                    requireArguments().getLong(ARG_POST_ID),
                )
            }
        }
    }
    private var previous: CommunityDetailState? = null
    private var focusedComment = false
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
        view.applySystemBarPadding()
        view.findViewById<TextView>(R.id.community_screen_title).setText(R.string.community_discussion_title)
        view.findViewById<View>(R.id.community_screen_back).setOnClickListener { findNavController().navigateUp() }
        view.findViewById<View>(R.id.community_screen_menu).setOnClickListener { postMenu() }
        view.findViewById<Button>(R.id.community_screen_more).setOnClickListener { viewModel.moreComments() }
        val controls = view.findViewById<LinearLayout>(R.id.community_screen_controls)
        controls.addView(communityButton(getString(R.string.social_refresh)) { viewModel.refresh() })
        val footer = view.findViewById<LinearLayout>(R.id.community_screen_footer)
        val replyLabel = communityButton("") { viewModel.cancelReply() }
        footer.addView(replyLabel)
        val input = communityInput(R.string.community_comment_hint, true, 2000)
        input.id = R.id.community_comment_input
        input.maxLines = 4
        input.imeOptions = EditorInfo.IME_ACTION_SEND
        input.setText(viewModel.state.value.input)
        input.doAfterTextChanged { viewModel.input(it.toString()) }
        val line = communityRow()
        line.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        val submit = communityButton(getString(R.string.social_send)) { viewModel.submitComment() }
        line.addView(submit)
        footer.addView(line)
        input.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEND) {
                viewModel.submitComment()
                true
            } else {
                false
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    if (state.isDeleted) {
                        if (findNavController().currentDestination?.id ==
                            R.id.communityPostDetailFragment
                        ) {
                            findNavController().navigateUp()
                        }
                        return@collect
                    }
                    if (input.text.toString() != state.input) input.setText(state.input)
                    input.isEnabled = "submit" !in state.busy
                    submit.isEnabled = "submit" !in state.busy && state.input.isNotBlank()
                    footer.isVisible = state.post?.status == "published"
                    replyLabel.isVisible = state.replyTo != null || state.editing != null
                    replyLabel.text =
                        if (state.editing != null) {
                            getString(R.string.social_editing)
                        } else {
                            getString(
                                R.string.social_replying,
                                state.replyTo
                                    ?.author
                                    ?.fullName
                                    .orEmpty(),
                            )
                        }
                    render(view, state)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    override fun onDestroyView() {
        rowsView?.adapter = null
        rowsView = null
        rowsAdapter = null
        previous = null
        super.onDestroyView()
    }

    private fun render(
        root: View,
        state: CommunityDetailState,
    ) {
        root.findViewById<View>(R.id.community_screen_progress).isVisible = state.isLoading || state.commentsLoading
        root.findViewById<Button>(R.id.community_screen_more).apply {
            isVisible = state.hasMore
            isEnabled = !state.commentsLoading
        }
        communityStatus(root, state.error, false) { viewModel.refresh() }
        if (previous?.post != state.post ||
            previous?.thread != state.thread ||
            previous?.busy != state.busy ||
            previous?.userId != state.userId
        ) {
            val rows = mutableListOf<CommunityRow>()
            state.post?.let { post ->
                rows.add(
                    CommunityRow("post", listOf(post, "post" in state.busy)) {
                        communityPostView(
                            communityColumn(),
                            post,
                            "post" in state.busy,
                            viewModel::react,
                            ::postMenu,
                        ).apply {
                            setOnClickListener(null)
                            findViewById<View>(R.id.community_post_comment_count).setOnClickListener {
                                root.findViewById<EditText>(R.id.community_comment_input).requestFocus()
                            }
                        }
                    },
                )
                rows.add(
                    CommunityRow("comment-title", listOf(post.commentCount)) {
                        communityLabel(getString(R.string.community_comments_count, post.commentCount), true)
                    },
                )
            }
            val target = arguments?.getLong("comment_id")
            state.thread.rows().forEach { (comment, depth) ->
                rows.add(
                    CommunityRow(
                        "comment:${comment.id}",
                        listOf(
                            comment,
                            depth,
                            state.userId,
                            state.busy,
                            comment.id in state.thread.moreReplies,
                        ),
                    ) {
                        commentView(comment, depth, state).apply {
                            if (comment.id == target) setBackgroundResource(R.color.profile_panel)
                        }
                    },
                )
            }
            rowsAdapter?.submitList(rows) {
                val position = rows.indexOfFirst { it.key == "comment:$target" }
                if (!focusedComment && position >= 0) {
                    focusedComment = true
                    rowsView?.scrollToPosition(position)
                }
            }
        }
        previous = state
    }

    private fun commentView(
        comment: CommunityComment,
        depth: Int,
        state: CommunityDetailState,
    ): View {
        val column = communityColumn().apply { setPadding(dp(12 + depth.coerceAtMost(3) * 14), dp(8), dp(12), dp(8)) }
        val name = comment.author?.fullName ?: getString(R.string.social_deleted_user)
        column.addView(
            communityLabel(getString(R.string.social_author_time, name, communityTime(comment.createdAt)), true).apply {
                if (comment.author != null) setOnClickListener { openCommunityAuthor(comment.author.id) }
            },
        )
        comment.replyToAuthor?.let { column.addView(communityLabel(getString(R.string.social_replying, it.fullName))) }
        column.addView(
            communityLabel(
                if (comment.isDeleted) getString(R.string.social_deleted_comment) else comment.body.orEmpty(),
            ),
        )
        val actions = communityRow()
        val busy = "comment:${comment.id}" in state.busy
        if (!comment.isDeleted) {
            actions.addView(
                communityButton(
                    getString(
                        R.string.social_action_count,
                        getString(
                            if (comment.isLiked) R.string.social_unlike else R.string.social_like,
                        ),
                        comment.likeCount,
                    ),
                ) {
                    viewModel.like(comment)
                }.apply { isEnabled = !busy },
            )
            actions.addView(
                communityButton(getString(R.string.social_reply)) {
                    viewModel.reply(comment)
                    requireView().findViewById<EditText>(R.id.community_comment_input).requestFocus()
                },
            )
            if (comment.author?.id == state.userId) {
                actions.addView(
                    communityButton(getString(R.string.social_edit)) { viewModel.edit(comment) }.apply {
                        isEnabled =
                            !busy
                    },
                )
                actions.addView(
                    communityButton(getString(R.string.social_delete)) {
                        communityConfirm(R.string.social_delete_comment_confirm) { viewModel.deleteComment(comment) }
                    }.apply { isEnabled = !busy },
                )
            }
        }
        if (comment.id in state.thread.moreReplies) {
            actions.addView(
                communityButton(getString(R.string.social_more_replies)) { viewModel.replies(comment.id) }
                    .apply { isEnabled = "replies:${comment.id}" !in state.busy },
            )
        }
        column.addView(HorizontalScrollView(requireContext()).apply { addView(actions) })
        return column
    }

    private fun postMenu() {
        val current = viewModel.state.value
        val post = current.post ?: return
        if (post.author.id != current.userId) {
            openCommunityAuthor(post.author.id)
            return
        }
        MaterialAlertDialogBuilder(
            requireContext(),
        ).setItems(arrayOf(getString(R.string.social_edit), getString(R.string.social_delete))) { _, index ->
            if (index == 0) {
                openCommunityEditor(post.id)
            } else {
                communityConfirm(R.string.social_delete_post_confirm) { viewModel.deletePost() }
            }
        }.show()
    }

    companion object {
        const val ARG_POST_ID = "post_id"
    }
}
