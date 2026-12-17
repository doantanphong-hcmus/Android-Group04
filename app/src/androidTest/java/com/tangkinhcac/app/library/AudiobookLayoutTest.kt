package com.tangkinhcac.app.library

import android.content.res.Configuration
import android.graphics.Rect
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import com.tangkinhcac.app.R
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AudiobookLayoutTest {
    @Test
    fun landscapeDrivingKeepsCoverBackAndControlsInsideShortViewport() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val base = instrumentation.targetContext
            val configuration =
                Configuration(base.resources.configuration).apply {
                    orientation = Configuration.ORIENTATION_LANDSCAPE
                    screenWidthDp = 640
                    screenHeightDp = 360
                    fontScale = 1f
                    setLocale(Locale.forLanguageTag("vi"))
                }
            val context = ContextThemeWrapper(base.createConfigurationContext(configuration), R.style.Theme_TangKinhCac)
            val root = LayoutInflater.from(context).inflate(R.layout.view_audiobook_driving, null) as ViewGroup
            root.visibility = View.VISIBLE
            root.findViewById<TextView>(R.id.audiobook_drive_book_title).text = "Truyện Kiều"
            root.findViewById<TextView>(R.id.audiobook_drive_chapter).text = "Phần 1"
            root.findViewById<TextView>(R.id.audiobook_drive_elapsed).text = "02:18"
            root.findViewById<TextView>(R.id.audiobook_drive_duration).text = "12:16"
            val density = context.resources.displayMetrics.density
            val width = (640 * density).toInt()
            // Reserve 48 dp for system bars in a 360 dp landscape window.
            val height = (312 * density).toInt()
            root.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
            )
            root.layout(0, 0, width, height)
            val controls =
                listOf(
                    R.id.audiobook_drive_back,
                    R.id.audiobook_drive_play,
                    R.id.audiobook_drive_previous,
                    R.id.audiobook_drive_next,
                    R.id.audiobook_drive_rewind,
                    R.id.audiobook_drive_forward,
                )
            controls.forEach { id ->
                val control = root.findViewById<View>(id)
                val bounds = Rect(0, 0, control.width, control.height)
                root.offsetDescendantRectToMyCoords(control, bounds)
                assertTrue(
                    "Control $id must stay inside the viewport: $bounds",
                    Rect(0, 0, width, height).contains(bounds),
                )
                assertTrue("Control $id must keep a large touch target", control.height >= (48 * density).toInt())
                assertTrue(control.isClickable)
            }
            val cover = root.findViewById<View>(R.id.audiobook_drive_cover)
            assertTrue(cover.width > 0 && cover.height > 0)
        }
    }
}
