package com.tangkinhcac.app.payment

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.button.MaterialButton
import com.tangkinhcac.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentActionLayoutTest {
    @Test fun quoteButtonsKeepTheSameBoundsShapeAndInsets() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            for (fontScale in listOf(1f, 1.5f, 2f)) {
                val base = instrumentation.targetContext
                val configuration = Configuration(base.resources.configuration).apply { this.fontScale = fontScale }
                val context =
                    ContextThemeWrapper(base.createConfigurationContext(configuration), R.style.Theme_TangKinhCac)
                for (width in listOf(320, 480)) {
                    val root = LayoutInflater.from(context).inflate(R.layout.view_payment_quote_actions, null)
                    val cancel = root.findViewById<MaterialButton>(R.id.payment_quote_cancel)
                    val confirm = root.findViewById<MaterialButton>(R.id.payment_quote_confirm)
                    for (label in listOf(R.string.social_confirm, R.string.wallet_top_up)) {
                        confirm.setText(label)
                        root.measure(
                            View.MeasureSpec.makeMeasureSpec(
                                (width * context.resources.displayMetrics.density).toInt(),
                                View.MeasureSpec.EXACTLY,
                            ),
                            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                        )
                        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
                        assertTrue(cancel.height > 0)
                        assertEquals(cancel.top, confirm.top)
                        assertEquals(cancel.bottom, confirm.bottom)
                        assertTrue(kotlin.math.abs(cancel.width - confirm.width) <= 1)
                        assertEquals(cancel.cornerRadius, confirm.cornerRadius)
                        assertEquals(0, cancel.insetTop)
                        assertEquals(0, confirm.insetTop)
                        assertEquals(0, cancel.insetBottom)
                        assertEquals(0, confirm.insetBottom)
                    }
                }
            }
        }
    }
}
