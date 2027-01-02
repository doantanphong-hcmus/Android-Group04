package com.tangkinhcac.app.feature.article

import com.tangkinhcac.app.data.model.CommentReportReason
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentReportTest {
    @Test
    fun `other needs the reader's own words`() {
        assertFalse(canReport(null, "x"))
        assertTrue(canReport(CommentReportReason.SPAM, ""))
        assertFalse(canReport(CommentReportReason.OTHER, "  "))
        assertTrue(canReport(CommentReportReason.OTHER, "Lạc đề"))
        assertFalse(canReport(CommentReportReason.SPAM, "x".repeat(MAX_REPORT_DETAIL + 1)))
    }
}
