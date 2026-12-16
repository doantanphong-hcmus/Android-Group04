package com.tangkinhcac.app.feature.payment

import com.google.gson.JsonParser
import com.tangkinhcac.app.data.model.BookAccess
import com.tangkinhcac.app.data.model.Membership
import com.tangkinhcac.app.data.model.OwnedBook
import com.tangkinhcac.app.data.model.PaymentOrder
import com.tangkinhcac.app.data.model.PaymentPage
import com.tangkinhcac.app.data.model.PaymentQuote
import com.tangkinhcac.app.data.model.PaymentSelection
import com.tangkinhcac.app.data.model.VipPackage
import com.tangkinhcac.app.data.remote.payment.order
import com.tangkinhcac.app.data.remote.payment.quote
import com.tangkinhcac.app.data.repository.PaymentRepository
import com.tangkinhcac.app.data.repository.PaymentResult

internal object PaymentFixtures {
    const val PRODUCT = """
        {"type":"book",
        "book":{"id":12,
        "slug":"tay-du-ky",
        "title":"Tây Du Ký",
        "access_level":"premium"},
        "vip_package":null}
    """
    val quoteJson = """
        {"product":$PRODUCT,
        "list_price_vnd":49000,
        "discount_vnd":4900,
        "amount_vnd":44100,
        "vip_duration_days":null,
        "vip_starts_at":null,
        "vip_expires_at":null,
        "benefits":"Permanent ebook and audiobook"}
    """
    val orderJson = """
        {"reference":"TKC7H2K9QXM",
        "status":"pending",
        "review_reason":null,
        "refund_status":"none",
        "product":$PRODUCT,
        "list_price_vnd":49000,
        "discount_vnd":4900,
        "amount_vnd":44100,
        "vip_duration_days":null,
        "created_at":"2026-12-10T07:00:00Z",
        "expires_at":"2099-12-10T07:30:00Z",
        "paid_at":null,
        "fulfilment":null,
        "instructions":{"bank_name":"BIDV",
        "account_name":"TEST RECEIVER",
        "account_number":"962470001",
        "amount_vnd":44100,
        "transfer_content":"TKC7H2K9QXM",
        "qr_payload":"EXACT SERVER QR PAYLOAD",
        "expires_at":"2099-12-10T07:30:00Z"},
        "support":{"message":"Do not pay twice",
        "contact":"support@example.com"}}
    """

    fun quote() = JsonParser.parseString(quoteJson).asJsonObject.quote()

    fun order() = JsonParser.parseString(orderJson).asJsonObject.order()
}

internal class FakePaymentRepository : PaymentRepository {
    var creates = 0
    var reads = 0
    var quotes = 0
    var createDone: ((PaymentResult<PaymentOrder>) -> Unit)? = null
    var orderDone: ((PaymentResult<PaymentOrder>) -> Unit)? = null
    var bookResult: PaymentResult<BookAccess> = PaymentResult.Failure("SERVER")

    override fun book(
        slug: String,
        done: (PaymentResult<BookAccess>) -> Unit,
    ) = done(bookResult)

    override fun packages(done: (PaymentResult<List<VipPackage>>) -> Unit) = done(PaymentResult.Success(emptyList()))

    override fun quote(
        selection: PaymentSelection,
        done: (PaymentResult<PaymentQuote>) -> Unit,
    ) {
        quotes++
        done(PaymentResult.Success(PaymentFixtures.quote()))
    }

    override fun createOrder(
        selection: PaymentSelection,
        done: (PaymentResult<PaymentOrder>) -> Unit,
    ) {
        creates++
        createDone = done
    }

    override fun order(
        reference: String,
        done: (PaymentResult<PaymentOrder>) -> Unit,
    ) {
        reads++
        orderDone = done
    }

    override fun cancel(
        reference: String,
        done: (PaymentResult<PaymentOrder>) -> Unit,
    ) = done(PaymentResult.Success(PaymentFixtures.order().copy(status = "cancelled", instructions = null)))

    override fun orders(
        page: Int,
        done: (PaymentResult<PaymentPage<PaymentOrder>>) -> Unit,
    ) = done(PaymentResult.Success(PaymentPage(listOf(PaymentFixtures.order()), page, 2)))

    override fun library(
        page: Int,
        done: (PaymentResult<PaymentPage<OwnedBook>>) -> Unit,
    ) = done(PaymentResult.Success(PaymentPage(emptyList(), page, 1)))

    override fun membership(done: (PaymentResult<Membership>) -> Unit) =
        done(PaymentResult.Success(Membership(false, null, emptyList())))
}
