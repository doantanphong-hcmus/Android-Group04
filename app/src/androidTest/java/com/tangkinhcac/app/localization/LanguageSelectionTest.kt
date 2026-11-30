package com.tangkinhcac.app.localization

import android.Manifest
import android.content.res.Configuration
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.navigation.findNavController
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import com.tangkinhcac.app.MainActivity
import com.tangkinhcac.app.R
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class LanguageSelectionTest {
    @Test
    fun confirmAndCancelLanguageChangesUpdateTheWholeActivity() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        if (Build.VERSION.SDK_INT >= 37) {
            instrumentation.uiAutomation.grantRuntimePermission(
                instrumentation.targetContext.packageName,
                Manifest.permission.ACCESS_LOCAL_NETWORK,
            )
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val original = AppCompatDelegate.getApplicationLocales()

            fun text(id: Int): String {
                var value = ""
                scenario.onActivity { value = it.getString(id) }
                return value
            }
            try {
                instrumentation.runOnMainSync {
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("vi"))
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity {
                    val navigation = it.findNavController(R.id.main_nav_host)
                    if (navigation.currentDestination?.id != R.id.homeFragment) navigation.navigate(R.id.homeFragment)
                }
                onView(withId(R.id.navigation_profile)).perform(click())
                val options =
                    listOf(
                        "zh" to R.string.language_chinese,
                        "ko" to R.string.language_korean,
                        "ja" to R.string.language_japanese,
                        "vi" to R.string.language_vietnamese,
                    )
                options.forEach { (code, name) ->
                    onView(withContentDescription(text(R.string.profile_cai_dat))).perform(click())
                    onView(withText(text(R.string.profile_ngon_ngu))).perform(click())
                    val apply = text(R.string.profile_ap_dung)
                    // Applying the current choice stays on the language screen without a dialog.
                    onView(withText(apply)).perform(click())
                    onView(withText(text(R.string.profile_ngon_ngu))).check(matches(isDisplayed()))
                    val previous = AppCompatDelegate.getApplicationLocales().toLanguageTags()
                    val context = instrumentation.targetContext
                    val target =
                        context.createConfigurationContext(
                            Configuration(
                                context.resources.configuration,
                            ).apply { setLocale(Locale.forLanguageTag(code)) },
                        )
                    onView(withText(text(name))).perform(click())
                    onView(withText(apply)).perform(click())
                    onView(
                        withText(target.getString(R.string.language_change_confirmation)),
                    ).check(matches(isDisplayed()))
                    onView(withText(target.getString(R.string.language_change_back))).perform(click())
                    assertEquals(previous, AppCompatDelegate.getApplicationLocales().toLanguageTags())
                    onView(withText(apply)).perform(click())
                    onView(withText(target.getString(R.string.language_change_confirm))).perform(click())
                    instrumentation.waitForIdleSync()
                    scenario.onActivity {
                        assertEquals(
                            code,
                            it.resources.configuration.locales[0]
                                .language,
                        )
                    }
                    onView(withText(target.getString(R.string.profile_ngon_ngu))).check(matches(isDisplayed()))
                    pressBack()
                    onView(withText(target.getString(R.string.navigation_library))).check(matches(isDisplayed()))
                }
            } finally {
                instrumentation.runOnMainSync { AppCompatDelegate.setApplicationLocales(original) }
                instrumentation.waitForIdleSync()
            }
        }
    }
}
