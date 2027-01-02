package com.tangkinhcac.app.feature.article

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun `table of contents follows word count`() {
        val short = ArticleMarkup.parse("## A\nmột hai\n## B\nba")
        assertTrue(ArticleMarkup.tableOfContents(short).isEmpty())
        val long = ArticleMarkup.parse("## A\n" + "chữ ".repeat(600) + "\n## B\n" + "chữ ".repeat(600))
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
}
