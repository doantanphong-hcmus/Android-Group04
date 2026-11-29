package com.tangkinhcac.app.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class AudiobookRepositoryTest {
    private val fetchedAt = Instant.parse("2026-11-29T10:00:00Z").toEpochMilli()

    @Test
    fun `signed url is refreshed thirty seconds before the server expiry`() {
        val validUntil = AudiobookRepository.validUntil("2026-11-29T10:02:00Z", fetchedAt)

        assertEquals(fetchedAt + 90_000L, validUntil)
    }

    @Test
    fun `long lived signature is still capped at four minutes`() {
        val validUntil = AudiobookRepository.validUntil("2026-11-29T11:00:00Z", fetchedAt)

        assertEquals(fetchedAt + 240_000L, validUntil)
    }

    @Test
    fun `missing or unreadable expiry is treated as already stale`() {
        assertEquals(fetchedAt - 30_000L, AudiobookRepository.validUntil(null, fetchedAt))
        assertEquals(fetchedAt - 30_000L, AudiobookRepository.validUntil("soon", fetchedAt))
    }
}
