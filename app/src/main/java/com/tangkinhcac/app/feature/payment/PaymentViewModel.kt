package com.tangkinhcac.app.feature.payment

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.tangkinhcac.app.data.model.Membership
import com.tangkinhcac.app.data.model.OwnedBook
import com.tangkinhcac.app.data.model.PaymentOrder
import com.tangkinhcac.app.data.model.PaymentQuote
import com.tangkinhcac.app.data.model.PaymentSelection
import com.tangkinhcac.app.data.model.VipPackage
import com.tangkinhcac.app.data.model.Wallet
import com.tangkinhcac.app.data.repository.PaymentRepository
import com.tangkinhcac.app.data.repository.PaymentResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.util.UUID

data class PaymentState(
    val wallet: Wallet? = null,
    val walletLoading: Boolean = false,
    val isLoading: Boolean = false,
    val error: PaymentResult.Failure? = null,
    val quote: PaymentQuote? = null,
    val promoError: PaymentResult.Failure? = null,
    val order: PaymentOrder? = null,
    val packages: List<VipPackage> = emptyList(),
    val membership: Membership? = null,
    val orders: List<PaymentOrder> = emptyList(),
    val library: List<OwnedBook> = emptyList(),
    val page: Int = 0,
    val hasMore: Boolean = false,
    val loaded: Boolean = false,
    val verifyingLatePayment: Boolean = false,
    val creationUncertain: Boolean = false,
)

