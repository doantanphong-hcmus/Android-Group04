package com.tangkinhcac.app.library

import android.view.MotionEvent
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import com.tangkinhcac.app.feature.library.ReaderScrollView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderSelectionTest {
    @Test fun horizontalSwipeTurnsPagesUnlessTextIsSelected() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val reader = ReaderScrollView(context, null)
            reader.addView(
                TextView(context).apply {
                    text = "Selectable passage"
                    setTextIsSelectable(true)
                },
            )
            var selection = false
            reader.hasActiveSelection = { selection }
            var direction = 0
            reader.onPageTurn = { direction = it }
            val distance = 120 * context.resources.displayMetrics.density
            val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, distance + 10, 20f, 0)
            val move = MotionEvent.obtain(0, 20, MotionEvent.ACTION_MOVE, 10f, 20f, 0)
            val up = MotionEvent.obtain(0, 40, MotionEvent.ACTION_UP, 10f, 20f, 0)
            try {
                reader.onInterceptTouchEvent(down)
                assertTrue(reader.onInterceptTouchEvent(move))
                reader.onTouchEvent(up)
                assertEquals(1, direction)
                selection = true
                direction = 0
                reader.onInterceptTouchEvent(down)
                assertFalse(reader.onInterceptTouchEvent(move))
                reader.onTouchEvent(up)
                assertEquals(0, direction)
            } finally {
                down.recycle()
                move.recycle()
                up.recycle()
            }
        }
    }
}
