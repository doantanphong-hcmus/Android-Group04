package com.tangkinhcac.app.feature.library

import com.tangkinhcac.app.data.model.IsbnLookup

/** Render source text as escaped content; external HTML and URLs are never inserted. */
internal object IsbnReviewHtml {
    fun render(
        result: IsbnLookup,
        labels: Map<String, String>,
        colors: Map<String, String>,
    ): String {
        val sources = result.sources.associateBy { it.id }

        fun attribution(id: String): String {
            val source = requireNotNull(sources[id])
            return listOf(labels.getValue(source.kind), source.author.orEmpty(), source.siteName)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(" · ")
                .escape()
        }

        fun statement(value: IsbnLookup.Statement): String {
            val inference =
                if (value.isInference) "${labels.getValue("ai_inference").escape()} · " else ""
            val citations = value.sourceIds.joinToString(" / ") { attribution(it) }
            return "<p>${value.text.escape()}</p><footer>$inference$citations</footer>"
        }

        fun section(
            key: String,
            items: List<IsbnLookup.Statement>,
        ): String {
            if (items.isEmpty()) return ""
            return "<section><h2>${labels.getValue(key).escape()}</h2>" +
                items.joinToString("") { "<div class=point>${statement(it)}</div>" } + "</section>"
        }
        val book = result.book
        val metadata =
            listOf(
                book?.authors.orEmpty().joinToString(", "),
                book?.publisher.orEmpty(),
                book?.publicationYear?.toString().orEmpty(),
                book?.edition.orEmpty(),
            ).filter { it.isNotBlank() }.joinToString(" · ").escape()
        val introduction =
            result.introduction
                ?.let {
                    "<section><h2>${labels.getValue("intro").escape()}</h2>${statement(it)}</section>"
                }.orEmpty()
        val reviews = result.reviews
        require(reviews.size <= 4)
        val cards =
            reviews
                .mapIndexed { index, review ->
                    val isQuote = review.contentType == "verbatim"
                    val text = review.text.escape()
                    val body = if (isQuote) "<blockquote>“$text”</blockquote>" else "<p>$text</p>"
                    val label = labels.getValue(review.contentType).escape()
                    "<article><span class=number>0${index + 1}</span>$body" +
                        "<footer><span class=badge>$label</span><div>${attribution(review.sourceId)}</div>" +
                        "</footer></article>"
                }.joinToString("")
        val reviewSection =
            if (reviews.isEmpty()) {
                if (book != null) "<section><p>${labels.getValue("no_reviews").escape()}</p></section>" else ""
            } else {
                "<section><h2>${labels.getValue(
                    "reviews",
                ).escape()} <small>${reviews.size}</small></h2>$cards</section>"
            }
        val limitations = result.limitations
        val notice =
            if (limitations.isEmpty()) {
                ""
            } else {
                "<aside><h2>${labels.getValue("limitations").escape()}</h2><ul>" +
                    limitations.joinToString("") { "<li>${it.escape()}</li>" } + "</ul></aside>"
            }

        fun color(key: String): String = colors.getValue(key).also { require(it.matches(Regex("#[0-9a-fA-F]{6}"))) }
        return """
            <!doctype html><html lang="vi"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'">
            <style>
            :root{color-scheme:light}*{box-sizing:border-box}
            body{margin:0;padding:8px 20px 36px;background:${color("background")};color:${color("text")};
            font-family:Georgia,'Noto Serif',serif;font-size:16px;line-height:1.75;overflow-wrap:anywhere}
            header{padding:12px 0 24px;border-bottom:1px solid ${color("border")}}
            h1{font-size:29px;line-height:1.3;margin:10px 0 14px;font-weight:700;letter-spacing:-.5px}
            .isbn{font-family:sans-serif;letter-spacing:1px;font-size:11px;color:${color("accent")}}
            .meta{color:${color("muted")};font-size:14px}section{margin-top:28px}
            h2{font-size:21px;line-height:1.4;margin:0 0 14px}p{margin:0 0 14px;white-space:pre-line}
            small{font:12px sans-serif;color:${color("accent")};margin-left:6px}
            article{background:${color("surface")};border:1px solid ${color("border")};border-radius:16px;
            padding:20px;margin:0 0 14px}.number{font:12px sans-serif;letter-spacing:2px;
            color:${color("accent")};display:block;margin-bottom:12px}
            blockquote{margin:0 0 16px;font-style:italic;font-size:18px;line-height:1.8}
            footer{font:12px/1.7 sans-serif;color:${color("muted")}}
            .badge{display:inline-block;padding:3px 9px;background:${color("panel")};border-radius:20px;
            font-size:10px;margin-bottom:8px;color:${color("accent")}}
            .point{border-left:2px solid ${color("border")};padding-left:14px;margin-bottom:18px}
            .point p{margin-bottom:5px}aside{background:${color("panel")};border-radius:14px;padding:18px;
            margin-top:28px;color:${color("muted")}}aside h2{font-size:17px}ul{padding-left:18px;margin:0}
            li{font-size:13px;margin-bottom:10px}li:last-child{margin-bottom:0}
            </style></head><body>
            <header><div class=isbn>ISBN ${result.isbn.escape()}</div>
            <h1>${(book?.title ?: labels.getValue("not_found")).escape()}</h1>
            <div class=meta>$metadata</div></header>
            $introduction$reviewSection${section("praise", result.praise)}${section("criticism", result.criticism)}
            ${section("edition_notes", result.editionNotes)}$notice
            </body></html>
            """.trimIndent()
    }

    private fun String.escape(): String =
        replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
}
