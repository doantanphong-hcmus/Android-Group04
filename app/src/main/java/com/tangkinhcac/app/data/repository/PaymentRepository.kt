package com.tangkinhcac.app.data.repository

import com.tangkinhcac.app.data.model.BookAccess
import com.tangkinhcac.app.data.model.Membership
import com.tangkinhcac.app.data.model.OwnedBook
import com.tangkinhcac.app.data.model.PaymentOrder
import com.tangkinhcac.app.data.model.PaymentPage
import com.tangkinhcac.app.data.model.PaymentQuote
import com.tangkinhcac.app.data.model.PaymentSelection
import com.tangkinhcac.app.data.model.VipPackage
import com.tangkinhcac.app.data.model.Wallet

sealed interface PaymentResult<out T> {
    data class Success<T>(
        val value: T,
    ) : PaymentResult<T>

    data class Failure(
        val code: String,
        val requestId: String? = null,
        val retryAfterSeconds: Long = 0,
    ) : PaymentResult<Nothing>
}

interface PaymentRepository {
    fun wallet(done: (PaymentResult<Wallet>) -> Unit)

    fun createTopUp(
        amountVnd: Long,
        done: (PaymentResult<PaymentOrder>) -> Unit,
    )

    fun book(
        slug: String,
        done: (PaymentResult<BookAccess>) -> Unit,
    )

    fun packages(done: (PaymentResult<List<VipPackage>>) -> Unit)

    fun quote(
        selection: PaymentSelection,
        promoCode: String?,
        done: (PaymentResult<PaymentQuote>) -> Unit,
    )

    fun purchase(
        selection: PaymentSelection,
        promoCode: String?,
        requestId: String,
        done: (PaymentResult<PaymentOrder>) -> Unit,
    )

    fun order(
        reference: String,
        done: (PaymentResult<PaymentOrder>) -> Unit,
    )

    fun cancel(
        reference: String,
        done: (PaymentResult<PaymentOrder>) -> Unit,
    )

    fun orders(
        page: Int,
        done: (PaymentResult<PaymentPage<PaymentOrder>>) -> Unit,
    )

    fun library(
        page: Int,
        done: (PaymentResult<PaymentPage<OwnedBook>>) -> Unit,
    )

    fun membership(done: (PaymentResult<Membership>) -> Unit)
}
