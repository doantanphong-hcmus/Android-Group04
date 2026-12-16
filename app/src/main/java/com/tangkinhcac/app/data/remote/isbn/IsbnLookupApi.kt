package com.tangkinhcac.app.data.remote.isbn

import com.google.gson.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

internal interface IsbnLookupApi {
    @POST("books/isbn-lookup")
    suspend fun lookup(
        @Body input: Map<String, String>,
    ): Response<JsonObject>
}
