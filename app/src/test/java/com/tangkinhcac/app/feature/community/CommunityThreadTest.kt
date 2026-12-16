package com.tangkinhcac.app.feature.community

import com.tangkinhcac.app.data.model.CommunityComment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CommunityThreadTest {
    @Test fun `overlapping preview and reply pages do not duplicate nested comments`() {
        val reply = CommunityComment(2, 42, 1, body = "Reply")
        val nested = CommunityComment(3, 42, 2, body = "Nested reply")
        val root = CommunityComment(1, 42, body = "Root", replyCount = 2, replies = listOf(reply))
        val thread =
            CommunityThread()
                .merge(listOf(root))
                .merge(listOf(reply.copy(replyCount = 1, replies = listOf(nested))), 1, 1, true)
                .merge(listOf(CommunityComment(4, 42, 1, body = "Later reply")), 1, 2, false)
        assertEquals(listOf(1L, 2L, 3L, 4L), thread.rows().map { it.first.id })
        assertEquals(listOf(0, 1, 2, 1), thread.rows().map { it.second })
        assertFalse(1L in thread.moreReplies)
    }

    @Test fun `malformed cycles cannot loop forever while rendering`() {
        val comments = mapOf(1L to CommunityComment(1, 42), 2L to CommunityComment(2, 42, 1))
        val thread = CommunityThread(listOf(1), comments, mapOf(1L to listOf(2), 2L to listOf(1)))
        assertEquals(listOf(1L, 2L), thread.rows().map { it.first.id })
    }
}
