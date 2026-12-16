package com.tangkinhcac.app.feature.payment

import androidx.lifecycle.SavedStateHandle
import com.tangkinhcac.app.data.model.PaymentSelection
import com.tangkinhcac.app.data.repository.PaymentResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class PaymentViewModelTest {
    @Test fun `lost create response cannot request another order even after recreation`() {
        val repository = FakePaymentRepository()
        val saved = SavedStateHandle()
        val model = PaymentViewModel(repository, saved)
        model.start("quote", PaymentSelection(bookId = 12), null)
        model.createOrder()
        repository.createDone?.invoke(PaymentResult.Failure("NETWORK"))
        assertTrue(model.state.value.creationUncertain)
        model.createOrder()
        assertEquals(1, repository.creates)
        val restored = PaymentViewModel(repository, saved)
        restored.start("quote", PaymentSelection(bookId = 12), null)
        restored.createOrder()
        assertEquals(1, repository.creates)
    }

    @Test fun `duplicate purchase taps create one order and persist its reference`() {
        val repository = FakePaymentRepository()
        val saved = SavedStateHandle()
        val model = PaymentViewModel(repository, saved)
        model.start("quote", PaymentSelection(bookId = 12), null)
        model.createOrder()
        model.createOrder()
        assertEquals(1, repository.creates)
        repository.createDone?.invoke(PaymentResult.Success(PaymentFixtures.order()))
        assertEquals("TKC7H2K9QXM", saved.get<String>("payment_reference"))
        model.createOrder()
        assertEquals(1, repository.creates)
    }

    @Test fun `restored checkout reads existing order without creating or quoting again`() {
        val repository = FakePaymentRepository()
        val model = PaymentViewModel(repository, SavedStateHandle(mapOf("payment_reference" to "TKC7H2K9QXM")))
        model.start("quote", PaymentSelection(bookId = 12), null)
        assertEquals(1, repository.reads)
        assertEquals(0, repository.creates)
        assertEquals(0, repository.quotes)
    }

    @Test fun `transfer claim reads server state and expired polling has a finite grace period`() {
        val repository = FakePaymentRepository()
        val model = PaymentViewModel(repository, SavedStateHandle())
        model.start("order", null, "TKC7H2K9QXM")
        val expired = PaymentFixtures.order().copy(status = "expired", instructions = null)
        repository.orderDone?.invoke(PaymentResult.Success(expired))
        model.poll(1000)
        assertEquals(1, repository.reads)
        model.verifyTransferred(1000)
        assertEquals(2, repository.reads)
        repository.orderDone?.invoke(PaymentResult.Success(expired))
        model.poll(2000)
        assertEquals(3, repository.reads)
        repository.orderDone?.invoke(PaymentResult.Success(expired))
        model.poll(302000)
        assertEquals(3, repository.reads)
        assertEquals(
            "expired",
            model.state.value.order
                ?.status,
        )
        assertFalse(model.state.value.verifyingLatePayment)
    }

    @Test fun `review paid and cancelled orders never auto poll`() {
        listOf("paid", "under_review", "cancelled").forEach {
            assertFalse(PaymentViewModel.shouldPoll(it, 1000, 999999))
        }
        assertTrue(PaymentViewModel.shouldPoll("pending", 1000, 0))
    }

    @Test fun `instructions hide at deadline without inventing a paid status`() {
        val order = PaymentFixtures.order()
        val deadline = Instant.parse(order.instructions?.expiresAt).toEpochMilli()
        assertTrue(PaymentViewModel.canShowInstructions(order, deadline - 1))
        assertFalse(PaymentViewModel.canShowInstructions(order, deadline))
        assertFalse(PaymentViewModel.canShowInstructions(order.copy(status = "under_review"), deadline - 1))
    }

    @Test fun `failed polling retains order and never requests another purchase`() {
        val repository = FakePaymentRepository()
        val model = PaymentViewModel(repository, SavedStateHandle())
        model.start("order", null, "TKC7H2K9QXM")
        repository.orderDone?.invoke(PaymentResult.Success(PaymentFixtures.order()))
        model.refresh()
        repository.orderDone?.invoke(PaymentResult.Failure("NETWORK"))
        assertEquals(
            "pending",
            model.state.value.order
                ?.status,
        )
        assertEquals(
            "NETWORK",
            model.state.value.error
                ?.code,
        )
        assertEquals(0, repository.creates)
    }

    @Test fun `order pagination merges overlapping pages`() {
        val model = PaymentViewModel(FakePaymentRepository(), SavedStateHandle())
        model.start("orders", null, null)
        model.refresh(more = true)
        assertEquals(1, model.state.value.orders.size)
        assertEquals(2, model.state.value.page)
        assertFalse(model.state.value.hasMore)
    }
}
