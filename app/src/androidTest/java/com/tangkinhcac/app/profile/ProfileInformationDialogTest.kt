package com.tangkinhcac.app.profile

import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.tangkinhcac.app.MainActivity
import com.tangkinhcac.app.R
import com.tangkinhcac.app.feature.profile.ProfileInformationDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileInformationDialogTest {
    @Test fun informationPagesKeepTheirContentAfterRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val pages =
                listOf(
                    "support" to listOf(R.string.profile_email_address, R.string.profile_zalo_number),
                    "terms" to listOf(R.string.profile_terms_payment_body, R.string.profile_terms_data_body),
                    "guide" to listOf(R.string.profile_guide_read_body, R.string.profile_guide_wallet_body),
                )
            for ((page, expected) in pages) {
                scenario.onActivity { activity ->
                    ProfileInformationDialog.newInstance(page).showNow(activity.supportFragmentManager, "information")
                }
                scenario.recreate()
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    val dialog =
                        activity.supportFragmentManager.findFragmentByTag("information")
                            as ProfileInformationDialog
                    assertEquals(page, dialog.requireArguments().getString("page"))
                    val views = descendants(dialog.requireView()).toList()
                    val texts = views.filterIsInstance<TextView>().map { it.text.toString() }
                    expected.forEach { assertTrue(texts.contains(activity.getString(it))) }
                    val scroll = views.filterIsInstance<ScrollView>().single()
                    assertTrue(scroll.height > 0)
                    assertTrue(texts.contains(activity.getString(R.string.app_name)))
                    dialog.dismissNow()
                }
            }
        }
    }

    private fun descendants(view: View): Sequence<View> =
        sequence {
            yield(view)
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) yieldAll(descendants(view.getChildAt(index)))
            }
        }
}
