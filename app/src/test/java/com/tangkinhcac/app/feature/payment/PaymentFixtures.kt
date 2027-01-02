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
import com.tangkinhcac.app.data.model.Wallet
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
        "discounts":[{"type":"vip_member","code":null,"percent":10,"amount_vnd":4900}],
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

    fun paidOrderJson(): String =
        JsonParser
            .parseString(orderJson)
            .asJsonObject
            .apply {
                addProperty("status", "paid")
                add("expires_at", com.google.gson.JsonNull.INSTANCE)
                add("instructions", com.google.gson.JsonNull.INSTANCE)
                add("support", com.google.gson.JsonNull.INSTANCE)
                add(
                    "fulfilment",
                    JsonParser.parseString("""{"type":"book_ownership","acquired_at":"2026-12-10T07:01:00Z"}"""),
                )
            }.toString()

    fun topUpJson(): String =
        JsonParser
            .parseString(orderJson)
            .asJsonObject
            .apply {
                add("product", JsonParser.parseString("""{"type":"wallet_top_up","book":null,"vip_package":null}"""))
                addProperty("amount_vnd", 100000)
                addProperty("list_price_vnd", 100000)
                addProperty("discount_vnd", 0)
                getAsJsonObject("instructions").addProperty("amount_vnd", 100000)
            }.toString()
}

internal class FakePaymentRepository : PaymentRepository {
    val requestIds = mutableListOf<String>()
    var walletReads = 0
    var topUps = 0
    var topUpAmount: Long? = null
    var topUpDone: ((PaymentResult<PaymentOrder>) -> Unit)? = null
    var walletResult: PaymentResult<Wallet> = PaymentResult.Success(Wallet(100000, listOf(50000, 100000), true))

    override fun wallet(done: (PaymentResult<Wallet>) -> Unit) {
        walletReads++
        done(walletResult)
    }

    override fun createTopUp(
        amountVnd: Long,
        done: (PaymentResult<PaymentOrder>) -> Unit,
    ) {
        topUps++
        topUpAmount = amountVnd
        topUpDone = done
    }

    val quoteCodes = mutableListOf<String?>()
    val purchaseCodes = mutableListOf<String?>()
    var promoError: PaymentResult.Failure? = null
    var creates = 0
    var reads = 0
    var quotes = 0
    var quoteResult: PaymentResult<PaymentQuote> = PaymentResult.Success(PaymentFixtures.quote())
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
        promoCode: String?,
        done: (PaymentResult<PaymentQuote>) -> Unit,
    ) {
        quotes++
        quoteCodes.add(promoCode)
        done(promoError?.takeIf { promoCode != null } ?: quoteResult)
    }

    override fun purchase(
        selection: PaymentSelection,
        promoCode: String?,
        requestId: String,
        done: (PaymentResult<PaymentOrder>) -> Unit,
    ) {
        requestIds.add(requestId)
        purchaseCodes.add(promoCode)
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
