package com.tangkinhcac.app.feature.article

import com.tangkinhcac.app.data.model.ArticleComment
import com.tangkinhcac.app.data.model.CommentReportReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentRankingTest {
    @Test
    fun `score matches the Wilson lower bound`() {
        assertEquals(0.0, commentScore(0, 0), 0.0)
        assertEquals(0.21, commentScore(1, 0), 0.01)
        assertEquals(0.72, commentScore(10, 0), 0.01)
        assertEquals(0.31, commentScore(6, 4), 0.01)
        assertEquals(0.50, commentScore(60, 40), 0.01)
        assertEquals(0.57, commentScore(600, 400), 0.01)
    }

    @Test
    fun `many agreeing votes beat a few, and your own comments come first`() {
        val ranked =
            rankComments(
                listOf(
                    comment("one-like", likes = 1, createdAt = 9),
                    comment("divisive", likes = 100, dislikes = 90),
                    comment("loved", likes = 99, dislikes = 1),
                    comment("unvoted", createdAt = 5),
                    comment("disliked", dislikes = 3, createdAt = 8),
                    comment("mine-old", mine = true, createdAt = 1),
                    comment("mine-new", mine = true, createdAt = 2),
                ),
            )
        assertEquals(
            listOf("mine-new", "mine-old", "loved", "divisive", "one-like", "unvoted", "disliked"),
            ranked.map { it.id },
        )
    }

    @Test
    fun `other needs the reader's own words`() {
        assertFalse(canReport(null, "x"))
        assertTrue(canReport(CommentReportReason.SPAM, ""))
        assertFalse(canReport(CommentReportReason.OTHER, "  "))
        assertTrue(canReport(CommentReportReason.OTHER, "Lạc đề"))
        assertFalse(canReport(CommentReportReason.SPAM, "x".repeat(MAX_REPORT_DETAIL + 1)))
    }

    private fun comment(
        id: String,
        likes: Int = 0,
        dislikes: Int = 0,
        mine: Boolean = false,
        createdAt: Long = 0,
    ) = ArticleComment(id, "A", "B", createdAt, mine, likes, dislikes)
}
