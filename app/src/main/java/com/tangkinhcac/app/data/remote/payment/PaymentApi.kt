package com.tangkinhcac.app.data.remote.payment

import com.google.gson.JsonObject
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

internal interface PaymentApi {
    @GET("me/wallet")
    fun wallet(): Call<JsonObject>

    @POST("payments/top-ups")
    fun topUp(
        @Body input: JsonObject,
    ): Call<JsonObject>

    @GET("books/{book}")
    fun book(
        @Path("book") slug: String,
    ): Call<JsonObject>

    @GET("payments/vip-packages")
    fun packages(): Call<JsonObject>

    @GET("payments/quote")
    fun quote(
        @Query("product_type") type: String,
        @Query("book_id") bookId: Long?,
        @Query("package_code") packageCode: String?,
        @Query("promo_code") promoCode: String?,
    ): Call<JsonObject>

    @POST("payments/purchases")
    fun purchase(
        @Body input: JsonObject,
    ): Call<JsonObject>

    @GET("payments/orders/{reference}")
    fun order(
        @Path("reference") reference: String,
    ): Call<JsonObject>

    @POST("payments/orders/{reference}/cancel")
    fun cancel(
        @Path("reference") reference: String,
    ): Call<JsonObject>

    @GET("payments/orders")
    fun orders(
        @Query("page") page: Int,
    ): Call<JsonObject>

    @GET("me/library")
    fun library(
        @Query("page") page: Int,
    ): Call<JsonObject>

    @GET("me/membership")
    fun membership(): Call<JsonObject>
}
