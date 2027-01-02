package com.tangkinhcac.app.feature.payment

import androidx.lifecycle.SavedStateHandle
import com.tangkinhcac.app.data.model.PaymentSelection
import com.tangkinhcac.app.data.remote.payment.order
import com.tangkinhcac.app.data.repository.PaymentResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class PaymentViewModelTest {
    @Test fun `book checkout can return from top up with a fresh quote and server balance`() {
        val repository = FakePaymentRepository()
        val model = PaymentViewModel(repository, SavedStateHandle())
        model.start("quote", PaymentSelection(bookId = 12), null)
        model.navigate("wallet")
        repository.walletResult =
            PaymentResult.Success(
                com.tangkinhcac.app.data.model
                    .Wallet(150000, listOf(50000, 100000), true),
            )
        model.navigate("quote")
        assertEquals("quote", model.currentMode)
        assertEquals(2, repository.quotes)
        assertEquals(
            150000L,
            model.state.value.wallet
                ?.balanceVnd,
        )
        assertEquals(0, repository.creates)
    }

    @Test fun `modal navigation restores the selected order and can return to the wallet`() {
        val repository = FakePaymentRepository()
        val saved = SavedStateHandle()
        val model = PaymentViewModel(repository, saved)
        model.start("wallet", null, null)
        model.navigate("orders")
        assertEquals("orders", model.currentMode)
        model.navigate("order", "TKC7H2K9QXM")
        repository.orderDone?.invoke(PaymentResult.Success(PaymentFixtures.order()))
        val restored = PaymentViewModel(repository, saved)
        restored.start("wallet", null, null)
        assertEquals("order", restored.currentMode)
        assertEquals(2, repository.reads)
        repository.orderDone?.invoke(PaymentResult.Success(PaymentFixtures.order()))
        restored.navigate("wallet")
        assertEquals("wallet", restored.currentMode)
        assertEquals(null, restored.state.value.order)
        assertEquals(null, saved.get<String>("payment_reference"))
        assertEquals(0, repository.topUps)
    }

    @Test fun `modal navigation cannot discard a top up request while it is being created`() {
        val repository = FakePaymentRepository()
        val model = PaymentViewModel(repository, SavedStateHandle())
        model.start("wallet", null, null)
        model.createTopUp(100000)
        model.navigate("orders")
        assertEquals("wallet", model.currentMode)
        assertTrue(model.state.value.isLoading)
        assertEquals(1, repository.topUps)
    }

    @Test fun `restored uncertain purchase can retry even if the product is now owned`() {
        val repository = FakePaymentRepository()
        val saved = SavedStateHandle()
        val model = PaymentViewModel(repository, saved)
        model.start("quote", PaymentSelection(bookId = 12), null)
        model.purchase()
        repository.createDone?.invoke(PaymentResult.Failure("NETWORK"))
        val requestId = repository.requestIds.single()
        repository.quoteResult = PaymentResult.Failure("BOOK_ALREADY_OWNED")
        val restored = PaymentViewModel(repository, saved)
        restored.start("quote", PaymentSelection(bookId = 12), null)
        restored.purchase()
        assertEquals(listOf(requestId, requestId), repository.requestIds)
    }

    @Test fun `wallet load failure does not invent a zero balance`() {
        val repository = FakePaymentRepository().apply { walletResult = PaymentResult.Failure("NETWORK") }
        val model = PaymentViewModel(repository, SavedStateHandle())
        model.start("wallet", null, null)
        assertEquals(null, model.state.value.wallet)
        assertEquals(
            "NETWORK",
            model.state.value.error
                ?.code,
        )
        assertFalse(model.state.value.isLoading)
    }

    @Test fun `wallet top ups only accept enabled denominations and block duplicate taps`() {
        val repository = FakePaymentRepository()
        val model = PaymentViewModel(repository, SavedStateHandle())
        model.start("wallet", null, null)
        assertEquals(
            100000L,
            model.state.value.wallet
                ?.balanceVnd,
        )
        model.createTopUp(75000)
        assertEquals(0, repository.topUps)
        model.createTopUp(100000)
        model.createTopUp(100000)
        assertEquals(1, repository.topUps)
        assertEquals(100000L, repository.topUpAmount)
        repository.topUpDone?.invoke(PaymentResult.Failure("NETWORK"))
        model.createTopUp(100000)
        assertEquals(1, repository.topUps)
        assertTrue(model.state.value.creationUncertain)
    }

    @Test fun `disabled top ups do not block wallet purchases`() {
        val repository =
            FakePaymentRepository().apply {
                walletResult =
                    PaymentResult.Success(
                        com.tangkinhcac.app.data.model
                            .Wallet(100000, listOf(50000), false),
                    )
            }
        val wallet = PaymentViewModel(repository, SavedStateHandle())
        wallet.start("wallet", null, null)
        wallet.createTopUp(50000)
        assertEquals(0, repository.topUps)
        val purchase = PaymentViewModel(repository, SavedStateHandle())
        purchase.start("quote", PaymentSelection(bookId = 12), null)
        purchase.purchase()
        assertEquals(1, repository.creates)
    }

    @Test fun `insufficient balance never changes the wallet locally and a new attempt gets a new id`() {
        val repository = FakePaymentRepository()
        val model = PaymentViewModel(repository, SavedStateHandle())
        model.start("quote", PaymentSelection(bookId = 12), null)
        model.purchase()
        repository.createDone?.invoke(PaymentResult.Failure("INSUFFICIENT_BALANCE"))
        assertEquals(
            100000L,
            model.state.value.wallet
                ?.balanceVnd,
        )
        assertFalse(model.state.value.creationUncertain)
        model.purchase()
        assertEquals(2, repository.requestIds.distinct().size)
    }

    @Test fun `confirmed payment reloads the server balance rather than adding money locally`() {
        val repository = FakePaymentRepository()
        val model = PaymentViewModel(repository, SavedStateHandle())
        model.start("order", null, "TKC7H2K9QXM")
        val paid =
            com.google.gson.JsonParser
                .parseString(PaymentFixtures.paidOrderJson())
                .asJsonObject
        repository.orderDone?.invoke(PaymentResult.Success(paid.order()))
        assertEquals(1, repository.walletReads)
        assertEquals(
            100000L,
            model.state.value.wallet
                ?.balanceVnd,
        )
    }

    @Test fun `lost purchase response retries the same request id after recreation`() {
        val repository = FakePaymentRepository()
        val saved = SavedStateHandle()
        val model = PaymentViewModel(repository, saved)
        model.start("quote", PaymentSelection(bookId = 12), null)
        model.purchase()
        repository.createDone?.invoke(PaymentResult.Failure("NETWORK"))
        assertTrue(model.state.value.creationUncertain)
        model.purchase()
        assertEquals(2, repository.creates)
        repository.createDone?.invoke(PaymentResult.Failure("NETWORK"))
        val restored = PaymentViewModel(repository, saved)
        restored.start("quote", PaymentSelection(bookId = 12), null)
        restored.purchase()
        assertEquals(3, repository.creates)
        assertEquals(1, repository.requestIds.distinct().size)
    }

    @Test fun `confirming checks a typed code first and buys only at the price shown with it`() {
        val repository = FakePaymentRepository()
        val model = PaymentViewModel(repository, SavedStateHandle())
        model.start("quote", PaymentSelection(bookId = 12), null)
        model.discountCode = " DOCGIAMOI "
        model.purchase()
        assertEquals(0, repository.creates)
        assertEquals(listOf(null, "DOCGIAMOI"), repository.quoteCodes)
        model.purchase()
        assertEquals(listOf<String?>("DOCGIAMOI"), repository.purchaseCodes)
    }

    @Test fun `a code rejected while buying prices the book again and never buys without asking`() {
        val repository = FakePaymentRepository()
        val model = PaymentViewModel(repository, SavedStateHandle())
        model.start("quote", PaymentSelection(bookId = 12), null)
        model.discountCode = "DOCGIAMOI"
        model.applyDiscountCode()
        model.purchase()
        repository.promoError = PaymentResult.Failure("PROMO_CODE_EXPIRED")
        repository.createDone?.invoke(PaymentResult.Failure("PROMO_CODE_EXPIRED"))
        assertEquals(null, model.appliedCode)
        assertEquals(listOf(null, "DOCGIAMOI", null), repository.quoteCodes)
        assertEquals(
            "PROMO_CODE_EXPIRED",
            model.state.value.promoError
                ?.code,
        )
        assertFalse(model.state.value.isLoading)
        model.purchase()
        assertEquals(1, repository.creates)
        model.discountCode = ""
        model.purchase()
        assertEquals(listOf("DOCGIAMOI", null), repository.purchaseCodes)
        assertEquals(2, repository.requestIds.distinct().size)
    }

    @Test fun `an uncertain purchase is retried with its code even after the code expires`() {
        val repository = FakePaymentRepository()
        val saved = SavedStateHandle()
        val model = PaymentViewModel(repository, saved)
        model.start("quote", PaymentSelection(bookId = 12), null)
        model.discountCode = "DOCGIAMOI"
        model.applyDiscountCode()
        model.purchase()
        repository.createDone?.invoke(PaymentResult.Failure("NETWORK"))
        repository.promoError = PaymentResult.Failure("PROMO_CODE_EXPIRED")
        val restored = PaymentViewModel(repository, saved)
        restored.start("quote", PaymentSelection(bookId = 12), null)
        restored.purchase()
        assertEquals(listOf<String?>("DOCGIAMOI", "DOCGIAMOI"), repository.purchaseCodes)
        assertEquals(1, repository.requestIds.distinct().size)
    }

    @Test fun `removing a code goes back to the price without it`() {
        val repository = FakePaymentRepository()
        val model = PaymentViewModel(repository, SavedStateHandle())
        model.start("quote", PaymentSelection(bookId = 12), null)
        model.discountCode = "DOCGIAMOI"
        model.applyDiscountCode()
        model.removeDiscountCode()
        assertEquals("", model.discountCode)
        model.purchase()
        assertEquals(listOf<String?>(null), repository.purchaseCodes)
    }

    @Test fun `duplicate purchase taps create one order and persist its reference`() {
        val repository = FakePaymentRepository()
        val saved = SavedStateHandle()
        val model = PaymentViewModel(repository, saved)
        model.start("quote", PaymentSelection(bookId = 12), null)
        model.purchase()
        model.purchase()
        assertEquals(1, repository.creates)
        repository.createDone?.invoke(PaymentResult.Success(PaymentFixtures.order()))
        assertEquals("TKC7H2K9QXM", saved.get<String>("payment_reference"))
        model.purchase()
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
