package com.tangkinhcac.app.feature.community

import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.model.CommunityPost
import com.tangkinhcac.app.data.repository.CommunityReaction

internal fun Fragment.communityPostView(
    parent: LinearLayout,
    post: CommunityPost,
    busy: Boolean,
    react: (CommunityReaction) -> Unit,
    follows: CommunityFollowViewModel,
    viewerId: Long?,
    detail: Boolean = false,
    more: () -> Unit = { openCommunityPost(post.id) },
): View {
    val card =
        LayoutInflater.from(parent.context).inflate(
            if (detail) R.layout.view_community_post_header else R.layout.item_community_post,
            parent,
            false,
        )
    val author = card.findViewById<TextView>(R.id.community_post_author)
    author.text = post.author.fullName
    author.setOnClickListener { openCommunityAuthor(post.author.id) }
    communityImage(card.findViewById(R.id.community_post_avatar), post.author.avatarUrl, true)
    card.findViewById<View>(R.id.community_post_avatar).setOnClickListener { openCommunityAuthor(post.author.id) }
    communityFollowBadge(card.findViewById(R.id.community_post_follow), post.author, viewerId, follows)
    card.findViewById<TextView>(R.id.community_post_time).text = communityTime(post.createdAt)
    card.findViewById<TextView>(R.id.community_post_content).text = post.body
    card.findViewById<View>(R.id.community_post_more)?.setOnClickListener { more() }
    val images = card.findViewById<LinearLayout>(R.id.community_post_images)
    post.images.forEachIndexed { index, image ->
        val thumbnail =
            CommunityPostImageView(requireContext()).apply {
                layoutParams =
                    LinearLayout.LayoutParams(-1, -2).apply {
                        topMargin = dp(8)
                        bottomMargin = dp(2)
                    }
                contentDescription = getString(R.string.community_post_photo, index + 1, post.images.size)
                setOnClickListener { showCommunityImage(image.url) }
            }
        communityImage(thumbnail, image.url)
        images.addView(thumbnail)
    }
    card.findViewById<View>(R.id.community_post_tags).isVisible = post.book != null || post.topics.isNotEmpty()
    card.findViewById<TextView>(R.id.community_post_book_tag).apply {
        isVisible = post.book != null
        text = post.book?.title
    }
    card.findViewById<TextView>(R.id.community_post_request_tag).apply {
        isVisible = post.topics.isNotEmpty()
        text = post.topics.joinToString(" · ") { it.name }
    }

    fun action(
        id: Int,
        count: Int,
        selected: Boolean,
        icon: Int,
        activeIcon: Int,
        label: Int,
        reaction: CommunityReaction,
    ) {
        card.findViewById<TextView>(id).apply {
            text = getString(R.string.community_count_value, count)
            setCompoundDrawablesRelativeWithIntrinsicBounds(if (selected) activeIcon else icon, 0, 0, 0)
            setTextColor(
                ContextCompat.getColor(
                    context,
                    if (selected) R.color.community_accent else R.color.community_text_primary,
                ),
            )
            contentDescription = getString(R.string.social_action_count, getString(label), count)
            isEnabled = !busy && post.status == "published"
            setOnClickListener { react(reaction) }
        }
    }
    action(
        R.id.community_post_like_count,
        post.likeCount,
        post.isLiked,
        R.drawable.ic_community_like,
        R.drawable.ic_community_like_active,
        if (post.isLiked) R.string.community_action_unlike else R.string.community_action_like,
        CommunityReaction.LIKE,
    )
    action(
        R.id.community_post_repost_count,
        post.repostCount,
        post.isReposted,
        R.drawable.ic_community_repost,
        R.drawable.ic_community_repost_active,
        if (post.isReposted) R.string.community_action_undo_repost else R.string.community_action_repost,
        CommunityReaction.REPOST,
    )
    card.findViewById<View>(R.id.community_post_repost_count).isEnabled =
        !busy &&
        post.status == "published" &&
        post.visibility == "public"
    card.findViewById<TextView>(R.id.community_post_comment_count).apply {
        text = getString(R.string.community_count_value, post.commentCount)
        contentDescription = getString(R.string.community_comments_count, post.commentCount)
        setOnClickListener { openCommunityPost(post.id) }
    }
    card.findViewById<ImageView>(R.id.community_post_bookmark).apply {
        setImageResource(
            if (post.isSaved) R.drawable.ic_community_bookmark_active else R.drawable.ic_community_bookmark,
        )
        contentDescription =
            getString(
                if (post.isSaved) R.string.community_action_remove_bookmark else R.string.community_action_bookmark,
            )
        isEnabled = !busy && post.status == "published"
        setOnClickListener { react(CommunityReaction.SAVE) }
    }
    card.setOnClickListener { openCommunityPost(post.id) }
    return card
}