class PaymentViewModel(
    private val repository: PaymentRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private val _state =
        MutableStateFlow(
            PaymentState(
                creationUncertain =
                    savedState.get<Boolean>("payment_create_uncertain") == true,
            ),
        )
    val state = _state.asStateFlow()
    private var mode = ""
    val currentMode: String get() = mode
    var discountCode: String
        get() = savedState.get<String>("payment_discount_code").orEmpty()
        set(value) {
            savedState["payment_discount_code"] = value
        }

    /** The code behind the price on screen; purchases send this one, not the text still being typed. */
    var appliedCode: String?
        get() = savedState["payment_applied_code"]
        private set(value) {
            savedState["payment_applied_code"] = value
        }
    private var selection: PaymentSelection? = null
    private var cleared = false
    private var retryAt = 0L
    private var lateCheckUntil = 0L
    private var walletRequest = 0

    fun start(
        mode: String,
        selection: PaymentSelection?,
        reference: String?,
    ) {
        if (this.mode.isNotEmpty()) return
        this.mode = savedState.get<String>("payment_mode") ?: mode
        savedState["payment_mode"] = this.mode
        this.selection = selection
        if (savedState.get<String>("payment_reference") == null && reference != null) {
            savedState["payment_reference"] = reference
        }
        refresh()
    }

    fun navigate(
        mode: String,
        reference: String? = null,
    ) {
        if (_state.value.isLoading || mode !in setOf("wallet", "orders", "order", "quote")) return
        if (mode == "quote" && selection == null) return
        this.mode = mode
        savedState["payment_mode"] = mode
        savedState["payment_reference"] = reference
        _state.value =
            PaymentState(
                wallet = _state.value.wallet,
                creationUncertain = _state.value.creationUncertain && _state.value.order == null,
            )
        savedState["payment_create_uncertain"] = _state.value.creationUncertain
        refresh()
    }

    fun refresh(more: Boolean = false) {
        val reference = savedState.get<String>("payment_reference")
        if (reference != null) {
            loadOrder(reference)
            return
        }
        if (more && !_state.value.hasMore) return
        if (!begin()) return
        val page = if (more) _state.value.page + 1 else 1
        when (mode) {
            "wallet" -> repository.wallet { result -> finish(result) { copy(wallet = it) } }
            "quote" -> loadQuote(appliedCode)
            "vip" ->
                repository.membership { result ->
                    if (cleared) return@membership
                    when (result) {
                        is PaymentResult.Failure -> fail(result)
                        is PaymentResult.Success -> {
                            _state.value = _state.value.copy(membership = result.value)
                            repository.packages { packages -> finish(packages) { copy(packages = it) } }
                        }
                    }
                }
            "orders" ->
                repository.orders(page) { result ->
                    finish(result) {
                        copy(
                            orders =
                                ((if (more) orders else emptyList()) + it.items).distinctBy { item ->
                                    item.reference
                                },
                            page = it.page,
                            hasMore = it.page < it.lastPage,
                        )
                    }
                }
            "library" ->
                repository.library(page) { result ->
                    finish(result) {
                        copy(
                            library =
                                ((if (more) library else emptyList()) + it.items).distinctBy { item ->
                                    item.book.id
                                },
                            page = it.page,
                            hasMore = it.page < it.lastPage,
                        )
                    }
                }
            else -> fail(PaymentResult.Failure("SERVER"))
        }
    }

    fun applyDiscountCode() {
        val code = discountCode.trim()
        if (code.isNotEmpty() && begin()) loadQuote(code)
    }

    fun removeDiscountCode() {
        if (!begin()) return
        discountCode = ""
        loadQuote(null)
    }

    private fun loadQuote(code: String?) {
        repository.quote(requireNotNull(selection), code) { result ->
            if (cleared) return@quote
            if (result is PaymentResult.Failure && result.code.startsWith("PROMO_CODE_")) {
                rejectCode(result)
                return@quote
            }
            if (result is PaymentResult.Success) appliedCode = code
            finish(result) { copy(quote = it) }
            if (result is PaymentResult.Success) loadWallet()
        }
    }

    private fun rejectCode(error: PaymentResult.Failure) {
        // An uncertain purchase must be retried with the code it was sent with.
        if (appliedCode == null || _state.value.creationUncertain) {
            _state.value = _state.value.copy(isLoading = false, promoError = error)
            return
        }
        appliedCode = null
        _state.value = _state.value.copy(quote = null, promoError = error)
        loadQuote(null)
    }

    fun loadWallet() {
        val request = ++walletRequest
        _state.value = _state.value.copy(walletLoading = true)
        repository.wallet { result ->
            if (cleared || request != walletRequest) return@wallet
            _state.value =
                when (result) {
                    is PaymentResult.Success -> _state.value.copy(wallet = result.value, walletLoading = false)
                    is PaymentResult.Failure -> _state.value.copy(walletLoading = false, error = result)
                }
        }
    }

    fun purchase() {
        val product =
            selection ?: _state.value.quote
                ?.product
                ?.selection ?: return
        if (_state.value.quote == null && savedState.get<String>("payment_purchase_request_id") == null) return
        // A typed but unchecked code is checked first, so nobody pays full price by forgetting to apply it.
        if (!_state.value.creationUncertain && appliedCode == null && discountCode.isNotBlank()) {
            applyDiscountCode()
            return
        }
        if (_state.value.order != null || savedState.get<String>("payment_reference") != null || !begin()) return
        val requestId =
            savedState.get<String>("payment_purchase_request_id") ?: UUID.randomUUID().toString().also {
                savedState["payment_purchase_request_id"] = it
            }
        savedState["payment_create_uncertain"] = true
        repository.purchase(product, appliedCode, requestId) { result ->
            if (cleared) return@purchase
            val uncertain = isUncertain(result)
            savedState["payment_create_uncertain"] = uncertain
            if (!uncertain) savedState["payment_purchase_request_id"] = null
            _state.value = _state.value.copy(creationUncertain = uncertain)
            if (result is PaymentResult.Failure && result.code.startsWith("PROMO_CODE_")) {
                rejectCode(result)
            } else {
                acceptOrder(result)
            }
        }
    }

    fun createTopUp(amountVnd: Long) {
        val wallet = _state.value.wallet ?: return
        if (!wallet.topUpEnabled ||
            amountVnd !in wallet.topUpAmountsVnd ||
            _state.value.creationUncertain ||
            savedState.get<String>("payment_reference") != null ||
            !begin()
        ) {
            return
        }
        savedState["payment_create_uncertain"] = true
        repository.createTopUp(amountVnd) { result ->
            if (cleared) return@createTopUp
            val uncertain = isUncertain(result)
            savedState["payment_create_uncertain"] = uncertain
            _state.value = _state.value.copy(creationUncertain = uncertain)
            acceptOrder(result)
        }
    }

    private fun isUncertain(result: PaymentResult<PaymentOrder>): Boolean =
        result is PaymentResult.Failure &&
            result.code in setOf("NETWORK", "SERVER", "INTERNAL_SERVER_ERROR", "SERVICE_UNAVAILABLE")

    fun cancel() {
        val order = _state.value.order ?: return
        if (order.status != "pending" || !begin()) return
        repository.cancel(order.reference) { result -> acceptOrder(result) }
    }

    fun verifyTransferred(now: Long = System.currentTimeMillis()) {
        lateCheckUntil = now + 5 * 60_000L
        _state.value = _state.value.copy(verifyingLatePayment = true)
        refresh()
    }

    fun poll(now: Long = System.currentTimeMillis()) {
        val order = _state.value.order ?: return
        if (shouldPoll(order.status, now, lateCheckUntil)) loadOrder(order.reference)
        if (now >= lateCheckUntil && _state.value.verifyingLatePayment) {
            _state.value = _state.value.copy(verifyingLatePayment = false)
        }
    }

    private fun loadOrder(reference: String) {
        if (!begin()) return
        repository.order(reference) { result -> acceptOrder(result) }
    }

    private fun acceptOrder(result: PaymentResult<PaymentOrder>) {
        if (cleared) return
        if (result is PaymentResult.Success) {
            savedState["payment_reference"] = result.value.reference
        }
        finish(result) { copy(order = it) }
        if (result is PaymentResult.Success && result.value.status == "paid") loadWallet()
    }

    private fun begin(): Boolean {
        if (cleared || _state.value.isLoading || System.currentTimeMillis() < retryAt) return false
        _state.value = _state.value.copy(isLoading = true, error = null, promoError = null)
        return true
    }

    private fun <T> finish(
        result: PaymentResult<T>,
        update: PaymentState.(T) -> PaymentState,
    ) {
        if (cleared) return
        when (result) {
            is PaymentResult.Success ->
                _state.value =
                    _state.value.update(result.value).copy(isLoading = false, error = null, loaded = true)
            is PaymentResult.Failure -> fail(result)
        }
    }

    private fun fail(error: PaymentResult.Failure) {
        val seconds =
            error.retryAfterSeconds.takeIf { it > 0 }
                ?: if (error.code in setOf("TOO_MANY_REQUESTS", "TOO_MANY_PENDING_ORDERS")) 60L else 0L
        retryAt = System.currentTimeMillis() + seconds * 1000
        if (error.code == "UNAUTHENTICATED" || error.code == "NOT_FOUND") retryAt = Long.MAX_VALUE
        _state.value = _state.value.copy(isLoading = false, error = error)
    }

    override fun onCleared() {
        cleared = true
    }

    companion object {
        internal fun shouldPoll(
            status: String,
            now: Long,
            lateCheckUntil: Long,
        ): Boolean = status == "pending" || (status == "expired" && now < lateCheckUntil)

        internal fun canShowInstructions(
            order: PaymentOrder,
            now: Long,
        ): Boolean =
            order.status == "pending" &&
                order.instructions?.let { Instant.parse(it.expiresAt).toEpochMilli() > now } == true
    }
}
