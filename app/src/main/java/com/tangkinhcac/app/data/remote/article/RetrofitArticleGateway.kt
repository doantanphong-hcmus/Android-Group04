package com.tangkinhcac.app.data.remote.article

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.tangkinhcac.app.data.local.auth.AuthTokenStore
import com.tangkinhcac.app.data.model.Article
import com.tangkinhcac.app.data.model.ArticleAuthor
import com.tangkinhcac.app.data.model.ArticleComment
import com.tangkinhcac.app.data.model.ArticleInput
import com.tangkinhcac.app.data.model.CommentReportReason
import com.tangkinhcac.app.data.model.CommunityPage
import com.tangkinhcac.app.data.remote.community.CommunityCalls
import com.tangkinhcac.app.data.remote.community.page
import com.tangkinhcac.app.data.repository.ArticleService
import com.tangkinhcac.app.data.repository.ArticleSource
import com.tangkinhcac.app.data.repository.CommunityResult
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import retrofit2.Retrofit
import java.io.File
import java.util.Locale

internal class RetrofitArticleGateway(
    retrofit: Retrofit,
    tokenStore: AuthTokenStore,
    gson: Gson,
) : CommunityCalls(tokenStore, gson),
    ArticleService {
    private val api = retrofit.create(ArticleApi::class.java)

    override fun articles(
        source: ArticleSource,
        query: String,
        page: Int,
        done: (CommunityResult<CommunityPage<Article>>) -> Unit,
    ) = when (source) {
        ArticleSource.LATEST -> api.latest(page)
        ArticleSource.FOLLOWING -> api.following(page)
        ArticleSource.SEARCH -> api.search(query, page)
    }.mapped(done) { it.page(ArticleApiModel::domain) }

    override fun featured(done: (CommunityResult<List<Article>>) -> Unit) =
        api.featured().mapped(done) { it.data.map(ArticleApiModel::domain) }

    // shortcut: only the first 20 writers are shown; page through them once more people write.
    override fun writers(
        query: String?,
        done: (CommunityResult<List<ArticleAuthor>>) -> Unit,
    ) = (if (query == null) api.suggestedWriters() else api.writers(query))
        .mapped(done) { it.data.map(ArticleAuthorApiModel::domain) }

    override fun article(
        id: Long,
        done: (CommunityResult<Article>) -> Unit,
    ) = api.article(id).mapped(done) { it.data.domain() }

    override fun uploadImage(
        file: File,
        done: (CommunityResult<String>) -> Unit,
    ) {
        val type = if (file.extension == "jpg") "image/jpeg" else "image/${file.extension}"
        val part = MultipartBody.Part.createFormData("image", file.name, file.asRequestBody(type.toMediaType()))
        api.uploadImage(part).mapped(done) { it.data.name }
    }

    override fun publish(
        input: ArticleInput,
        key: String,
        done: (CommunityResult<Article>) -> Unit,
    ) {
        val json = input.json()
        if (input.isPrivate) json.addProperty("visibility", "private")
        api.publish(key, json).mapped(done) { it.data.domain() }
    }

    override fun update(
        id: Long,
        input: ArticleInput,
        done: (CommunityResult<Article>) -> Unit,
    ) = api.update(id, input.json()).mapped(done) { it.data.domain() }

    override fun setPrivate(
        id: Long,
        private: Boolean,
        done: (CommunityResult<Article>) -> Unit,
    ) = api
        .setVisibility(id, JsonObject().apply { addProperty("visibility", if (private) "private" else "public") })
        .mapped(done) { it.data.domain() }

    override fun delete(
        id: Long,
        done: (CommunityResult<Unit>) -> Unit,
    ) = api.delete(id).empty(done)

    private fun ArticleInput.json() =
        JsonObject().also { json ->
            json.addProperty("title", title)
            json.addProperty("subtitle", subtitle)
            json.addProperty("body", body)
            coverImage?.let { json.addProperty("cover_image", it) }
        }

    override fun comments(
        articleId: Long,
        page: Int,
        done: (CommunityResult<CommunityPage<ArticleComment>>) -> Unit,
    ) = api.comments(articleId, page).mapped(done) { it.page(ArticleCommentApiModel::domain) }

    override fun addComment(
        articleId: Long,
        body: String,
        done: (CommunityResult<ArticleComment>) -> Unit,
    ) = api
        .addComment(articleId, JsonObject().apply { addProperty("body", body) })
        .mapped(done) { it.data.domain() }

    override fun vote(
        commentId: Long,
        vote: Int,
        done: (CommunityResult<ArticleComment>) -> Unit,
    ) = (
        if (vote == 0) {
            api.removeVote(commentId)
        } else {
            api.vote(commentId, JsonObject().apply { addProperty("value", vote) })
        }
    ).mapped(done) { it.data.domain() }

    override fun report(
        commentId: Long,
        reason: CommentReportReason,
        detail: String,
        done: (CommunityResult<Unit>) -> Unit,
    ) {
        val body =
            JsonObject().apply {
                addProperty("reason", reason.name.lowercase(Locale.ROOT))
                if (detail.isNotEmpty()) addProperty("detail", detail)
            }
        api.report(commentId, body).empty(done)
    }

    override fun saveProgress(
        articleId: Long,
        percent: Int,
        done: (CommunityResult<Unit>) -> Unit,
    ) = api.saveProgress(articleId, JsonObject().apply { addProperty("percent", percent) }).empty(done)
}
