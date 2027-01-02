package com.tangkinhcac.app.data.model

data class Wallet(
    val balanceVnd: Long,
    val topUpAmountsVnd: List<Long>,
    val topUpEnabled: Boolean,
)

data class PaymentSelection(
    val bookId: Long? = null,
    val packageCode: String? = null,
) {
    init {
        require((bookId != null) != (packageCode != null))
        require(bookId == null || bookId > 0)
        require(packageCode == null || packageCode.isNotBlank())
    }

    val type: String get() = if (bookId != null) "book" else "vip_package"
}

data class PaymentBook(
    val id: Long,
    val slug: String,
    val title: String,
    val accessLevel: String,
)

data class BookAccess(
    val book: PaymentBook,
    val author: String,
    val synopsis: String,
    val priceVnd: Long?,
    val vipPriceVnd: Long?,
    val isPurchasable: Boolean,
    val isOwned: Boolean,
    val canAccess: Boolean,
    val accessReason: String?,
    val hasEpub: Boolean,
    val hasAudiobook: Boolean,
)

data class VipPackage(
    val code: String,
    val name: String,
    val priceVnd: Long,
    val durationDays: Int,
    val startsAt: String,
    val expiresAt: String,
    val renewalNote: String,
)

data class PaymentProduct(
    val type: String,
    val book: PaymentBook?,
    val packageCode: String?,
    val packageName: String?,
) {
    val title: String get() = book?.title ?: packageName.orEmpty()
    val selection: PaymentSelection get() = PaymentSelection(book?.id, packageCode)
    val isTopUp: Boolean get() = type in setOf("top_up", "wallet_top_up")
}

data class PaymentDiscount(
    val type: String,
    val code: String?,
    val percent: Int,
    val amountVnd: Long,
)

data class PaymentQuote(
    val product: PaymentProduct,
    val listPriceVnd: Long,
    val discounts: List<PaymentDiscount>,
    val amountVnd: Long,
    val durationDays: Int?,
    val startsAt: String?,
    val expiresAt: String?,
    val benefits: String,
)

data class PaymentInstructions(
    val bankName: String,
    val accountNumber: String,
    val accountName: String,
    val amountVnd: Long,
    val transferContent: String,
    val qrPayload: String,
    val expiresAt: String,
)

data class PaymentFulfilment(
    val type: String,
    val acquiredAt: String,
    val startsAt: String?,
    val endsAt: String?,
    val revokedAt: String?,
)

data class PaymentOrder(
    val reference: String,
    val status: String,
    val reviewReason: String?,
    val refundStatus: String,
    val product: PaymentProduct,
    val listPriceVnd: Long,
    val discountVnd: Long,
    val amountVnd: Long,
    val durationDays: Int?,
    val createdAt: String,
    val expiresAt: String?,
    val paidAt: String?,
    val fulfilment: PaymentFulfilment?,
    val instructions: PaymentInstructions?,
    val supportMessage: String?,
    val supportContact: String?,
)

data class OwnedBook(
    val book: PaymentBook,
    val acquiredAt: String,
    val orderReference: String?,
)

data class VipPeriod(
    val orderReference: String,
    val packageCode: String,
    val startsAt: String,
    val endsAt: String,
    val revokedAt: String?,
)

data class Membership(
    val isActive: Boolean,
    val expiresAt: String?,
    val periods: List<VipPeriod>,
)

data class PaymentPage<T>(
    val items: List<T>,
    val page: Int,
    val lastPage: Int,
)
