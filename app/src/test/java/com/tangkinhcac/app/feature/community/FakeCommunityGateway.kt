package com.tangkinhcac.app.feature.community

import com.tangkinhcac.app.data.model.CommunityAuthor
import com.tangkinhcac.app.data.model.CommunityBook
import com.tangkinhcac.app.data.model.CommunityComment
import com.tangkinhcac.app.data.model.CommunityImage
import com.tangkinhcac.app.data.model.CommunityNotification
import com.tangkinhcac.app.data.model.CommunityPage
import com.tangkinhcac.app.data.model.CommunityPost
import com.tangkinhcac.app.data.model.CommunityPostInput
import com.tangkinhcac.app.data.model.CommunityProfile
import com.tangkinhcac.app.data.model.CommunityTopic
import com.tangkinhcac.app.data.model.CommunityUpload
import com.tangkinhcac.app.data.model.RegistrationRequest
import com.tangkinhcac.app.data.model.SocialProvider
import com.tangkinhcac.app.data.model.UserAccount
import com.tangkinhcac.app.data.remote.community.CommunityGateway
import com.tangkinhcac.app.data.repository.AuthRepository
import com.tangkinhcac.app.data.repository.CommunityFeed
import com.tangkinhcac.app.data.repository.CommunityReaction
import com.tangkinhcac.app.data.repository.CommunityResult

internal class FakeCommunityGateway : CommunityGateway {
    val author = CommunityAuthor(7, "reader", "Reader")
    var currentPost = CommunityPost(42, author, "published", "public", "Server post", commentCount = 20)
    var currentComments = listOf(CommunityComment(80, 42, author = author, body = "Comment"))

    data class PostsRequest(
        val feed: CommunityFeed,
        val key: String,
        val page: Int,
        val done: (CommunityResult<CommunityPage<CommunityPost>>) -> Unit,
    )

    val postRequests = mutableListOf<PostsRequest>()
    var reactionCalls = 0
    var reactionCallback: ((CommunityResult<CommunityPost>) -> Unit)? = null
    var savedInput: CommunityPostInput? = null
    var saveCallback: ((CommunityResult<CommunityPost>) -> Unit)? = null
    var commentCalls = 0
    var commentParent: Long? = null
    var commentBody: String? = null
    var deleteCommentCalls = 0
    var uploadCalls = 0
    var followCalls = 0
    var deferFollow = false
    var followCallback: ((CommunityResult<CommunityProfile>) -> Unit)? = null
    val removedImages = mutableListOf<Long>()

    override fun posts(
        feed: CommunityFeed,
        key: String,
        page: Int,
        done: (CommunityResult<CommunityPage<CommunityPost>>) -> Unit,
    ) {
        postRequests.add(PostsRequest(feed, key, page, done))
    }

    override fun post(
        id: Long,
        done: (CommunityResult<CommunityPost>) -> Unit,
    ) = done(CommunityResult.Success(currentPost))

    override fun savePost(
        id: Long?,
        input: CommunityPostInput,
        done: (CommunityResult<CommunityPost>) -> Unit,
    ) {
        savedInput = input
        saveCallback = done
    }

    override fun deletePost(
        id: Long,
        done: (CommunityResult<Unit>) -> Unit,
    ) = done(CommunityResult.Success(Unit))

    override fun react(
        id: Long,
        reaction: CommunityReaction,
        enabled: Boolean,
        done: (CommunityResult<CommunityPost>) -> Unit,
    ) {
        reactionCalls++
        reactionCallback = done
    }

    override fun comments(
        postId: Long,
        page: Int,
        done: (CommunityResult<CommunityPage<CommunityComment>>) -> Unit,
    ) = done(CommunityResult.Success(CommunityPage(currentComments, 1, 1)))

    override fun replies(
        id: Long,
        page: Int,
        done: (CommunityResult<CommunityPage<CommunityComment>>) -> Unit,
    ) = done(CommunityResult.Success(CommunityPage(emptyList(), 1, 1)))

