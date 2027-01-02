package com.tangkinhcac.app.feature.promotion

import com.tangkinhcac.app.feature.library.LibrarySearchCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PromotionMockDataTest {
    @Test
    fun `promotions end soonest first and sales lead to real books`() {
        val promotions = PromotionMockData.promotions
        assertEquals(promotions.sortedBy { it.daysLeft }, promotions)

        val bookIds = LibrarySearchCatalog.books.map { it.id }
        promotions.filter { it.code == null }.forEach {
            assertTrue(it.id, it.bookIds.isNotEmpty() && bookIds.containsAll(it.bookIds))
        }
    }
}
