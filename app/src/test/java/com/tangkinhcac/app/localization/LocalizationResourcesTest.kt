package com.tangkinhcac.app.localization

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LocalizationResourcesTest {
    private val resources = File("src/main/res")

    @Test
    fun `every supported language covers all translatable strings with matching format arguments`() {
        val defaults = strings("values")
        val required = defaults.filterValues { it.getAttribute("translatable") != "false" }
        listOf("zh", "ko", "ja").forEach { locale ->
            val translated = strings("values-$locale")
            assertEquals("Translation coverage for $locale", required.keys, translated.keys)
            required.forEach { (name, original) ->
                val value = translated.getValue(name).textContent
                assertTrue("Empty translation: $locale/$name", value.isNotBlank())
                assertEquals(
                    "Format arguments: $locale/$name",
                    placeholders(original.textContent),
                    placeholders(value),
                )
            }
        }
    }

    @Test
    fun `locale configuration contains the four supported languages in display order`() {
        val document =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(File(resources, "xml/locales_config.xml"))
        val locales = document.getElementsByTagName("locale")
        assertEquals(
            listOf("vi", "zh", "ko", "ja"),
            (0 until locales.length).map { (locales.item(it) as Element).getAttribute("android:name") },
        )
    }

    private fun strings(directory: String): Map<String, Element> {
        val entries =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(File(resources, "$directory/strings.xml"))
                .getElementsByTagName("string")
        val elements = (0 until entries.length).map { entries.item(it) as Element }
        val result = elements.associateBy { it.getAttribute("name") }
        assertEquals("Duplicate string names: $directory", elements.size, result.size)
        return result
    }

    private fun placeholders(value: String): List<String> =
        Regex("%[0-9]+\\$[a-zA-Z]")
            .findAll(value)
            .map { it.value }
            .sorted()
            .toList()
}
