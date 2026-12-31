package com.tangkinhcac.app.feature.payment

import com.google.gson.JsonParser
import com.tangkinhcac.app.data.remote.payment.order
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentInvoiceHtmlTest {
    private val labels =
        listOf(
            "brand",
            "title",
            "method",
            "reference",
            "created",
            "paid_at",
            "item",
            "quantity",
            "unit_price",
            "line_total",
            "discount",
            "total",
            "paid",
            "notice",
            "top_up",
            "refund_pending",
            "refund_completed",
        ).associateWith { it }

    @Test fun `receipt uses server totals escapes text and includes watermark and notice`() {
        val paid = JsonParser.parseString(PaymentFixtures.paidOrderJson()).asJsonObject.order()
        val book = checkNotNull(paid.product.book).copy(title = "<script>Book & title</script>")
        val html = PaymentInvoiceHtml.render(paid.copy(product = paid.product.copy(book = book)), labels)
        assertTrue(html.contains("&lt;script&gt;Book &amp; title&lt;/script&gt;"))
        assertFalse(html.contains("<script>"))
        assertTrue(html.contains(vnd(paid.amountVnd)))
        assertTrue(html.contains(vnd(paid.discountVnd)))
        assertTrue(html.contains(paid.reference))
        assertTrue(html.contains("class=\"watermark\""))
        assertTrue(html.contains("<svg"))
        assertTrue(html.contains("class=\"notice\">notice"))
        assertTrue(html.contains("default-src 'none'"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `unpaid orders cannot produce a paid receipt`() {
        PaymentInvoiceHtml.render(PaymentFixtures.order(), labels)
    }

    @Test fun `receipt discloses refunded payments without changing the original charge`() {
        val paid = JsonParser.parseString(PaymentFixtures.paidOrderJson()).asJsonObject.order()
        val html = PaymentInvoiceHtml.render(paid.copy(refundStatus = "completed"), labels)
        assertTrue(html.contains("refund_completed"))
        assertTrue(html.contains(vnd(paid.amountVnd)))
    }
}
