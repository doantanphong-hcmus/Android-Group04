package com.tangkinhcac.app.feature.library

import com.tangkinhcac.app.data.model.IsbnLookup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IsbnReviewHtmlTest {
    private val labels =
        listOf(
            "intro",
            "reviews",
            "praise",
            "criticism",
            "edition_notes",
            "limitations",
            "verbatim",
            "abridged",
            "translated",
            "translated_abridged",
            "ai_inference",
            "not_found",
            "no_reviews",
            "editorial_review",
            "reader_review",
            "publisher_description",
            "book_metadata",
        ).associateWith { it }
    private val colors =
        listOf("background", "surface", "text", "muted", "accent", "border", "panel")
            .associateWith { "#352B25" }
    private val result =
        IsbnLookup(
            "9780306406157",
            IsbnLookup.Book("<script>Book</script>", listOf("Author"), null, null, "Second edition"),
            null,
            listOf("verbatim", "abridged", "translated", "translated_abridged").map {
                IsbnLookup.Review("<img src=x onerror=alert(1)>", it, "review")
            },
            emptyList(),
            emptyList(),
            emptyList(),
            listOf("Limited coverage"),
            listOf(IsbnLookup.Source("review", "Review site", "Reader", "reader_review")),
        )

    @Test fun `result escapes external text and distinguishes four review transformations`() {
        val html = IsbnReviewHtml.render(result, labels, colors)
        assertEquals(4, "<article>".toRegex().findAll(html).count())
        assertEquals(1, "<blockquote>".toRegex().findAll(html).count())
        assertTrue(html.contains("&lt;img src=x onerror=alert(1)&gt;"))
        assertTrue(html.contains("&lt;script&gt;Book&lt;/script&gt;"))
        assertTrue(html.contains("Reader"))
        assertTrue(html.contains("Second edition"))
        assertTrue(html.contains("Limited coverage"))
        assertFalse(html.contains("<script>"))
        assertFalse(html.contains("<img"))
        assertFalse(html.contains("href="))
        assertFalse(html.contains("<h2>criticism</h2>"))
    }

    @Test fun `missing reviews and missing book are distinct states`() {
        val noReviews = IsbnReviewHtml.render(result.copy(reviews = emptyList()), labels, colors)
        assertTrue(noReviews.contains("no_reviews"))
        assertFalse(noReviews.contains("not_found"))
        val notFound = IsbnReviewHtml.render(result.copy(book = null, reviews = emptyList()), labels, colors)
        assertTrue(notFound.contains("not_found"))
        assertFalse(notFound.contains("no_reviews"))
        assertTrue(notFound.contains("Limited coverage"))
    }

    @Test fun `ISBN validation accepts check digits and rejects arbitrary barcode payloads`() {
        assertEquals("9786045364673", IsbnLookupViewModel.normalizeIsbn("978-604-536-467-3"))
        assertEquals("080442957X", IsbnLookupViewModel.normalizeIsbn("080442957x"))
        listOf("9786045364674", "1234567890128", "demo-not-an-isbn", "", "123X567890").forEach {
            assertEquals(null, IsbnLookupViewModel.normalizeIsbn(it))
        }
    }
}
