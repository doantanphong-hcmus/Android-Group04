package com.tangkinhcac.app.library

import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import com.tangkinhcac.app.feature.library.scrollToCharacterOffset
import com.tangkinhcac.app.feature.library.visibleCharacterOffset
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderTextPositionTest {
    @Test
    fun characterAnchorSurvivesFontAndViewportChanges() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val scroll = ScrollView(context)
            val content =
                LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(20, 58, 20, 70)
                }
            val heading =
                TextView(context).apply {
                    text = "Chapter one"
                    textSize = 30f
                }
            val text =
                TextView(context).apply {
                    this.text =
                        "A long paragraph that can wrap across different lines. ".repeat(500)
                    ; textSize = 20f
                }
            content.addView(heading)
            content.addView(text)
            scroll.addView(content)

            fun layout(
                width: Int,
                height: Int,
            ) {
                scroll.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
                )
                scroll.layout(0, 0, width, height)
            }
            layout(600, 900)
            text.scrollToCharacterOffset(scroll, 4000)
            val anchor = text.visibleCharacterOffset(scroll)
            assertTrue(anchor > 3500)
            text.textSize = 28f
            text.setLineSpacing(22f, 1f)
            layout(900, 600)
            text.scrollToCharacterOffset(scroll, anchor)
            val restored = text.visibleCharacterOffset(scroll)
            val line = text.layout.getLineForOffset(anchor)
            assertTrue(restored <= anchor && restored >= text.layout.getLineStart(line))
        }
    }
}
