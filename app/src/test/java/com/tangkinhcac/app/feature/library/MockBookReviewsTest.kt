package com.tangkinhcac.app.feature.library

import org.junit.Assert.assertNotEquals
import org.junit.Test

class MockBookReviewsTest {
    @Test
    fun everyCatalogBookHasTwoDistinctSampleComments() {
        LibrarySearchCatalog.books.forEach { book ->
            assertNotEquals(book.id, MockBookReviews.first(book.id), MockBookReviews.second(book.id))
        }
    }
}
