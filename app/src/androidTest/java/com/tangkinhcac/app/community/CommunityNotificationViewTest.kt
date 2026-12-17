package com.tangkinhcac.app.community

import android.view.View
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.test.core.app.ActivityScenario
import com.tangkinhcac.app.MainActivity
import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.model.CommunityAuthor
import com.tangkinhcac.app.data.model.CommunityNotification
import com.tangkinhcac.app.feature.community.communityNotificationView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityNotificationViewTest {
    @Test
    fun unreadNotificationShowsActorAndOpensOnClick() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val fragment = Fragment()
                activity.supportFragmentManager
                    .beginTransaction()
                    .add(fragment, "notification-test")
                    .commitNow()
                var opened = false
                val row = fragment.communityNotificationView(notification(), busy = false) { opened = true }
                assertTrue(row.isActivated)
                assertEquals(View.VISIBLE, row.findViewById<View>(R.id.notification_unread_dot).visibility)
                assertEquals(View.GONE, row.findViewById<View>(R.id.notification_unavailable).visibility)
                assertTrue(row.findViewById<TextView>(R.id.notification_message).text.startsWith("Reader"))
                row.performClick()
                assertTrue(opened)
            }
        }
    }

    @Test
    fun readUnavailableNotificationExplainsMissingContentAndDisablesWhileBusy() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val fragment = Fragment()
                activity.supportFragmentManager
                    .beginTransaction()
                    .add(fragment, "notification-test")
                    .commitNow()
                val row =
                    fragment.communityNotificationView(
                        notification().copy(
                            actor = null,
                            type = "unknown",
                            readAt = "2026-12-17T09:00:00Z",
                            isAvailable = false,
                        ),
                        busy = true,
                    ) {}
                assertFalse(row.isActivated)
                assertFalse(row.isEnabled)
                assertEquals(View.GONE, row.findViewById<View>(R.id.notification_unread_dot).visibility)
                assertEquals(View.VISIBLE, row.findViewById<View>(R.id.notification_unavailable).visibility)
                assertTrue(row.contentDescription.contains(activity.getString(R.string.social_error_missing)))
                assertTrue(
                    row
                        .findViewById<TextView>(R.id.notification_message)
                        .text
                        .contains(activity.getString(R.string.notification_generic)),
                )
            }
        }
    }

    private fun notification() =
        CommunityNotification(
            id = 1,
            type = "comment",
            actor = CommunityAuthor(2, "reader", "Reader"),
            postId = 3,
            commentId = 4,
            isAvailable = true,
            createdAt = "2026-12-17T08:00:00Z",
            readAt = null,
        )
}
