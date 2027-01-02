package com.tangkinhcac.app.feature.article

import kotlin.math.ceil

/**
 * Article bodies are stored as line-based markup: every line is one block, and the editor toolbar writes the
 * markers so nobody has to type them on a phone keyboard.
 */
internal sealed interface ArticleBlock {
    data class Heading(
        val level: Int,
        val text: String,
    ) : ArticleBlock

    data class Paragraph(
        val text: String,
    ) : ArticleBlock

    data class Quote(
        val text: String,
    ) : ArticleBlock

    data class BulletList(
        val items: List<String>,
    ) : ArticleBlock

    data class NumberedList(
        val items: List<String>,
    ) : ArticleBlock

    data object Divider : ArticleBlock

    data class Image(
        val file: String,
        val caption: String,
    ) : ArticleBlock
}

internal data class InlineRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val url: String? = null,
)

internal data class MarkupEdit(
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int = selectionStart,
)

internal object ArticleMarkup {
    const val WORDS_PER_MINUTE = 200
    const val TABLE_OF_CONTENTS_MIN_WORDS = 1000

    private val numbered = Regex("""^\d+\.\s+""")
    val imagePattern = Regex("""^!\[([^\]]*)]\(([A-Za-z0-9_-]+\.(?:jpg|png|webp))\)$""")
    val inlinePattern = Regex("""\*\*(.+?)\*\*|\*(.+?)\*|\[([^\]]+)]\((https?://[^\s)]+)\)""")
    val blockPrefix = Regex("""^(#{2,3}\s+|>\s?|-\s+|\d+\.\s+)""")

    fun parse(body: String): List<ArticleBlock> {
        val blocks = mutableListOf<ArticleBlock>()
        body.lines().map(String::trim).filter(String::isNotEmpty).forEach { line ->
            val last = blocks.lastOrNull()
            when {
                line.startsWith("### ") -> blocks += ArticleBlock.Heading(3, line.drop(4).trim())
                line.startsWith("## ") -> blocks += ArticleBlock.Heading(2, line.drop(3).trim())
                line.startsWith(">") -> {
                    val text = line.drop(1).trim()
                    if (last is ArticleBlock.Quote) {
                        blocks[blocks.lastIndex] = ArticleBlock.Quote(last.text + "\n" + text)
                    } else {
                        blocks += ArticleBlock.Quote(text)
                    }
                }
                line.startsWith("- ") -> {
                    val item = line.drop(2).trim()
                    if (last is ArticleBlock.BulletList) {
                        blocks[blocks.lastIndex] = ArticleBlock.BulletList(last.items + item)
                    } else {
                        blocks += ArticleBlock.BulletList(listOf(item))
                    }
                }
                numbered.containsMatchIn(line) -> {
                    val item = line.replace(numbered, "")
                    if (last is ArticleBlock.NumberedList) {
                        blocks[blocks.lastIndex] = ArticleBlock.NumberedList(last.items + item)
                    } else {
                        blocks += ArticleBlock.NumberedList(listOf(item))
                    }
                }
                line == "---" -> blocks += ArticleBlock.Divider
                else -> {
                    val match = imagePattern.matchEntire(line)
                    blocks +=
                        if (match != null) {
                            ArticleBlock.Image(match.groupValues[2], match.groupValues[1])
                        } else {
                            ArticleBlock.Paragraph(line)
                        }
                }
            }
        }
        return blocks
    }

    fun inline(text: String): List<InlineRun> {
        val runs = mutableListOf<InlineRun>()
        var position = 0
        inlinePattern.findAll(text).forEach { match ->
            if (match.range.first > position) runs += InlineRun(text.substring(position, match.range.first))
            val (bold, italic, label, url) = match.destructured
            runs +=
                when {
                    bold.isNotEmpty() -> InlineRun(bold, bold = true)
                    italic.isNotEmpty() -> InlineRun(italic, italic = true)
                    else -> InlineRun(label, url = url)
                }
            position = match.range.last + 1
        }
        if (position < text.length) runs += InlineRun(text.substring(position))
        return runs
    }

    fun plain(text: String): String = inline(text).joinToString("") { it.text }

