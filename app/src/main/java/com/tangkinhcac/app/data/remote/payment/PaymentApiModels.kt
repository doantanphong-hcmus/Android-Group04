package com.tangkinhcac.app.data.remote.payment

import com.google.gson.JsonObject
import com.tangkinhcac.app.data.model.BookAccess
import com.tangkinhcac.app.data.model.Membership
import com.tangkinhcac.app.data.model.OwnedBook
import com.tangkinhcac.app.data.model.PaymentBook
import com.tangkinhcac.app.data.model.PaymentDiscount
import com.tangkinhcac.app.data.model.PaymentFulfilment
import com.tangkinhcac.app.data.model.PaymentInstructions
import com.tangkinhcac.app.data.model.PaymentOrder
import com.tangkinhcac.app.data.model.PaymentPage
import com.tangkinhcac.app.data.model.PaymentProduct
import com.tangkinhcac.app.data.model.PaymentQuote
import com.tangkinhcac.app.data.model.PaymentSelection
import com.tangkinhcac.app.data.model.VipPackage
import com.tangkinhcac.app.data.model.VipPeriod
import com.tangkinhcac.app.data.model.Wallet
import java.time.Instant

internal fun PaymentSelection.body() =
    JsonObject().apply {
        addProperty("product_type", type)
        bookId?.let { addProperty("book_id", it) }
        packageCode?.let { addProperty("package_code", it) }
    }

internal fun JsonObject.text(key: String): String = requireNotNull(optionalText(key))

internal fun JsonObject.optionalText(key: String): String? = get(key)?.takeUnless { it.isJsonNull }?.asString

private fun JsonObject.money(key: String): Long = text(key).toLong().also { require(it >= 0) }

private fun JsonObject.date(key: String): String = text(key).also { Instant.parse(it) }

private fun JsonObject.optionalDate(key: String): String? = optionalText(key)?.also { Instant.parse(it) }

internal fun JsonObject.wallet() =
    Wallet(
        money("balance_vnd"),
        getAsJsonArray("top_up_amounts_vnd")
            .map {
                it.asString.toLong().also { amount ->
                    require(amount > 0)
                }
            }.distinct(),
        text("top_up_enabled").toBooleanStrict(),
    )

internal fun JsonObject.paymentBook() =
    PaymentBook(
        text("id").toLong().also { require(it > 0) },
        text("slug"),
        text("title"),
        text("access_level"),
    )

internal fun JsonObject.bookAccess() =
    BookAccess(
        paymentBook(),
        getAsJsonObject("author").text("name"),
        optionalText("synopsis").orEmpty(),
        optionalText("price_vnd")?.toLong(),
        optionalText("vip_price_vnd")?.toLong(),
        text("is_purchasable").toBooleanStrict(),
        text("is_owned").toBooleanStrict(),
        text("can_access").toBooleanStrict(),
        optionalText("access_reason"),
        text("has_epub").toBooleanStrict(),
        text("has_audiobook").toBooleanStrict(),
    )

internal fun JsonObject.vipPackage() =
    VipPackage(
        text("code"),
        text("name"),
        money("price_vnd"),
        text("duration_days").toInt(),
        date("projected_starts_at"),
        date("projected_expires_at"),
        text("renewal_note"),
    )

private fun JsonObject.product(): PaymentProduct {
    val book = get("book")?.takeUnless { it.isJsonNull }?.asJsonObject?.paymentBook()
    val pack = get("vip_package")?.takeUnless { it.isJsonNull }?.asJsonObject
    val type = text("type")
    require(
        (type == "book" && book != null && pack == null) ||
            (type == "vip_package" && pack != null && book == null) ||
            (type in setOf("top_up", "wallet_top_up") && book == null && pack == null),
    )
    return PaymentProduct(type, book, pack?.text("code"), pack?.text("name"))
}

