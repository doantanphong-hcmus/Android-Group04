package com.tangkinhcac.app.feature.library

import com.tangkinhcac.app.data.model.BookAccess
import com.tangkinhcac.app.data.model.PaymentBook
import com.tangkinhcac.app.data.repository.PaymentResult
import com.tangkinhcac.app.feature.payment.FakePaymentRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookDetailAccessTest {
    private fun book(
        owned: Boolean,
        access: Boolean,
    ) = BookAccess(
        PaymentBook(12, "tay-du-ky", "T?y Du K?", "premium"),
        "Author",
        "Synopsis",
        49000,
        44100,
        !owned,
        owned,
        access,
        if (owned) "owned" else null,
        true,
        true,
    )

    @Test fun ownedBooksOpenWithoutVip() {
        val repository = FakePaymentRepository().apply { bookResult = PaymentResult.Success(book(true, true)) }
        val model = BookDetailViewModel(repository, "tay-du-ky")
        model.refresh("read")
        assertEquals("read", model.state.value.openAction)
        model.consumeAction()
        assertNull(model.state.value.openAction)
    }

    @Test fun lockedOrFailedChecksNeverOpenContent() {
        val repository = FakePaymentRepository().apply { bookResult = PaymentResult.Success(book(false, false)) }
        val model = BookDetailViewModel(repository, "tay-du-ky")
        model.refresh("listen")
        assertNull(model.state.value.openAction)
        repository.bookResult = PaymentResult.Failure("NETWORK")
        model.refresh("read")
        assertNull(model.state.value.book)
        assertNull(model.state.value.openAction)
    }
}
