package com.tangkinhcac.app.data.repository

import com.tangkinhcac.app.data.model.CommunityComment
import com.tangkinhcac.app.data.model.CommunityImage
import com.tangkinhcac.app.data.model.CommunityPost
import com.tangkinhcac.app.data.model.CommunityPostInput
import com.tangkinhcac.app.data.model.CommunityUpload
import com.tangkinhcac.app.data.remote.community.CommunityGateway

class BackendCommunityRepository(
    private val gateway: CommunityGateway,
) : CommunityRepository by gateway {
    override fun savePost(
        id: Long?,
        input: CommunityPostInput,
        done: (CommunityResult<CommunityPost>) -> Unit,
    ) {
        val fields =
            buildSet {
                if (input.status !in setOf("draft", "published")) add("status")
                if (input.visibility !in setOf("public", "private")) add("visibility")
                if (input.body.length > 5000 ||
                    (input.status == "published" && input.body.isBlank() && input.imageIds.isEmpty())
                ) {
                    add("body")
                }
                if (input.topicSlugs.size > 3 ||
                    input.topicSlugs.distinct().size != input.topicSlugs.size
                ) {
                    add("topic_slugs")
                }
                if (input.imageIds.size > 5 || input.imageIds.distinct().size != input.imageIds.size) add("image_ids")
            }
        if (fields.isNotEmpty()) {
            done(CommunityResult.Failure(CommunityError.VALIDATION, fields))
        } else {
            gateway.savePost(id, input.copy(body = input.body.trim()), done)
        }
    }

    override fun saveComment(
        postId: Long,
        id: Long?,
        parentId: Long?,
        body: String,
        done: (CommunityResult<CommunityComment>) -> Unit,
    ) {
        if (body.isBlank() || body.trim().length > 2000) {
            done(CommunityResult.Failure(CommunityError.VALIDATION, setOf("body")))
        } else {
            gateway.saveComment(postId, id, parentId, body.trim(), done)
        }
    }

    override fun upload(
        image: CommunityUpload,
        done: (CommunityResult<CommunityImage>) -> Unit,
    ) {
        if (image.bytes.isEmpty() ||
            image.bytes.size > 5 * 1024 * 1024 ||
            image.mimeType !in setOf("image/jpeg", "image/png", "image/webp")
        ) {
            done(CommunityResult.Failure(CommunityError.VALIDATION, setOf("image")))
        } else {
            gateway.upload(image, done)
        }
    }
}
