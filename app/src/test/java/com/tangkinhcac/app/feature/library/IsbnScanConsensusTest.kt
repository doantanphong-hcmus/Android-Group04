package com.tangkinhcac.app.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IsbnScanConsensusTest {
    private val expected = "9786045364673"
    private val mistaken = "9786045333037"

    @Test fun `one valid but incorrect reading never triggers lookup`() {
        val consensus = IsbnScanConsensus()
        assertNull(consensus.observe(listOf(mistaken), 0))
        listOf(100L, 200L).forEach { assertNull(consensus.observe(listOf(expected), it)) }
        assertEquals(expected, consensus.observe(listOf(expected), 300))
        assertNull(consensus.observe(listOf(expected), 700))
    }

    @Test fun `alternating ISBNs cannot accumulate confidence`() {
        val consensus = IsbnScanConsensus()
        repeat(20) { index ->
            val code = if (index % 2 == 0) expected else mistaken
            assertNull(consensus.observe(listOf(code), index * 150L))
        }
    }

    @Test fun `duplicate frames and short bursts are insufficient`() {
        val consensus = IsbnScanConsensus()
        repeat(10) { assertNull(consensus.observe(listOf(expected), 0)) }
        assertNull(consensus.observe(listOf(expected), 150))
        assertEquals(expected, consensus.observe(listOf(expected), 300))
        consensus.reset()
        listOf(0L, 10L, 20L, 30L).forEach { assertNull(consensus.observe(listOf(expected), it)) }
        assertEquals(expected, consensus.observe(listOf(expected), 180))
    }

    @Test fun `brief unreadable frames are tolerated but stale readings expire`() {
        val consensus = IsbnScanConsensus()
        assertNull(consensus.observe(listOf(expected), 0))
        assertNull(consensus.observe(emptyList(), 75))
        assertNull(consensus.observe(listOf(expected), 150))
        assertEquals(expected, consensus.observe(listOf(expected), 300))
        consensus.reset()
        listOf(0L, 150L, 1500L, 1650L).forEach {
            assertNull(consensus.observe(listOf(expected), it))
        }
        assertEquals(expected, consensus.observe(listOf(expected), 1800))
    }

    @Test fun `multiple ISBNs clear prior agreement instead of selecting the first`() {
        val consensus = IsbnScanConsensus()
        assertNull(consensus.observe(listOf(expected), 0))
        assertNull(consensus.observe(listOf(expected), 150))
        assertNull(consensus.observe(listOf(expected, mistaken), 300))
        listOf(450L, 600L).forEach { assertNull(consensus.observe(listOf(expected), it)) }
        assertEquals(expected, consensus.observe(listOf(expected), 750))
    }

    @Test fun `camera resets and backwards timestamps discard old confidence`() {
        val consensus = IsbnScanConsensus()
        listOf(1000L, 1150L).forEach { assertNull(consensus.observe(listOf(expected), it)) }
        assertNull(consensus.observe(listOf(expected), 0))
        assertNull(consensus.observe(listOf(expected), 150))
        consensus.reset()
        listOf(300L, 450L).forEach { assertNull(consensus.observe(listOf(expected), it)) }
        assertEquals(expected, consensus.observe(listOf(expected), 600))
    }

    @Test fun `independent agreement takes fast path but never accepts one frame`() {
        val consensus = IsbnScanConsensus()
        assertNull(consensus.observe(listOf(expected), 0, corroborated = true))
        repeat(5) { assertNull(consensus.observe(listOf(expected), 0, corroborated = true)) }
        assertNull(consensus.observe(listOf(expected), 50, corroborated = true))
        assertEquals(expected, consensus.observe(listOf(expected), 80, corroborated = true))
        assertNull(consensus.observe(listOf(expected), 160, corroborated = true))
    }

    @Test fun `decoder disagreement clears fast path confidence`() {
        val consensus = IsbnScanConsensus()
        assertNull(consensus.observe(listOf(mistaken), 0, corroborated = true))
        assertNull(consensus.observe(listOf(expected, mistaken), 80))
        assertNull(consensus.observe(listOf(expected), 160, corroborated = true))
        assertEquals(expected, consensus.observe(listOf(expected), 240, corroborated = true))
    }

    @Test fun `missing independent decode does not indefinitely block stable ML readings`() {
        val consensus = IsbnScanConsensus()
        assertNull(consensus.observe(listOf(expected), 0))
        assertNull(consensus.observe(emptyList(), 40))
        assertNull(consensus.observe(listOf(expected), 90))
        assertEquals(expected, consensus.observe(listOf(expected), 180))
    }

    @Test fun `invalid checksums and non ISBN barcodes cannot become candidates`() {
        val consensus = IsbnScanConsensus()
        listOf("9786045364674", "1234567890128", "080442957X", "not-an-isbn").forEach { code ->
            listOf(0L, 150L, 300L, 450L, 600L).forEach { assertNull(consensus.observe(listOf(code), it)) }
            consensus.reset()
        }
    }
}
