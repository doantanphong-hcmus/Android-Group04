package com.tangkinhcac.app.data.remote.community

import com.google.gson.Gson
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.tangkinhcac.app.data.local.auth.AuthTokenStore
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
import com.tangkinhcac.app.data.repository.CommunityError
import com.tangkinhcac.app.data.repository.CommunityFeed
import com.tangkinhcac.app.data.repository.CommunityReaction
import com.tangkinhcac.app.data.repository.CommunityResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import retrofit2.Retrofit
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale

internal class RetrofitCommunityGateway(
    retrofit: Retrofit,
    client: OkHttpClient,
    private val tokenStore: AuthTokenStore,
    private val gson: Gson,
) : CommunityGateway {
    private val api = retrofit.create(CommunityApi::class.java)
    private val origin = retrofit.baseUrl()

    // Protected image requests must never forward credentials through an external redirect.
    private val imageClient =
        client
            .newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

    override fun posts(
        feed: CommunityFeed,
        key: String,
        page: Int,
        done: (CommunityResult<CommunityPage<CommunityPost>>) -> Unit,
    ) {
        val path =
            when (feed) {
                CommunityFeed.PUBLIC -> "posts"
                CommunityFeed.DISCOVER -> "discover"
                CommunityFeed.FOLLOWING -> "following-feed"
                CommunityFeed.SEARCH -> "search"
                CommunityFeed.TOPIC -> "topics/${encodeSegment(key)}/posts"
                CommunityFeed.AUTHOR -> "users/${key.toLong()}/posts"
                CommunityFeed.OWN -> "me/posts"
                CommunityFeed.DRAFTS -> "me/drafts"
                CommunityFeed.SAVED -> "me/saved-posts"
            }
        api
            .posts(
                path,
                page,
                key.takeIf { feed == CommunityFeed.SEARCH },
            ).mapped(done) { it.page(PostApiModel::domain) }
    }

    override fun post(
        id: Long,
        done: (CommunityResult<CommunityPost>) -> Unit,
    ) = api.post(id).mapped(done) { it.data.domain() }

    override fun savePost(
        id: Long?,
        input: CommunityPostInput,
        done: (CommunityResult<CommunityPost>) -> Unit,
    ) {
        // Preserve explicit null when detaching a book; Gson's default converter omits null fields.
        val body = postBody(input, gson).toString().toRequestBody("application/json".toMediaType())
        (if (id == null) api.createPost(body) else api.updatePost(id, body)).mapped(done) { it.data.domain() }
    }

    override fun deletePost(
        id: Long,
        done: (CommunityResult<Unit>) -> Unit,
    ) = api.deletePost(id).empty(done)

    override fun react(
        id: Long,
        reaction: CommunityReaction,
        enabled: Boolean,
        done: (CommunityResult<CommunityPost>) -> Unit,
    ) {
        val name = reaction.name.lowercase(Locale.ROOT)
        (if (enabled) api.react(id, name) else api.unreact(id, name)).mapped(done) { it.data.domain() }
    }

    override fun comments(
        postId: Long,
        page: Int,
        done: (CommunityResult<CommunityPage<CommunityComment>>) -> Unit,
    ) = api.comments(postId, page).mapped(done) { it.page(CommentApiModel::domain) }

    override fun replies(
        id: Long,
        page: Int,
        done: (CommunityResult<CommunityPage<CommunityComment>>) -> Unit,
    ) = api.replies(id, page).mapped(done) { it.page(CommentApiModel::domain) }

    override fun saveComment(
        postId: Long,
        id: Long?,
        parentId: Long?,
        body: String,
        done: (CommunityResult<CommunityComment>) -> Unit,
    ) {
        val input =
            JsonObject().apply {
                addProperty("body", body)
                if (id == null && parentId != null) addProperty("parent_id", parentId)
            }
        (if (id == null) api.createComment(postId, input) else api.updateComment(id, input))
            .mapped(done) { it.data.domain() }
    }

    override fun deleteComment(
        id: Long,
        done: (CommunityResult<Unit>) -> Unit,
    ) = api.deleteComment(id).empty(done)

    override fun likeComment(
        id: Long,
        enabled: Boolean,
        done: (CommunityResult<CommunityComment>) -> Unit,
    ) = (if (enabled) api.likeComment(id) else api.unlikeComment(id)).mapped(done) { it.data.domain() }

    override fun topics(done: (CommunityResult<List<CommunityTopic>>) -> Unit) =
        api.topics().mapped(done) { it.data.map(TopicApiModel::domain) }

    override fun books(
        query: String,
        page: Int,
        done: (CommunityResult<CommunityPage<CommunityBook>>) -> Unit,
    ) = api.books(query, page).mapped(done) { it.page(BookApiModel::domain) }

    override fun upload(
        image: CommunityUpload,
        done: (CommunityResult<CommunityImage>) -> Unit,
    ) {
        val extension =
            when (image.mimeType) {
                "image/jpeg" -> "jpg"
                "image/png" -> "png"
                else -> "webp"
            }
        val part =
            MultipartBody.Part.createFormData(
                "image",
                "upload.$extension",
                image.bytes.toRequestBody(image.mimeType.toMediaType()),
            )
        api.upload(part).mapped(done) { it.data.domain() }
    }

    override fun deleteImage(
        id: Long,
        done: (CommunityResult<Unit>) -> Unit,
    ) = api.deleteImage(id).empty(done)

    override fun profile(
        id: Long,
        done: (CommunityResult<CommunityProfile>) -> Unit,
    ) = api.profile(id).mapped(done) { it.data.domain() }

    override fun follow(
        id: Long,
        enabled: Boolean,
        done: (CommunityResult<CommunityProfile>) -> Unit,
    ) = (if (enabled) api.follow(id) else api.unfollow(id)).mapped(done) { it.data.domain() }

    override fun notifications(
        page: Int,
        done: (CommunityResult<CommunityPage<CommunityNotification>>) -> Unit,
    ) = api.notifications(page).mapped(done) { it.page(NotificationApiModel::domain) }

    override fun readNotification(
        id: Long,
        done: (CommunityResult<CommunityNotification>) -> Unit,
    ) = api.readNotification(id).mapped(done) { it.data.domain() }

    override fun readAllNotifications(done: (CommunityResult<Unit>) -> Unit) =
        api.readAllNotifications().mapped(done) { Unit }

    override suspend fun image(url: String): ByteArray =
        withContext(Dispatchers.IO) {
            val target = url.toHttpUrl()
            require(isSameOrigin(origin.toString(), url))
            imageClient.newCall(Request.Builder().url(target).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("Community image unavailable")
                val body = response.body ?: throw IOException("Missing community image")
                require(body.contentLength() <= MAX_IMAGE_BYTES)
                val output = ByteArrayOutputStream()
                body.byteStream().use { stream ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        require(output.size() + count <= MAX_IMAGE_BYTES)
                        output.write(buffer, 0, count)
                    }
                }
                output.toByteArray()
            }
        }

    private fun <T, R> Call<T>.mapped(
        done: (CommunityResult<R>) -> Unit,
        map: (T) -> R,
    ) {
        enqueue(
            object : Callback<T> {
                override fun onResponse(
                    call: Call<T>,
                    response: Response<T>,
                ) {
                    if (!response.isSuccessful) {
                        done(failure(response))
                        return
                    }
                    val result =
                        try {
                            CommunityResult.Success(map(requireNotNull(response.body())))
                        } catch (_: RuntimeException) {
                            CommunityResult.Failure(CommunityError.SERVER)
                        }
                    done(result)
                }

                override fun onFailure(
                    call: Call<T>,
                    error: Throwable,
                ) {
                    done(
                        CommunityResult.Failure(
                            if (error is IOException) CommunityError.NETWORK else CommunityError.SERVER,
                        ),
                    )
                }
            },
        )
    }

    private fun Call<Unit>.empty(done: (CommunityResult<Unit>) -> Unit) {
        enqueue(
            object : Callback<Unit> {
                override fun onResponse(
                    call: Call<Unit>,
                    response: Response<Unit>,
                ) {
                    done(if (response.isSuccessful) CommunityResult.Success(Unit) else failure(response))
                }

                override fun onFailure(
                    call: Call<Unit>,
                    error: Throwable,
                ) {
                    done(
                        CommunityResult.Failure(
                            if (error is IOException) CommunityError.NETWORK else CommunityError.SERVER,
                        ),
                    )
                }
            },
        )
    }

    private fun failure(response: Response<*>): CommunityResult.Failure {
        val error =
            response.errorBody()?.use { body ->
                runCatching {
                    gson
                        .fromJson(
                            body.charStream(),
                            JsonObject::class.java,
                        )?.getAsJsonObject("error")
                }.getOrNull()
            }
        if (response.code() == 401) tokenStore.clear()
        return CommunityResult.Failure(
            reason =
                when (response.code()) {
                    401 -> CommunityError.SIGN_IN
                    403 -> CommunityError.FORBIDDEN
                    404 -> CommunityError.NOT_FOUND
                    409 -> CommunityError.CONFLICT
                    422 -> CommunityError.VALIDATION
                    429 -> CommunityError.RATE_LIMIT
                    else -> CommunityError.SERVER
                },
            fields = runCatching { error?.getAsJsonObject("fields")?.keySet().orEmpty() }.getOrDefault(emptySet()),
            retryAfterSeconds = response.headers()["Retry-After"]?.toLongOrNull()?.coerceAtLeast(1) ?: 60,
        )
    }

    companion object {
        private const val MAX_IMAGE_BYTES = 8 * 1024 * 1024

        internal fun isSameOrigin(
            base: String,
            url: String,
        ): Boolean {
            val origin = base.toHttpUrl()
            val target = url.toHttpUrl()
            return origin.scheme == target.scheme && origin.host == target.host && origin.port == target.port
        }

        private fun encodeSegment(value: String): String =
            "https://localhost/".toHttpUrl().newBuilder().addPathSegment(value).build().encodedPath.removePrefix("/")

        internal fun postBody(
            input: CommunityPostInput,
            gson: Gson,
        ): JsonObject =
            JsonObject().apply {
                addProperty("status", input.status)
                addProperty("visibility", input.visibility)
                addProperty("body", input.body)
                add("book_id", input.bookId?.let { gson.toJsonTree(it) } ?: JsonNull.INSTANCE)
                add("topic_slugs", gson.toJsonTree(input.topicSlugs))
                add("image_ids", gson.toJsonTree(input.imageIds))
            }
    }
}
