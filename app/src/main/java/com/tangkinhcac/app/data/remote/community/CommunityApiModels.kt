package com.tangkinhcac.app.data.remote.community

import com.google.gson.annotations.SerializedName
import com.tangkinhcac.app.data.model.CommunityAuthor
import com.tangkinhcac.app.data.model.CommunityBook
import com.tangkinhcac.app.data.model.CommunityComment
import com.tangkinhcac.app.data.model.CommunityImage
import com.tangkinhcac.app.data.model.CommunityNotification
import com.tangkinhcac.app.data.model.CommunityPage
import com.tangkinhcac.app.data.model.CommunityPost
import com.tangkinhcac.app.data.model.CommunityProfile
import com.tangkinhcac.app.data.model.CommunityTopic

internal data class CommunityEnvelope<T>(
    val data: T,
    val meta: CommunityMeta? = null,
)

internal data class CommunityMeta(
    @SerializedName("current_page") val page: Int,
    @SerializedName("last_page") val lastPage: Int,
)

internal fun <T, R> CommunityEnvelope<List<T>>.page(map: (T) -> R): CommunityPage<R> {
    val pagination = requireNotNull(meta)
    require(pagination.page > 0 && pagination.lastPage >= pagination.page)
    return CommunityPage(data.map(map), pagination.page, pagination.lastPage)
}

internal data class AuthorApiModel(
    val id: Long,
    val username: String,
    @SerializedName("full_name") val fullName: String,
    @SerializedName("avatar_url") val avatarUrl: String?,
) {
    fun domain(): CommunityAuthor {
        require(id > 0)
        return CommunityAuthor(id, username, fullName, avatarUrl)
    }
}

internal data class TopicApiModel(
    val slug: String,
    val name: String,
) {
    fun domain() = CommunityTopic(slug, name)
}

internal data class BookApiModel(
    val id: Long,
    val slug: String,
    val title: String,
) {
    fun domain() = CommunityBook(id, slug, title)
}

internal data class ImageApiModel(
    val id: Long,
    val url: String,
) {
    fun domain() = CommunityImage(id, url)
}

internal data class PostApiModel(
    val id: Long,
    val author: AuthorApiModel,
    val status: String,
    val visibility: String,
    val body: String,
    val book: BookApiModel?,
    val topics: List<TopicApiModel>,
    val images: List<ImageApiModel>,
    @SerializedName("like_count") val likeCount: Int,
    @SerializedName("comment_count") val commentCount: Int,
    @SerializedName("repost_count") val repostCount: Int,
    @SerializedName("is_liked") val isLiked: Boolean,
    @SerializedName("is_saved") val isSaved: Boolean,
    @SerializedName("is_reposted") val isReposted: Boolean,
    @SerializedName("created_at") val createdAt: String,
) {
    fun domain(): CommunityPost {
        require(id > 0 && status in setOf("draft", "published") && visibility in setOf("public", "private"))
        return CommunityPost(
            id,
            author.domain(),
            status,
            visibility,
            body,
            book?.domain(),
            topics.map { it.domain() },
            images.map { it.domain() },
            likeCount,
            commentCount,
            repostCount,
            isLiked,
            isSaved,
            isReposted,
            createdAt,
        )
    }
}

internal data class CommentApiModel(
    val id: Long,
    @SerializedName("post_id") val postId: Long,
    @SerializedName("parent_id") val parentId: Long?,
    val author: AuthorApiModel?,
    @SerializedName("reply_to_author") val replyToAuthor: AuthorApiModel?,
    val body: String?,
    @SerializedName("is_deleted") val isDeleted: Boolean,
    @SerializedName("like_count") val likeCount: Int,
    @SerializedName("reply_count") val replyCount: Int,
    @SerializedName("is_liked") val isLiked: Boolean,
    val replies: List<CommentApiModel> = emptyList(),
    @SerializedName("created_at") val createdAt: String,
) {
    fun domain(): CommunityComment =
        CommunityComment(
            id,
            postId,
            parentId,
            author?.domain(),
            replyToAuthor?.domain(),
            body,
            isDeleted,
            likeCount,
            replyCount,
            isLiked,
            replies.map { it.domain() },
            createdAt,
        )
}

internal data class ProfileApiModel(
    val id: Long,
    val username: String,
    @SerializedName("full_name") val fullName: String,
    @SerializedName("avatar_url") val avatarUrl: String?,
    @SerializedName("follower_count") val followerCount: Int,
    @SerializedName("following_count") val followingCount: Int,
    @SerializedName("is_following") val isFollowing: Boolean,
) {
    fun domain() =
        CommunityProfile(
            CommunityAuthor(id, username, fullName, avatarUrl),
            followerCount,
            followingCount,
            isFollowing,
        )
}

internal data class NotificationApiModel(
    val id: Long,
    val type: String,
    val actor: AuthorApiModel?,
    @SerializedName("post_id") val postId: Long?,
    @SerializedName("comment_id") val commentId: Long?,
    @SerializedName("is_available") val isAvailable: Boolean,
    @SerializedName("created_at") val createdAt: String,
    @SerializedName("read_at") val readAt: String?,
) {
    fun domain() = CommunityNotification(id, type, actor?.domain(), postId, commentId, isAvailable, createdAt, readAt)
}
