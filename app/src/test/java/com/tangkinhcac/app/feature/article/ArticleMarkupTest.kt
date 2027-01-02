package com.tangkinhcac.app.feature.article

import com.google.gson.JsonParser
import com.tangkinhcac.app.feature.library.LibrarySearchCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ArticleMarkupTest {
    @Test
    fun `parse reads every block and merges consecutive quote and list lines`() {
        val blocks =
            ArticleMarkup.parse(
                """
                ## Mở đầu
                Đoạn **đậm** và *nghiêng*.

                > dòng một
                > dòng hai
                - a
                - b
                1. một
                2. hai
                ---
                ### Nhỏ
                ![Chú thích](tay-du-ky.jpg)
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                ArticleBlock.Heading(2, "Mở đầu"),
                ArticleBlock.Paragraph("Đoạn **đậm** và *nghiêng*."),
                ArticleBlock.Quote("dòng một\ndòng hai"),
                ArticleBlock.BulletList(listOf("a", "b")),
                ArticleBlock.NumberedList(listOf("một", "hai")),
                ArticleBlock.Divider,
                ArticleBlock.Heading(3, "Nhỏ"),
                ArticleBlock.Image("tay-du-ky.jpg", "Chú thích"),
            ),
            blocks,
        )
    }

    @Test
    fun `inline keeps only http links and drops markers`() {
        assertEquals(
            listOf(
                InlineRun("a "),
                InlineRun("b", bold = true),
                InlineRun(" "),
                InlineRun("c", italic = true),
                InlineRun(" "),
                InlineRun("wiki", url = "https://vi.wikipedia.org"),
            ),
            ArticleMarkup.inline("a **b** *c* [wiki](https://vi.wikipedia.org)"),
        )
        assertEquals("[x](javascript:alert(1))", ArticleMarkup.plain("[x](javascript:alert(1))"))
        assertTrue(!ArticleMarkup.isSafeUrl("javascript:alert(1)"))
        // A path outside the image store must stay a paragraph, never a file lookup.
        assertTrue(ArticleMarkup.parse("![x](../secret.jpg)").single() is ArticleBlock.Paragraph)
    }

    @Test
    fun `editor edits toggle prefixes wrap selections and insert lines`() {
        assertEquals(MarkupEdit("## Tựa\nb", 6), ArticleMarkup.toggleLinePrefix("> Tựa\nb", 2, 2, "## "))
        assertEquals("Tựa\nb", ArticleMarkup.toggleLinePrefix("## Tựa\nb", 3, 3, "## ").text)
        assertEquals("- a\n- b", ArticleMarkup.toggleLinePrefix("a\nb", 0, 3, "- ").text)
        assertEquals(MarkupEdit("x **yz**", 4, 6), ArticleMarkup.wrap("x yz", 2, 4, "**"))
        assertEquals(MarkupEdit("****", 2), ArticleMarkup.wrap("", 0, 0, "**"))
        assertEquals("ab\n---\ncd", ArticleMarkup.insertLine("abcd", 2, "---").text)
        assertEquals("[go](https://a.b)", ArticleMarkup.link("go", 0, 2, "https://a.b").text)
    }

    @Test
    fun `reading time and table of contents follow word count`() {
        val short = ArticleMarkup.parse("## A\nmột hai\n## B\nba")
        assertEquals(1, ArticleMarkup.readingMinutes(short))
        assertTrue(ArticleMarkup.tableOfContents(short).isEmpty())
        val long = ArticleMarkup.parse("## A\n" + "chữ ".repeat(600) + "\n## B\n" + "chữ ".repeat(600))
        assertEquals(7, ArticleMarkup.readingMinutes(long))
        assertEquals(2, ArticleMarkup.tableOfContents(long).size)
    }

    @Test
    fun `pictures are found and renamed only on their own line`() {
        val body = "Xem ![](a.jpg) nhé\n  ![Bìa](b.png)\n![](c.webp)\n![](b.png)"
        assertEquals(listOf("b.png", "c.webp"), ArticleMarkup.imageNames(body))
        assertEquals(
            "Xem ![](a.jpg) nhé\n![Bìa](x.png)\n![](c.webp)\n![](x.png)",
            ArticleMarkup.renameImages(body, mapOf("a.jpg" to "y.jpg", "b.png" to "x.png")),
        )
    }

    @Test
    fun `seed articles are unique, reference known pictures, and several get a table of contents`() {
        val seed = JsonParser.parseString(File("src/main/res/raw/articles_seed.json").readText()).asJsonArray
        val articles = seed.map { it.asJsonObject }
        val ids = articles.map { it["id"].asString }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(articles.size >= 12)
        val books = LibrarySearchCatalog.books.map { it.id }.toSet()
        var withContents = 0
        articles.forEach { article ->
            val blocks = ArticleMarkup.parse(article["body"].asString)
            blocks.filterIsInstance<ArticleBlock.Image>().forEach { image ->
                assertTrue(image.file, image.file.removeSuffix(".jpg") in books)
            }
            article["cover_file"]?.asString?.let { assertTrue(it, it.removeSuffix(".jpg") in books) }
            if (ArticleMarkup.tableOfContents(blocks).isNotEmpty()) withContents++
        }
        assertTrue("articles with a table of contents: $withContents", withContents >= 3)
    }
}
