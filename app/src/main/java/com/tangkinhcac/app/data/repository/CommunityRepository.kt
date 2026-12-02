package com.tangkinhcac.app.data.repository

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

enum class CommunityError { NETWORK, SIGN_IN, NOT_FOUND, FORBIDDEN, VALIDATION, CONFLICT, RATE_LIMIT, SERVER }

sealed interface CommunityResult<out T> {
    data class Success<T>(
        val value: T,
    ) : CommunityResult<T>

    data class Failure(
        val reason: CommunityError,
        val fields: Set<String> = emptySet(),
        val retryAfterSeconds: Long = 0,
    ) : CommunityResult<Nothing>
}

enum class CommunityFeed { PUBLIC, DISCOVER, FOLLOWING, SEARCH, TOPIC, AUTHOR, OWN, DRAFTS, SAVED }

enum class CommunityReaction { LIKE, SAVE, REPOST }

interface CommunityRepository {
    fun posts(
        feed: CommunityFeed,
        key: String,
        page: Int,
        done: (CommunityResult<CommunityPage<CommunityPost>>) -> Unit,
    )

    fun post(
        id: Long,
        done: (CommunityResult<CommunityPost>) -> Unit,
    )

    fun savePost(
        id: Long?,
        input: CommunityPostInput,
        done: (CommunityResult<CommunityPost>) -> Unit,
    )

    fun deletePost(
        id: Long,
        done: (CommunityResult<Unit>) -> Unit,
    )

    fun react(
        id: Long,
        reaction: CommunityReaction,
        enabled: Boolean,
        done: (CommunityResult<CommunityPost>) -> Unit,
    )

    fun comments(
        postId: Long,
        page: Int,
        done: (CommunityResult<CommunityPage<CommunityComment>>) -> Unit,
    )

    fun replies(
        id: Long,
        page: Int,
        done: (CommunityResult<CommunityPage<CommunityComment>>) -> Unit,
    )

    fun saveComment(
        postId: Long,
        id: Long?,
        parentId: Long?,
        body: String,
        done: (CommunityResult<CommunityComment>) -> Unit,
    )

    fun deleteComment(
        id: Long,
        done: (CommunityResult<Unit>) -> Unit,
    )

    fun likeComment(
        id: Long,
        enabled: Boolean,
        done: (CommunityResult<CommunityComment>) -> Unit,
    )

    fun topics(done: (CommunityResult<List<CommunityTopic>>) -> Unit)

    fun books(
        query: String,
        page: Int,
        done: (CommunityResult<CommunityPage<CommunityBook>>) -> Unit,
    )

    fun upload(
        image: CommunityUpload,
        done: (CommunityResult<CommunityImage>) -> Unit,
    )

    fun deleteImage(
        id: Long,
        done: (CommunityResult<Unit>) -> Unit,
    )

    fun profile(
        id: Long,
        done: (CommunityResult<CommunityProfile>) -> Unit,
    )

    fun follow(
        id: Long,
        enabled: Boolean,
        done: (CommunityResult<CommunityProfile>) -> Unit,
    )

    fun notifications(
        page: Int,
        done: (CommunityResult<CommunityPage<CommunityNotification>>) -> Unit,
    )

    fun readNotification(
        id: Long,
        done: (CommunityResult<CommunityNotification>) -> Unit,
    )

    fun readAllNotifications(done: (CommunityResult<Unit>) -> Unit)

    suspend fun image(url: String): ByteArray
}
