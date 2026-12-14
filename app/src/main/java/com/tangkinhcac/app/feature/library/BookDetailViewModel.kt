package com.tangkinhcac.app.feature.library

import androidx.lifecycle.ViewModel
import com.tangkinhcac.app.data.model.BookAccess
import com.tangkinhcac.app.data.repository.PaymentRepository
import com.tangkinhcac.app.data.repository.PaymentResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BookDetailState(
    val book: BookAccess? = null,
    val isLoading: Boolean = false,
    val error: PaymentResult.Failure? = null,
    val openAction: String? = null,
)

class BookDetailViewModel(
    private val repository: PaymentRepository,
    private val slug: String,
) : ViewModel() {
    private val _state = MutableStateFlow(BookDetailState())
    val state = _state.asStateFlow()
    private var cleared = false

    fun refresh(action: String? = null) {
        if (_state.value.isLoading) return
        _state.value = _state.value.copy(isLoading = true, error = null, openAction = null)
        repository.book(slug) { result ->
            if (cleared) return@book
            _state.value =
                when (result) {
                    is PaymentResult.Success ->
                        BookDetailState(
                            book = result.value,
                            openAction = action?.takeIf { result.value.canAccess },
                        )
                    is PaymentResult.Failure -> BookDetailState(error = result)
                }
        }
    }

    fun consumeAction() {
        _state.value = _state.value.copy(openAction = null)
    }

    override fun onCleared() {
        cleared = true
    }
}
