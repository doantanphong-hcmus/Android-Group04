package com.tangkinhcac.app.data.model

data class IsbnLookup(
    val isbn: String,
    val book: Book?,
    val introduction: Statement?,
    val reviews: List<Review>,
    val praise: List<Statement>,
    val criticism: List<Statement>,
    val editionNotes: List<Statement>,
    val limitations: List<String>,
    val sources: List<Source>,
) {
    data class Book(
        val title: String,
        val authors: List<String>,
        val publisher: String?,
        val publicationYear: Int?,
        val edition: String?,
    )

    data class Statement(
        val text: String,
        val isInference: Boolean,
        val sourceIds: List<String>,
    )

    data class Review(
        val text: String,
        val contentType: String,
        val sourceId: String,
    )

    data class Source(
        val id: String,
        val siteName: String,
        val author: String?,
        val kind: String,
    )
}
