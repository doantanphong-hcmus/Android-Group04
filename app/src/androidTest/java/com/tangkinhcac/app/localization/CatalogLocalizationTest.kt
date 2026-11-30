package com.tangkinhcac.app.localization

import android.content.res.Configuration
import androidx.test.platform.app.InstrumentationRegistry
import com.tangkinhcac.app.R
import com.tangkinhcac.app.feature.library.LibrarySearchCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class CatalogLocalizationTest {
    @Test
    fun localizedSearchAndCountryFiltersKeepTheSameServerIds() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val queries = mapOf("vi" to "Tam Quốc", "zh" to "三国", "ko" to "삼국지", "ja" to "三国志")
        queries.forEach { (language, query) ->
            val resources =
                context
                    .createConfigurationContext(
                        Configuration(
                            context.resources.configuration,
                        ).apply { setLocale(Locale.forLanguageTag(language)) },
                    ).resources
            val books = LibrarySearchCatalog.books(resources)
            assertEquals(LibrarySearchCatalog.books.map { it.id }, books.map { it.id })
            assertEquals("tam-quoc-dien-nghia", LibrarySearchCatalog.search(query, resources).single().id)
            assertEquals("tam-quoc-dien-nghia", LibrarySearchCatalog.search("tam quoc", resources).single().id)
            val genreQuery = mapOf("vi" to "Trung Quốc lịch sử", "zh" to "中国 历史", "ko" to "중국 역사", "ja" to "中国 歴史")
            assertTrue(
                LibrarySearchCatalog.search(genreQuery.getValue(language), resources).any {
                    it.id ==
                        "tam-quoc-dien-nghia"
                },
            )
            val characterQuery = mapOf("vi" to "Gia Cát Lượng", "zh" to "诸葛亮", "ko" to "제갈량", "ja" to "諸葛亮")
            assertEquals(
                "tam-quoc-dien-nghia",
                LibrarySearchCatalog.search(characterQuery.getValue(language), resources).single().id,
            )
            assertEquals(
                setOf("truyen-ky-man-luc", "truyen-kieu", "hoang-le-nhat-thong-chi"),
                LibrarySearchCatalog
                    .filterBooks(
                        country = resources.getString(R.string.library_country_vietnam),
                        resources = resources,
                    ).map { it.id }
                    .toSet(),
            )
            if (language != "vi") {
                books.zip(LibrarySearchCatalog.books).forEach { (localized, original) ->
                    assertNotEquals(localized.id, original.synopsis, localized.synopsis)
                    assertNotEquals(localized.id, original.genres, localized.genres)
                }
            }
        }
    }
}