    fun plainText(blocks: List<ArticleBlock>): String =
        blocks.joinToString("\n") { block ->
            when (block) {
                is ArticleBlock.Heading -> plain(block.text)
                is ArticleBlock.Paragraph -> plain(block.text)
                is ArticleBlock.Quote -> plain(block.text)
                is ArticleBlock.BulletList -> block.items.joinToString("\n", transform = ::plain)
                is ArticleBlock.NumberedList -> block.items.joinToString("\n", transform = ::plain)
                is ArticleBlock.Image -> block.caption
                ArticleBlock.Divider -> ""
            }
        }

    fun wordCount(blocks: List<ArticleBlock>): Int = plainText(blocks).split(Regex("""\s+""")).count(String::isNotBlank)

    fun readingMinutes(blocks: List<ArticleBlock>): Int =
        maxOf(1, ceil(wordCount(blocks) / WORDS_PER_MINUTE.toDouble()).toInt())

    fun excerpt(blocks: List<ArticleBlock>): String =
        blocks
            .firstNotNullOfOrNull { (it as? ArticleBlock.Paragraph)?.let { paragraph -> plain(paragraph.text) } }
            .orEmpty()

    /** The pictures of the body, in order and without repeats. */
    fun imageNames(body: String): List<String> =
        body.lines().mapNotNull { imagePattern.matchEntire(it.trim())?.groupValues?.get(2) }.distinct()

    /** Points picture lines at new file names; names missing from [names] stay. */
    fun renameImages(
        body: String,
        names: Map<String, String>,
    ): String =
        body.lines().joinToString("\n") { line ->
            val image = imagePattern.matchEntire(line.trim()) ?: return@joinToString line
            val (caption, file) = image.destructured
            "![$caption](${names[file] ?: file})"
        }

    /** Long articles get a table of contents (NN/g treats 1,000+ words as long-form). */
    fun tableOfContents(blocks: List<ArticleBlock>): List<ArticleBlock.Heading> {
        val headings = blocks.filterIsInstance<ArticleBlock.Heading>()
        return if (headings.size >= 2 && wordCount(blocks) >= TABLE_OF_CONTENTS_MIN_WORDS) headings else emptyList()
    }

    /** Toggles a block marker on every line the selection touches, replacing any other block marker. */
    fun toggleLinePrefix(
        text: String,
        start: Int,
        end: Int,
        prefix: String,
    ): MarkupEdit {
        val from = text.lastIndexOf('\n', (minOf(start, end) - 1).coerceAtLeast(-1)).let { if (it < 0) 0 else it + 1 }
        val toIndex = text.indexOf('\n', maxOf(start, end)).let { if (it < 0) text.length else it }
        val lines = text.substring(from, toIndex).split('\n')
        val remove = lines.all { it.startsWith(prefix) }
        val replaced =
            lines.joinToString("\n") { line ->
                if (remove) line.removePrefix(prefix) else prefix + line.replace(blockPrefix, "")
            }
        val result = text.substring(0, from) + replaced + text.substring(toIndex)
        return MarkupEdit(result, from + replaced.length)
    }

    fun wrap(
        text: String,
        start: Int,
        end: Int,
        marker: String,
    ): MarkupEdit {
        val from = minOf(start, end)
        val to = maxOf(start, end)
        val selected = text.substring(from, to)
        val result = text.substring(0, from) + marker + selected + marker + text.substring(to)
        return if (selected.isEmpty()) {
            MarkupEdit(result, from + marker.length)
        } else {
            MarkupEdit(result, from + marker.length, to + marker.length)
        }
    }

    fun link(
        text: String,
        start: Int,
        end: Int,
        url: String,
    ): MarkupEdit {
        val from = minOf(start, end)
        val to = maxOf(start, end)
        val label = text.substring(from, to).ifBlank { url }
        val markup = "[$label]($url)"
        return MarkupEdit(text.substring(0, from) + markup + text.substring(to), from + markup.length)
    }

    /** Inserts a whole-line block (divider, image) on its own line at the cursor. */
    fun insertLine(
        text: String,
        cursor: Int,
        line: String,
    ): MarkupEdit {
        val before = text.substring(0, cursor)
        val after = text.substring(cursor)
        val lead = if (before.isEmpty() || before.endsWith('\n')) "" else "\n"
        val inserted = lead + line + "\n"
        val tail = after.removePrefix("\n")
        return MarkupEdit(before + inserted + tail, before.length + inserted.length)
    }

    fun isSafeUrl(url: String): Boolean = Regex("""^https?://[^\s)]+$""").matches(url)
}
