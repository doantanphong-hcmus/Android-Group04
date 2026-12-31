package com.tangkinhcac.app.feature.payment

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TopUpReceiptViewTest {
    @Test fun `BIDV artwork requires a matching bank name from the server`() {
        assertTrue(isBidvBank("BIDV"))
        assertTrue(isBidvBank("Bank BIDV - branch"))
        assertTrue(isBidvBank("bidv"))
        assertFalse(isBidvBank("Vietcombank"))
        assertFalse(isBidvBank("NotBIDV"))
        assertFalse(isBidvBank(""))
    }
}
