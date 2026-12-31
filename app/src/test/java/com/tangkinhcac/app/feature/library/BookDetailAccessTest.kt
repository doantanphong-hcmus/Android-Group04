package com.tangkinhcac.app.feature.library

import com.tangkinhcac.app.data.model.BookAccess
import com.tangkinhcac.app.data.model.PaymentBook
import com.tangkinhcac.app.data.repository.PaymentResult
import com.tangkinhcac.app.feature.payment.FakePaymentRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookDetailAccessTest {
    @Test fun `every book respects server access for vip free owned and locked accounts`() {
        for (slug in listOf("tay-du-ky", "tam-quoc-dien-nghia", "truyen-kieu", "thuy-hu")) {
            for (reason in listOf("vip", "free", "owned", null)) {
                val allowed = reason != null
                val access =
                    book(reason == "owned", allowed).let {
                        it.copy(book = it.book.copy(slug = slug), accessReason = reason)
                    }
                val repository = FakePaymentRepository().apply { bookResult = PaymentResult.Success(access) }
                val model = BookDetailViewModel(repository, slug)
                model.refresh("read")
                assertEquals(if (allowed) "read" else null, model.state.value.openAction)
                assertEquals(0, repository.creates)
            }
        }
    }

    @Test fun `existing vip or free access does not require a book purchase`() {
        val repository = FakePaymentRepository().apply { bookResult = PaymentResult.Success(book(false, true)) }
        val model = BookDetailViewModel(repository, "tay-du-ky")
        model.refresh("read")
        assertEquals("read", model.state.value.openAction)
        assertEquals(0, repository.creates)
    }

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
