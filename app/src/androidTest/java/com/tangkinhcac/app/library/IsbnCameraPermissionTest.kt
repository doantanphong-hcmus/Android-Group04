package com.tangkinhcac.app.library

import android.Manifest
import android.content.pm.PackageManager
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.tangkinhcac.app.MainActivity
import com.tangkinhcac.app.R
import com.tangkinhcac.app.feature.library.IsbnScannerDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class IsbnCameraPermissionTest {
    @Test fun cameraStartsOnlyAfterPermissionAndCanResumeAfterRecreation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        // Revoke CAMERA with adb before this test; changing it from instrumentation kills the test process.
        assumeTrue(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED,
        )
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { IsbnScannerDialog().showNow(it.supportFragmentManager, IsbnScannerDialog.TAG) }
            waitUntil {
                val button =
                    instrumentation.uiAutomation.rootInActiveWindow
                        ?.findAccessibilityNodeInfosByViewId(
                            "com.android.permissioncontroller:id/permission_deny_button",
                        )?.firstOrNull()
                assertTrue(checkNotNull(button).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            }
            waitUntil {
                scenario.onActivity { activity ->
                    val sheet =
                        activity.supportFragmentManager.findFragmentByTag(
                            IsbnScannerDialog.TAG,
                        ) as IsbnScannerDialog
                    val root = sheet.requireView()
                    assertTrue(root.findViewById<View>(R.id.isbn_scan_message_panel).isShown)
                    assertFalse(
                        root.findViewById<PreviewView>(R.id.isbn_scan_camera).previewStreamState.value ==
                            PreviewView.StreamState.STREAMING,
                    )
                    assertEquals(
                        context.getString(R.string.isbn_scan_allow),
                        root.findViewById<TextView>(R.id.isbn_scan_action).text,
                    )
                    root.findViewById<View>(R.id.isbn_scan_action).performClick()
                }
            }
            waitUntil {
                val button =
                    instrumentation.uiAutomation.rootInActiveWindow
                        ?.findAccessibilityNodeInfosByViewId(
                            "com.android.permissioncontroller:id/permission_allow_foreground_only_button",
                        )?.firstOrNull()
                assertTrue(checkNotNull(button).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            }

            fun assertCamera() {
                waitUntil {
                    scenario.onActivity { activity ->
                        val sheet =
                            activity.supportFragmentManager.findFragmentByTag(
                                IsbnScannerDialog.TAG,
                            ) as IsbnScannerDialog
                        val root = sheet.requireView()
                        assertTrue(
                            root.findViewById<PreviewView>(R.id.isbn_scan_camera).previewStreamState.value ==
                                PreviewView.StreamState.STREAMING,
                        )
                        assertFalse(root.findViewById<View>(R.id.isbn_scan_message_panel).isShown)
                    }
                }
            }
            assertCamera()
            scenario.recreate()
            assertCamera()
            scenario.onActivity { activity ->
                val sheet =
                    activity.supportFragmentManager.findFragmentByTag(
                        IsbnScannerDialog.TAG,
                    ) as IsbnScannerDialog
                sheet.requireView().findViewById<View>(R.id.isbn_scan_close).performClick()
            }
            waitUntil {
                scenario.onActivity {
                    assertTrue(
                        it.supportFragmentManager.findFragmentByTag(IsbnScannerDialog.TAG) == null,
                    )
                }
            }
        }
    }

    private fun waitUntil(assertion: () -> Unit) {
        val deadline = System.currentTimeMillis() + 15_000
        var failure: Throwable? = null
        while (System.currentTimeMillis() < deadline) {
            try {
                assertion()
                return
            } catch (error: AssertionError) {
                failure = error
            } catch (error: IllegalStateException) {
                failure = error
            } catch (error: IllegalArgumentException) {
                failure = error
            }
            Thread.sleep(100)
        }
        throw AssertionError("Camera state did not settle", failure)
    }
}
