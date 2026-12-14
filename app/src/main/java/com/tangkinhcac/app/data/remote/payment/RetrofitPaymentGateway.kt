package com.tangkinhcac.app.data.remote.payment

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.tangkinhcac.app.data.local.auth.AuthTokenStore
import com.tangkinhcac.app.data.model.BookAccess
import com.tangkinhcac.app.data.model.Membership
import com.tangkinhcac.app.data.model.OwnedBook
import com.tangkinhcac.app.data.model.PaymentOrder
import com.tangkinhcac.app.data.model.PaymentPage
import com.tangkinhcac.app.data.model.PaymentQuote
import com.tangkinhcac.app.data.model.PaymentSelection
import com.tangkinhcac.app.data.model.VipPackage
import com.tangkinhcac.app.data.repository.PaymentRepository
import com.tangkinhcac.app.data.repository.PaymentResult
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import retrofit2.Retrofit
import java.io.IOException

internal class RetrofitPaymentGateway(
    retrofit: Retrofit,
    private val tokenStore: AuthTokenStore,
    private val gson: Gson,
) : PaymentRepository {
    private val api = retrofit.create(PaymentApi::class.java)

    override fun book(
        slug: String,
        done: (PaymentResult<BookAccess>) -> Unit,
    ) = api.book(slug).mapped(done) { it.getAsJsonObject("data").bookAccess() }

    override fun packages(done: (PaymentResult<List<VipPackage>>) -> Unit) =
        api.packages().mapped(done) { it.getAsJsonArray("data").map { item -> item.asJsonObject.vipPackage() } }

    override fun quote(
        selection: PaymentSelection,
        done: (PaymentResult<PaymentQuote>) -> Unit,
    ) = api
        .quote(
            selection.type,
            selection.bookId,
            selection.packageCode,
        ).mapped(done) { it.getAsJsonObject("data").quote() }

    override fun createOrder(
        selection: PaymentSelection,
        done: (PaymentResult<PaymentOrder>) -> Unit,
    ) = api.create(selection.body()).mapped(done) { it.getAsJsonObject("data").order() }

    override fun order(
        reference: String,
        done: (PaymentResult<PaymentOrder>) -> Unit,
    ) = api.order(reference).mapped(done) { it.getAsJsonObject("data").order() }

    override fun cancel(
        reference: String,
        done: (PaymentResult<PaymentOrder>) -> Unit,
    ) = api.cancel(reference).mapped(done) { it.getAsJsonObject("data").order() }

    override fun orders(
        page: Int,
        done: (PaymentResult<PaymentPage<PaymentOrder>>) -> Unit,
    ) = api.orders(page).mapped(done) { it.page(JsonObject::order) }

    override fun library(
        page: Int,
        done: (PaymentResult<PaymentPage<OwnedBook>>) -> Unit,
    ) = api.library(page).mapped(done) { it.page(JsonObject::ownedBook) }

    override fun membership(done: (PaymentResult<Membership>) -> Unit) =
        api.membership().mapped(done) { it.getAsJsonObject("data").membership() }

    private fun <T> Call<JsonObject>.mapped(
        done: (PaymentResult<T>) -> Unit,
        map: (JsonObject) -> T,
    ) {
        enqueue(
            object : Callback<JsonObject> {
                override fun onResponse(
                    call: Call<JsonObject>,
                    response: Response<JsonObject>,
                ) {
                    if (!response.isSuccessful) {
                        if (response.code() == 401) tokenStore.clear()
                        val error =
                            response.errorBody()?.use {
                                runCatching {
                                    gson
                                        .fromJson(
                                            it.charStream(),
                                            JsonObject::class.java,
                                        )?.getAsJsonObject("error")
                                }.getOrNull()
                            }
                        done(
                            PaymentResult.Failure(
                                if (response.code() ==
                                    401
                                ) {
                                    "UNAUTHENTICATED"
                                } else {
                                    error?.optionalText("code") ?: "SERVER"
                                },
                                error?.optionalText("request_id") ?: response.headers()["X-Request-ID"],
                                response.headers()["Retry-After"]?.toLongOrNull()?.coerceIn(1, 3600) ?: 0,
                            ),
                        )
                        return
                    }
                    val result =
                        try {
                            PaymentResult.Success(map(requireNotNull(response.body())))
                        } catch (_: RuntimeException) {
                            PaymentResult.Failure("SERVER", response.headers()["X-Request-ID"])
                        }
                    done(result)
                }

                override fun onFailure(
                    call: Call<JsonObject>,
                    error: Throwable,
                ) {
                    done(PaymentResult.Failure(if (error is IOException) "NETWORK" else "SERVER"))
                }
            },
        )
    }
}
