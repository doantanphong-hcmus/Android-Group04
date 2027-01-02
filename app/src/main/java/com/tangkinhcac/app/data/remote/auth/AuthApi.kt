package com.tangkinhcac.app.data.remote.auth

import okhttp3.MultipartBody
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path

internal interface AuthApi {
    @POST("auth/register")
    fun register(
        @Body request: RegisterApiRequest,
    ): Call<RegisterApiResponse>

    @POST("auth/login")
    fun login(
        @Body request: LoginApiRequest,
    ): Call<LoginApiResponse>

    @POST("auth/social/{provider}")
    fun socialLogin(
        @Path("provider") provider: String,
        @Body request: SocialLoginApiRequest,
    ): Call<LoginApiResponse>

    @GET("auth/me")
    fun getCurrentUser(): Call<CurrentUserApiResponse>

    @Multipart
    @POST("me/{kind}")
    fun uploadProfileImage(
        @Path("kind") kind: String,
        @Part image: MultipartBody.Part,
    ): Call<CurrentUserApiResponse>

    @POST("auth/logout")
    fun logout(): Call<Unit>
}
