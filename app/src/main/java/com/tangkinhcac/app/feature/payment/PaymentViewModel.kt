package com.tangkinhcac.app.feature.payment

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.tangkinhcac.app.data.model.Membership
import com.tangkinhcac.app.data.model.OwnedBook
import com.tangkinhcac.app.data.model.PaymentOrder
import com.tangkinhcac.app.data.model.PaymentQuote
import com.tangkinhcac.app.data.model.PaymentSelection
import com.tangkinhcac.app.data.model.VipPackage
import com.tangkinhcac.app.data.repository.PaymentRepository
import com.tangkinhcac.app.data.repository.PaymentResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant

data class PaymentState(
    val isLoading: Boolean = false,
    val error: PaymentResult.Failure? = null,
    val quote: PaymentQuote? = null,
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
    private var selection: PaymentSelection? = null
    private var cleared = false
    private var retryAt = 0L
    private var lateCheckUntil = 0L

    fun start(
        mode: String,
        selection: PaymentSelection?,
        reference: String?,
    ) {
        if (this.mode.isNotEmpty()) return
        this.mode = mode
        this.selection = selection
        if (savedState.get<String>("payment_reference") == null && reference != null) {
            savedState["payment_reference"] = reference
        }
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
            "quote" ->
                repository.quote(requireNotNull(selection)) { result ->
                    finish(result) { copy(quote = it) }
                }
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

    fun createOrder() {
        val quote = _state.value.quote ?: return
        if (_state.value.creationUncertain ||
            _state.value.order != null ||
            savedState.get<String>("payment_reference") != null ||
            !begin()
        ) {
            return
        }
        // Resolve a lost create response through history before requesting another VIP period.
        savedState["payment_create_uncertain"] = true
        repository.createOrder(quote.product.selection) { result ->
            if (cleared) return@createOrder
            val uncertain =
                result is PaymentResult.Failure &&
                    result.code in setOf("NETWORK", "SERVER", "INTERNAL_SERVER_ERROR", "SERVICE_UNAVAILABLE")
            savedState["payment_create_uncertain"] = uncertain
            _state.value = _state.value.copy(creationUncertain = uncertain)
            acceptOrder(result)
        }
    }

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
    }

    private fun begin(): Boolean {
        if (cleared || _state.value.isLoading || System.currentTimeMillis() < retryAt) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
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
                ?: if (error.code == "NETWORK" || error.code == "SERVER") 15L else 60L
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
