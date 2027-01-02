package com.tangkinhcac.app.data.remote.article

import com.google.gson.annotations.SerializedName
import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.model.ArticleAuthor
import com.tangkinhcac.app.data.model.ArticleComment
import com.tangkinhcac.app.data.remote.community.AuthorApiModel
import java.time.Instant

internal data class ArticleImageApiModel(
    val name: String,
    val url: String,
)

internal data class ArticleAuthorApiModel(
    val id: Long,
    @SerializedName("full_name") val fullName: String,
    @SerializedName("article_count") val articleCount: Int,
    @SerializedName("is_following") val isFollowing: Boolean,
) {
    fun domain(): ArticleAuthor {
        require(id > 0)
        return ArticleAuthor(id, fullName, articleCount, isFollowing)
    }
}

internal data class ArticleApiModel(
    val id: Long,
    val title: String,
    val subtitle: String,
    val excerpt: String,
    @SerializedName("reading_minutes") val readingMinutes: Int,
    val body: String?,
    @SerializedName("cover_image") val coverImage: ArticleImageApiModel?,
    val images: List<ArticleImageApiModel>?,
    val author: ArticleAuthorApiModel,
    val visibility: String,
    @SerializedName("is_mine") val isMine: Boolean,
    @SerializedName("comment_count") val commentCount: Int,
    @SerializedName("progress_percent") val progressPercent: Int,
    @SerializedName("published_at") val publishedAt: String,
) {
    fun domain(): Article {
        require(id > 0)
        return Article(
            id = id,
            title = title,
            subtitle = subtitle,
            excerpt = excerpt,
            minutes = readingMinutes,
            author = author.domain(),
            publishedAt = Instant.parse(publishedAt).toEpochMilli(),
            coverUrl = coverImage?.url,
            coverImage = coverImage?.name,
            body = body.orEmpty(),
            images = images.orEmpty().associate { it.name to it.url },
            mine = isMine,
            isPrivate = visibility == "private",
            comments = commentCount,
            progress = progressPercent,
        )
    }
}

internal data class ArticleCommentApiModel(
    val id: Long,
    val author: AuthorApiModel?,
    val body: String,
    @SerializedName("like_count") val likeCount: Int,
    @SerializedName("dislike_count") val dislikeCount: Int,
    @SerializedName("my_vote") val myVote: Int,
    @SerializedName("is_mine") val isMine: Boolean,
    @SerializedName("created_at") val createdAt: String,
) {
    fun domain(): ArticleComment {
        require(id > 0)
        return ArticleComment(
            id = id,
            author = author?.domain(),
            body = body,
            createdAt = Instant.parse(createdAt).toEpochMilli(),
            mine = isMine,
            likes = likeCount,
            dislikes = dislikeCount,
            myVote = myVote,
        )
    }
}
