package com.tangkinhcac.app.data.model

data class Article(
    val id: String,
    val title: String,
    val subtitle: String,
    val author: String,
    val publishedAt: Long,
    val body: String,
    /** A picture name, resolved by [com.tangkinhcac.app.data.repository.ArticleRepository] or the seed covers. */
    val coverFile: String? = null,
    val featured: Boolean = false,
    val mine: Boolean = false,
)

data class ArticleDraft(
    val title: String = "",
    val subtitle: String = "",
    val body: String = "",
    val coverFile: String? = null,
    val savedAt: Long = 0,
) {
    val isEmpty get() = title.isBlank() && subtitle.isBlank() && body.isBlank() && coverFile == null
}

data class ArticleComment(
    val id: String,
    val author: String,
    val body: String,
    val createdAt: Long,
    val mine: Boolean = false,
    /** Counts include the reader's own vote. */
    val likes: Int = 0,
    val dislikes: Int = 0,
    /** 1 liked, -1 disliked, 0 no vote. */
    val myVote: Int = 0,
)

enum class CommentReportReason { SPAM, HARASSMENT, HATE, SPOILER, MISINFORMATION, OTHER }
