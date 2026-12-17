package com.tangkinhcac.app.feature.community

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.model.CommunityNotification

internal fun Fragment.communityNotificationView(
    notification: CommunityNotification,
    busy: Boolean,
    onClick: () -> Unit,
): View {
    val row =
        LayoutInflater.from(requireContext()).inflate(
            R.layout.item_community_notification,
            communityColumn(),
            false,
        )
    val (message, icon) =
        when (notification.type) {
            "comment" -> R.string.social_notification_comment to R.drawable.ic_community_comment
            "reply" -> R.string.social_notification_reply to R.drawable.ic_community_comment
            "post_like", "comment_like" -> R.string.social_notification_like to R.drawable.ic_community_like_active
            "repost" -> R.string.social_notification_repost to R.drawable.ic_community_repost_active
            "follow" -> R.string.social_notification_follow to R.drawable.ic_community_follow
            else -> R.string.notification_generic to R.drawable.ic_community_notification
        }
    val actor = notification.actor?.fullName ?: getString(R.string.social_deleted_user)
    val text =
        SpannableStringBuilder(actor).apply {
            setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            append(" ").append(getString(message))
        }
    row.findViewById<TextView>(R.id.notification_message).text = text
    row.findViewById<TextView>(R.id.notification_time).text = communityTime(notification.createdAt)
    row.findViewById<View>(R.id.notification_unread_dot).isVisible = notification.readAt == null
    row.findViewById<View>(R.id.notification_unavailable).isVisible = !notification.isAvailable
    row.findViewById<ImageView>(R.id.notification_type_icon).setImageResource(icon)
    val avatar = row.findViewById<ImageView>(R.id.notification_avatar).apply { clipToOutline = true }
    communityImage(avatar, notification.actor?.avatarUrl, avatar = true)
    row.isActivated = notification.readAt == null
    row.isFocusable = true
    row.setOnClickListener { onClick() }
    row.isEnabled = !busy
    row.alpha = if (busy) 0.6f else 1f
    val description =
        getString(
            R.string.social_notification_format,
            actor,
            getString(message),
            communityTime(notification.createdAt),
        )
    row.contentDescription = getString(
        R.string.social_notification_status,
        description,
        getString(if (notification.readAt == null) R.string.social_unread else R.string.social_read),
    ) + if (notification.isAvailable) "" else " · ${getString(R.string.social_error_missing)}"
    row.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    (row as android.view.ViewGroup).descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
    return row
}
