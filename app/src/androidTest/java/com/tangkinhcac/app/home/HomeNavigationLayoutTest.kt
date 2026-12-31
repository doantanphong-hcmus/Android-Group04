package com.tangkinhcac.app.home

import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.tangkinhcac.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeNavigationLayoutTest {
    @Test fun fourVisibleDestinationsShareTheBottomBarEvenly() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_TangKinhCac)
            val root = LayoutInflater.from(context).inflate(R.layout.fragment_home, null)
            val navigation = root.findViewById<BottomNavigationView>(R.id.bottom_navigation)
            val menu = navigation.menu
            assertFalse(menu.findItem(R.id.navigation_article).isVisible)
            val destinations =
                listOf(
                    R.id.navigation_home,
                    R.id.navigation_community,
                    R.id.navigation_library,
                    R.id.navigation_profile,
                )
            assertEquals(4, (0 until menu.size()).count { menu.getItem(it).isVisible })
            for (width in listOf(320, 480)) {
                root.measure(
                    View.MeasureSpec.makeMeasureSpec(
                        (width * context.resources.displayMetrics.density).toInt(),
                        View.MeasureSpec.EXACTLY,
                    ),
                    View.MeasureSpec.makeMeasureSpec(
                        (640 * context.resources.displayMetrics.density).toInt(),
                        View.MeasureSpec.EXACTLY,
                    ),
                )
                root.layout(0, 0, root.measuredWidth, root.measuredHeight)
                val widths = destinations.map { navigation.findViewById<View>(it).width }
                assertTrue(widths.all { it > 0 })
                assertTrue(widths.max() - widths.min() <= 1)
            }
        }
    }
}
