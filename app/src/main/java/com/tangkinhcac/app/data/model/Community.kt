package com.tangkinhcac.app.data.model

data class CommunityAuthor(
    val id: Long,
    val username: String,
    val fullName: String,
    val avatarUrl: String? = null,
)

data class CommunityTopic(
    val slug: String,
    val name: String,
)

data class CommunityBook(
    val id: Long,
    val slug: String,
    val title: String,
)

data class CommunityImage(
    val id: Long,
    val url: String,
)

data class CommunityPost(
    val id: Long,
    val author: CommunityAuthor,
    val status: String,
    val visibility: String,
    val body: String,
    val book: CommunityBook? = null,
    val topics: List<CommunityTopic> = emptyList(),
    val images: List<CommunityImage> = emptyList(),
    val likeCount: Int = 0,
    val commentCount: Int = 0,
    val repostCount: Int = 0,
    val isLiked: Boolean = false,
    val isSaved: Boolean = false,
    val isReposted: Boolean = false,
    val createdAt: String = "",
)

data class CommunityComment(
    val id: Long,
    val postId: Long,
    val parentId: Long? = null,
    val author: CommunityAuthor? = null,
    val replyToAuthor: CommunityAuthor? = null,
    val body: String? = null,
    val isDeleted: Boolean = false,
    val likeCount: Int = 0,
    val replyCount: Int = 0,
    val isLiked: Boolean = false,
    val replies: List<CommunityComment> = emptyList(),
    val createdAt: String = "",
)

data class CommunityProfile(
    val author: CommunityAuthor,
    val followerCount: Int,
    val followingCount: Int,
    val isFollowing: Boolean,
)

data class CommunityNotification(
    val id: Long,
    val type: String,
    val actor: CommunityAuthor?,
    val postId: Long?,
    val commentId: Long?,
    val isAvailable: Boolean,
    val createdAt: String,
    val readAt: String?,
)

data class CommunityPage<T>(
    val items: List<T>,
    val page: Int,
    val lastPage: Int,
)

data class CommunityPostInput(
    val status: String,
    val visibility: String,
    val body: String,
    val bookId: Long?,
    val topicSlugs: List<String>,
    val imageIds: List<Long>,
)

data class CommunityUpload(
    val bytes: ByteArray,
    val mimeType: String,
)
