package com.tangkinhcac.app.data.remote.article

import com.google.gson.JsonObject
import com.tangkinhcac.app.data.remote.community.CommunityEnvelope
import okhttp3.MultipartBody
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

internal interface ArticleApi {
    @GET("articles")
    fun latest(
        @Query("page") page: Int,
    ): Call<CommunityEnvelope<List<ArticleApiModel>>>

    @GET("articles/following")
    fun following(
        @Query("page") page: Int,
    ): Call<CommunityEnvelope<List<ArticleApiModel>>>

    @GET("articles/search")
    fun search(
        @Query("q") query: String,
        @Query("page") page: Int,
    ): Call<CommunityEnvelope<List<ArticleApiModel>>>

    @GET("articles/featured")
    fun featured(): Call<CommunityEnvelope<List<ArticleApiModel>>>

    @GET("articles/writers")
    fun writers(
        @Query("q") query: String,
    ): Call<CommunityEnvelope<List<ArticleAuthorApiModel>>>

    @GET("articles/writers/suggested")
    fun suggestedWriters(): Call<CommunityEnvelope<List<ArticleAuthorApiModel>>>

    @GET("articles/{id}")
    fun article(
        @Path("id") id: Long,
    ): Call<CommunityEnvelope<ArticleApiModel>>

    @Multipart
    @POST("article-images")
    fun uploadImage(
        @Part image: MultipartBody.Part,
    ): Call<CommunityEnvelope<ArticleImageApiModel>>

    @POST("articles")
    fun publish(
        @Header("Idempotency-Key") key: String,
        @Body input: JsonObject,
    ): Call<CommunityEnvelope<ArticleApiModel>>

    @PATCH("articles/{id}")
    fun update(
        @Path("id") id: Long,
        @Body input: JsonObject,
    ): Call<CommunityEnvelope<ArticleApiModel>>

    @PUT("articles/{id}/visibility")
    fun setVisibility(
        @Path("id") id: Long,
        @Body input: JsonObject,
    ): Call<CommunityEnvelope<ArticleApiModel>>

    @DELETE("articles/{id}")
    fun delete(
        @Path("id") id: Long,
    ): Call<Unit>

    @GET("articles/{id}/comments")
    fun comments(
        @Path("id") articleId: Long,
        @Query("page") page: Int,
    ): Call<CommunityEnvelope<List<ArticleCommentApiModel>>>

    @POST("articles/{id}/comments")
    fun addComment(
        @Path("id") articleId: Long,
        @Body input: JsonObject,
    ): Call<CommunityEnvelope<ArticleCommentApiModel>>

    @PUT("article-comments/{id}/vote")
    fun vote(
        @Path("id") commentId: Long,
        @Body input: JsonObject,
    ): Call<CommunityEnvelope<ArticleCommentApiModel>>

    @DELETE("article-comments/{id}/vote")
    fun removeVote(
        @Path("id") commentId: Long,
    ): Call<CommunityEnvelope<ArticleCommentApiModel>>

    @POST("article-comments/{id}/reports")
    fun report(
        @Path("id") commentId: Long,
        @Body input: JsonObject,
    ): Call<Unit>

    @PUT("me/article-progress/{id}")
    fun saveProgress(
        @Path("id") articleId: Long,
        @Body input: JsonObject,
    ): Call<Unit>
}
