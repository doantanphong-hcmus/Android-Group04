package com.tangkinhcac.app.data.model

data class ArticleAuthor(
    val id: Long,
    val name: String,
    val articles: Int,
    val following: Boolean,
)

data class Article(
    val id: Long,
    val title: String,
    val subtitle: String,
    val excerpt: String,
    val minutes: Int,
    val author: ArticleAuthor,
    val publishedAt: Long,
    val coverUrl: String? = null,
    /** The server's name for the cover, which an edit sends back to keep it. */
    val coverImage: String? = null,
    /** Empty in lists; only the article detail carries the text. */
    val body: String = "",
    /** Picture name in [body] to the address it loads from. */
    val images: Map<String, String> = emptyMap(),
    val mine: Boolean = false,
    /** Only its author can see it. */
    val isPrivate: Boolean = false,
    val comments: Int = 0,
    /** Percent read, 0 when never opened. */
    val progress: Int = 0,
)

/** Lives on this device until it is published. */
data class ArticleDraft(
    val title: String = "",
    val subtitle: String = "",
    val body: String = "",
    val coverFile: String? = null,
    /** Only its author will see it once published. */
    val isPrivate: Boolean = false,
    val savedAt: Long = 0,
    /** Sent with every attempt to publish this exact text, so a retry cannot publish it twice. */
    val publishKey: String? = null,
    /** Local picture name to the name the server gave it, so a retry does not upload it again. */
    val uploads: Map<String, String> = emptyMap(),
) {
    val isEmpty get() = title.isBlank() && subtitle.isBlank() && body.isBlank() && coverFile == null
}

/** What the server receives; pictures carry their server names. */
data class ArticleInput(
    val title: String,
    val subtitle: String,
    val body: String,
    val coverImage: String?,
    /** Only for a new article; a published one changes through its own call. */
    val isPrivate: Boolean = false,
)

data class ArticleComment(
    val id: Long,
    /** Null when the account no longer exists. */
    val author: CommunityAuthor?,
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
