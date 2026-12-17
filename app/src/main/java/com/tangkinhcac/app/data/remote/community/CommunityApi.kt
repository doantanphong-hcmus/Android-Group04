package com.tangkinhcac.app.data.remote.community

import com.google.gson.JsonObject
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

internal interface CommunityApi {
    @GET("community/{path}")
    fun posts(
        @Path("path", encoded = true) path: String,
        @Query("page") page: Int,
        @Query("q") query: String?,
        @Query("per_page") perPage: Int = 20,
    ): Call<CommunityEnvelope<List<PostApiModel>>>

    @GET("community/posts/{id}")
    fun post(
        @Path("id") id: Long,
    ): Call<CommunityEnvelope<PostApiModel>>

    @POST("community/posts")
    fun createPost(
        @Body input: RequestBody,
    ): Call<CommunityEnvelope<PostApiModel>>

    @PATCH("community/posts/{id}")
    fun updatePost(
        @Path("id") id: Long,
        @Body input: RequestBody,
    ): Call<CommunityEnvelope<PostApiModel>>

    @DELETE("community/posts/{id}")
    fun deletePost(
        @Path("id") id: Long,
    ): Call<Unit>

    @PUT("community/posts/{id}/{reaction}")
    fun react(
        @Path("id") id: Long,
        @Path("reaction") reaction: String,
    ): Call<CommunityEnvelope<PostApiModel>>

    @DELETE("community/posts/{id}/{reaction}")
    fun unreact(
        @Path("id") id: Long,
        @Path("reaction") reaction: String,
    ): Call<CommunityEnvelope<PostApiModel>>

    @GET("community/posts/{id}/comments")
    fun comments(
        @Path("id") id: Long,
        @Query("page") page: Int,
    ): Call<CommunityEnvelope<List<CommentApiModel>>>

    @GET("community/comments/{id}/replies")
    fun replies(
        @Path("id") id: Long,
        @Query("page") page: Int,
    ): Call<CommunityEnvelope<List<CommentApiModel>>>

    @POST("community/posts/{id}/comments")
    fun createComment(
        @Path("id") id: Long,
        @Body input: JsonObject,
    ): Call<CommunityEnvelope<CommentApiModel>>

    @PATCH("community/comments/{id}")
    fun updateComment(
        @Path("id") id: Long,
        @Body input: JsonObject,
    ): Call<CommunityEnvelope<CommentApiModel>>

    @DELETE("community/comments/{id}")
    fun deleteComment(
        @Path("id") id: Long,
    ): Call<Unit>

    @PUT("community/comments/{id}/like")
    fun likeComment(
        @Path("id") id: Long,
    ): Call<CommunityEnvelope<CommentApiModel>>

    @DELETE("community/comments/{id}/like")
    fun unlikeComment(
        @Path("id") id: Long,
    ): Call<CommunityEnvelope<CommentApiModel>>

    @GET("community/topics")
    fun topics(): Call<CommunityEnvelope<List<TopicApiModel>>>

    @GET("books")
    fun books(
        @Query("q") query: String,
        @Query("page") page: Int,
    ): Call<CommunityEnvelope<List<BookApiModel>>>

    @Multipart
    @POST("community/post-images")
    fun upload(
        @Part image: MultipartBody.Part,
    ): Call<CommunityEnvelope<ImageApiModel>>

    @DELETE("community/post-images/{id}")
    fun deleteImage(
        @Path("id") id: Long,
    ): Call<Unit>

    @GET("community/users/{id}")
    fun profile(
        @Path("id") id: Long,
    ): Call<CommunityEnvelope<ProfileApiModel>>

    @PUT("community/users/{id}/follow")
    fun follow(
        @Path("id") id: Long,
    ): Call<CommunityEnvelope<ProfileApiModel>>

    @DELETE("community/users/{id}/follow")
    fun unfollow(
        @Path("id") id: Long,
    ): Call<CommunityEnvelope<ProfileApiModel>>

    @GET("community/notifications")
    fun notifications(
        @Query("page") page: Int,
    ): Call<CommunityEnvelope<List<NotificationApiModel>>>

    @PATCH("community/notifications/{id}/read")
    fun readNotification(
        @Path("id") id: Long,
    ): Call<CommunityEnvelope<NotificationApiModel>>

    @POST("community/notifications/read-all")
    fun readAllNotifications(): Call<CommunityEnvelope<JsonObject>>
}