internal fun JsonObject.quote(): PaymentQuote {
    val list = money("list_price_vnd")
    val discount = money("discount_vnd")
    val amount = money("amount_vnd")
    require(amount > 0 && list - discount == amount)
    val discounts =
        getAsJsonArray("discounts").map { entry ->
            entry.asJsonObject.let {
                PaymentDiscount(
                    it.text("type"),
                    it.optionalText("code"),
                    it.text("percent").toInt(),
                    it.money("amount_vnd"),
                )
            }
        }
    require(discounts.sumOf { it.amountVnd } == discount)
    return PaymentQuote(
        getAsJsonObject("product").product(),
        list,
        discounts,
        amount,
        optionalText("vip_duration_days")?.toInt(),
        optionalDate("vip_starts_at"),
        optionalDate("vip_expires_at"),
        text("benefits"),
    )
}

internal fun JsonObject.order(): PaymentOrder {
    val product = getAsJsonObject("product").product()
    val status = text("status")
    require(status in setOf("pending", "paid", "expired", "cancelled", "under_review"))
    val refund = text("refund_status")
    require(refund in setOf("none", "pending", "completed"))
    val amount = money("amount_vnd")
    val list = money("list_price_vnd")
    val discount = money("discount_vnd")
    require(amount > 0 && list - discount == amount)
    val fulfilment =
        get("fulfilment")?.takeUnless { it.isJsonNull }?.asJsonObject?.let {
            PaymentFulfilment(
                it.text("type"),
                it.date("acquired_at"),
                it.optionalDate("starts_at"),
                it.optionalDate("ends_at"),
                it.optionalDate("revoked_at"),
            )
        }
    require(status != "paid" || fulfilment != null)
    if (status == "paid") {
        require(
            fulfilment?.type ==
                when {
                    product.isTopUp -> "wallet_credit"
                    product.type == "book" -> "book_ownership"
                    else -> "vip_period"
                },
        )
    }
    val instructions =
        get("instructions")?.takeUnless { it.isJsonNull }?.asJsonObject?.let {
            require(status == "pending" && it.money("amount_vnd") == amount)
            PaymentInstructions(
                it.text("bank_name"),
                it.text("account_number"),
                it.text("account_name"),
                amount,
                it.text("transfer_content"),
                it.text("qr_payload").also { payload -> require(payload.isNotBlank()) },
                it.date("expires_at"),
            )
        }
    val support = get("support")?.takeUnless { it.isJsonNull }?.asJsonObject
    return PaymentOrder(
        text("reference").also { require(it.matches(Regex("TKC[0-9A-HJKMNP-TV-Z]{8}"))) },
        status,
        optionalText("review_reason"),
        refund,
        product,
        list,
        discount,
        amount,
        optionalText("vip_duration_days")?.toInt(),
        date("created_at"),
        optionalDate("expires_at"),
        optionalDate("paid_at"),
        fulfilment,
        instructions,
        support?.optionalText("message"),
        support?.optionalText("contact"),
    )
}

internal fun JsonObject.ownedBook() =
    OwnedBook(
        getAsJsonObject("book").paymentBook(),
        date("acquired_at"),
        optionalText("order_reference"),
    )

internal fun JsonObject.membership() =
    Membership(
        text("is_active").toBooleanStrict(),
        optionalDate("expires_at"),
        getAsJsonArray("periods").map { entry ->
            entry.asJsonObject.let {
                VipPeriod(
                    it.text("order_reference"),
                    it.text("package_code"),
                    it.date("starts_at"),
                    it.date("ends_at"),
                    it.optionalDate("revoked_at"),
                )
            }
        },
    )

internal fun <T> JsonObject.page(map: (JsonObject) -> T): PaymentPage<T> {
    val meta = getAsJsonObject("meta")
    val page = meta.text("current_page").toInt()
    val last = meta.text("last_page").toInt()
    require(page > 0 && last > 0)
    return PaymentPage(getAsJsonArray("data").map { map(it.asJsonObject) }, page, last)
}