    override fun saveComment(
        postId: Long,
        id: Long?,
        parentId: Long?,
        body: String,
        done: (CommunityResult<CommunityComment>) -> Unit,
    ) {
        commentCalls++
        commentParent = parentId
        commentBody = body
        currentPost = currentPost.copy(commentCount = 31)
        done(CommunityResult.Success(CommunityComment(100, postId, parentId, author, body = body)))
    }

    override fun deleteComment(
        id: Long,
        done: (CommunityResult<Unit>) -> Unit,
    ) {
        deleteCommentCalls++
        currentComments =
            currentComments.map { if (it.id == id) it.copy(isDeleted = true, author = null, body = null) else it }
        done(CommunityResult.Success(Unit))
    }

    override fun likeComment(
        id: Long,
        enabled: Boolean,
        done: (CommunityResult<CommunityComment>) -> Unit,
    ) = done(CommunityResult.Success(currentComments.first { it.id == id }.copy(isLiked = enabled, likeCount = 99)))

    override fun topics(done: (CommunityResult<List<CommunityTopic>>) -> Unit) =
        done(CommunityResult.Success(listOf(CommunityTopic("poetry", "Poetry"))))

    override fun books(
        query: String,
        page: Int,
        done: (CommunityResult<CommunityPage<CommunityBook>>) -> Unit,
    ) = done(CommunityResult.Success(CommunityPage(emptyList(), 1, 1)))

    override fun upload(
        image: CommunityUpload,
        done: (CommunityResult<CommunityImage>) -> Unit,
    ) {
        uploadCalls++
        done(CommunityResult.Success(CommunityImage(uploadCalls.toLong(), "https://example.test/image")))
    }

    override fun deleteImage(
        id: Long,
        done: (CommunityResult<Unit>) -> Unit,
    ) {
        removedImages.add(id)
        done(CommunityResult.Success(Unit))
    }

    override fun profile(
        id: Long,
        done: (CommunityResult<CommunityProfile>) -> Unit,
    ) = done(CommunityResult.Success(CommunityProfile(author.copy(id = id), 10, 2, false)))

    override fun follow(
        id: Long,
        enabled: Boolean,
        done: (CommunityResult<CommunityProfile>) -> Unit,
    ) {
        followCalls++
        followCallback = done
        if (!deferFollow) done(CommunityResult.Success(CommunityProfile(author.copy(id = id), 11, 2, enabled)))
    }

    override fun notifications(
        page: Int,
        done: (CommunityResult<CommunityPage<CommunityNotification>>) -> Unit,
    ) = done(CommunityResult.Success(CommunityPage(emptyList(), 1, 1)))

    override fun readNotification(
        id: Long,
        done: (CommunityResult<CommunityNotification>) -> Unit,
    ) = Unit

    override fun readAllNotifications(done: (CommunityResult<Unit>) -> Unit) = done(CommunityResult.Success(Unit))

    override suspend fun image(url: String): ByteArray = byteArrayOf()
}

internal class CommunityTestAuth : AuthRepository {
    override val hasAuthenticatedUser = true

    override fun signIn(
        email: String,
        password: String,
        onResult: (AuthRepository.SignInResult) -> Unit,
    ) = Unit

    override fun signInWithProvider(
        provider: SocialProvider,
        providerToken: String,
        onResult: (AuthRepository.SignInResult) -> Unit,
    ) = error("Not used")

    override fun registerAccount(
        request: RegistrationRequest,
        onResult: (AuthRepository.RegistrationResult) -> Unit,
    ) = Unit

    override fun getCurrentUser(onResult: (AuthRepository.CurrentUserResult) -> Unit) =
        onResult(
            AuthRepository.CurrentUserResult.Success(
                UserAccount(7, "Reader", "reader", "1990-01-01", "0900000000", "reader@example.test", "reader", false),
            ),
        )

    override fun signOut(onResult: (AuthRepository.SignOutResult) -> Unit) = Unit
}
