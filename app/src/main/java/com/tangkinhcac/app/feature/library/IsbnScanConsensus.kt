package com.tangkinhcac.app.feature.library

/** A checksum-valid reading is only a candidate until independent frames agree. */
internal class IsbnScanConsensus {
    private var candidate: String? = null
    private var firstSeen = 0L
    private var lastSeen = 0L
    private var lastFrame = Long.MIN_VALUE
    private var count = 0
    private var corroboratedCount = 0
    private var delivered = false

    fun observe(
        codes: List<String>,
        timestampMs: Long,
        corroborated: Boolean = false,
    ): String? {
        if (delivered || timestampMs == lastFrame) return null
        if (timestampMs < lastFrame) reset()
        lastFrame = timestampMs
        val valid = codes.filter { it.length == 13 && IsbnLookupViewModel.normalizeIsbn(it) == it }.distinct()
        if (valid.size != 1) {
            if (valid.size > 1 || timestampMs - lastSeen > MAX_GAP_MS) clearCandidate()
            return null
        }
        val code = valid.single()
        if (code != candidate || timestampMs - lastSeen > MAX_GAP_MS) {
            candidate = code
            firstSeen = timestampMs
            count = 0
            corroboratedCount = 0
        }
        lastSeen = timestampMs
        count++
        if (corroborated) corroboratedCount++
        val independentlyConfirmed = corroboratedCount >= 2 && timestampMs - firstSeen >= 80L
        val stableReading = count >= 3 && timestampMs - firstSeen >= 180L
        if (!independentlyConfirmed && !stableReading) return null
        delivered = true
        return code
    }

    fun reset() {
        clearCandidate()
        lastFrame = Long.MIN_VALUE
        delivered = false
    }

    private fun clearCandidate() {
        candidate = null
        count = 0
        corroboratedCount = 0
    }

    private companion object {
        const val MAX_GAP_MS = 1000L
    }
}
