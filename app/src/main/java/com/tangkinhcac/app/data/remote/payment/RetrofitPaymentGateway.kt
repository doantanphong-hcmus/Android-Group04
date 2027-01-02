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
import com.tangkinhcac.app.data.model.Wallet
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

    override fun wallet(done: (PaymentResult<Wallet>) -> Unit) =
        api.wallet().mapped(done) { it.getAsJsonObject("data").wallet() }

    override fun createTopUp(
        amountVnd: Long,
        done: (PaymentResult<PaymentOrder>) -> Unit,
    ) = api
        .topUp(JsonObject().apply { addProperty("amount_vnd", amountVnd) })
        .mapped(done) {
            it.getAsJsonObject("data").order().also { order ->
                require(order.product.isTopUp && order.amountVnd == amountVnd)
            }
        }

    override fun book(
        slug: String,
        done: (PaymentResult<BookAccess>) -> Unit,
    ) = api.book(slug).mapped(done) { it.getAsJsonObject("data").bookAccess() }

    override fun packages(done: (PaymentResult<List<VipPackage>>) -> Unit) =
        api.packages().mapped(done) { it.getAsJsonArray("data").map { item -> item.asJsonObject.vipPackage() } }

    override fun quote(
        selection: PaymentSelection,
        promoCode: String?,
        done: (PaymentResult<PaymentQuote>) -> Unit,
    ) = api
        .quote(
            selection.type,
            selection.bookId,
            selection.packageCode,
            promoCode,
        ).mapped(done) {
            it.getAsJsonObject("data").quote().also { quote ->
                require(promoCode == null || quote.discounts.any { discount -> discount.type == "promo_code" })
            }
        }

    override fun purchase(
        selection: PaymentSelection,
        promoCode: String?,
        requestId: String,
        done: (PaymentResult<PaymentOrder>) -> Unit,
    ) = api
        .purchase(
            selection.body().apply {
                promoCode?.let { addProperty("promo_code", it) }
                addProperty("request_id", requestId)
            },
        ).mapped(done) {
            it.getAsJsonObject("data").order().also { order ->
                require(order.status == "paid" && !order.product.isTopUp && order.product.selection == selection)
            }
        }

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
        val token = tokenStore.token
        enqueue(
            object : Callback<JsonObject> {
                override fun onResponse(
                    call: Call<JsonObject>,
                    response: Response<JsonObject>,
                ) {
                    if (token != tokenStore.token) {
                        response.errorBody()?.close()
                        done(PaymentResult.Failure("UNAUTHENTICATED"))
                        return
                    }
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
