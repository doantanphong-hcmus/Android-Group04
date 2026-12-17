package com.tangkinhcac.app.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tangkinhcac.app.data.model.IsbnLookup
import com.tangkinhcac.app.data.repository.IsbnLookupRepository
import com.tangkinhcac.app.data.repository.IsbnLookupRepository.Outcome
import com.tangkinhcac.app.data.repository.IsbnLookupRepository.Reason
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class IsbnLookupViewModel(
    private val repository: IsbnLookupRepository,
) : ViewModel() {
    data class State(
        val isLoading: Boolean = false,
        val result: IsbnLookup? = null,
        val error: Reason? = null,
        val retryAfterSeconds: Int = 0,
        val requestId: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()
    private var started = false

    fun start(isbn: String) {
        if (started) return
        started = true
        if (isbn.isNotBlank()) lookup(isbn)
    }

    fun lookup(input: String) {
        if (_state.value.isLoading || _state.value.retryAfterSeconds > 0) return
        val isbn = normalizeIsbn(input)
        if (isbn == null) {
            _state.value = State(error = Reason.INVALID_ISBN)
            return
        }
        _state.value = State(isLoading = true)
        viewModelScope.launch {
            when (val outcome = repository.lookup(isbn)) {
                is Outcome.Success -> _state.value = State(result = outcome.result)
                is Outcome.Failure -> {
                    _state.value =
                        State(
                            error = outcome.reason,
                            retryAfterSeconds = outcome.retryAfterSeconds,
                            requestId = outcome.requestId,
                        )
                    while (_state.value.retryAfterSeconds > 0) {
                        delay(1000)
                        _state.value = _state.value.copy(retryAfterSeconds = _state.value.retryAfterSeconds - 1)
                    }
                }
            }
        }
    }

    companion object {
        internal fun normalizeIsbn(input: String): String? {
            val isbn = input.filterNot { it.isWhitespace() || it == '-' }.replace('x', 'X')
            val valid =
                when {
                    isbn.matches(Regex("97[89][0-9]{10}")) ->
                        isbn
                            .mapIndexed { index, digit -> digit.digitToInt() * if (index % 2 == 0) 1 else 3 }
                            .sum() % 10 == 0
                    isbn.matches(Regex("[0-9]{9}[0-9X]")) ->
                        isbn
                            .mapIndexed { index, digit ->
                                val value = if (digit == 'X') 10 else digit.digitToInt()
                                value * (10 - index)
                            }.sum() % 11 == 0
                    else -> false
                }
            return isbn.takeIf { valid }
        }
    }
}
