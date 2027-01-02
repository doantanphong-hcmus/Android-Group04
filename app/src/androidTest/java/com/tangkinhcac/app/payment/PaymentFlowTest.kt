package com.tangkinhcac.app.payment

import android.Manifest
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.camera.view.PreviewView
import androidx.navigation.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.swipeLeft
import androidx.test.espresso.action.ViewActions.swipeRight
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.tangkinhcac.app.BuildConfig
import com.tangkinhcac.app.MainActivity
import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.local.auth.KeystoreAuthTokenStore
import com.tangkinhcac.app.feature.home.HomeFragment
import com.tangkinhcac.app.feature.library.BookDetailFragment
import com.tangkinhcac.app.feature.library.IsbnFrameAnalyzer
import com.tangkinhcac.app.feature.library.IsbnReviewDialog
import com.tangkinhcac.app.feature.library.IsbnScannerDialog
import com.tangkinhcac.app.feature.library.LibraryFragment
import com.tangkinhcac.app.feature.payment.PaymentFragment
import com.tangkinhcac.app.feature.payment.PaymentInvoiceDialog
import com.tangkinhcac.app.feature.payment.paymentQr
import com.tangkinhcac.app.feature.payment.vnd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.SocketException
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Uses only an emulator-local fixture, never a real bank or payment service. */
class PaymentFlowTest {
    @Test fun homeShowsDiscoveryAndLibraryShowsServerOwnedBooks() {
        assumeTrue(BuildConfig.API_BASE_URL == "http://localhost:18080/api/v1/")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= 37) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.ACCESS_LOCAL_NETWORK,
            )
        }
        val tokens = KeystoreAuthTokenStore(context)
        assertTrue(tokens.save("fixture-token"))
        try {
            PaymentFixture().use { fixture ->
                fixture.paid.set(true)
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    waitUntil {
                        scenario.onActivity { assertTrue(it.findViewById<View>(R.id.library_search_input).isShown) }
                    }
                    screenshot(scenario, "home-discovery.png")
                    onView(withId(R.id.library_featured_slider)).perform(swipeLeft())
                    waitUntil { scenario.onActivity { featuredPosition(it) } }
                    Thread.sleep(2500)
                    onView(withId(R.id.library_featured_slider)).perform(swipeRight())
                    var selectedBook = RecyclerView.NO_POSITION
                    waitUntil { scenario.onActivity { selectedBook = featuredPosition(it) } }
                    Thread.sleep(2500)
                    scenario.onActivity { assertEquals(selectedBook, featuredPosition(it)) }
                    waitUntil {
                        scenario.onActivity { assertTrue(selectedBook != featuredPosition(it)) }
                    }
                    scenario.onActivity { it.findViewById<View>(R.id.navigation_library).performClick() }
                    waitUntil {
                        scenario.onActivity { activity ->
                            assertNotNull(
                                find(activity.window.decorView) {
                                    it is TextView && it.text.toString() == "Payment fixture book"
                                },
                            )
                        }
                    }
                    scenario.onActivity {
                        val scanner = it.findViewById<View>(R.id.library_scan_button)
                        assertTrue(scanner.isEnabled && scanner.hasOnClickListeners())
                        assertTrue(!it.findViewById<View>(R.id.home_header_actions).isShown)
                        scanner.performClick()
                    }
                    waitUntil {
                        scenario.onActivity { activity ->
                            val home =
                                activity.supportFragmentManager
                                    .findFragmentById(R.id.main_nav_host)
                                    ?.childFragmentManager
                                    ?.fragments
                                    ?.filterIsInstance<HomeFragment>()
                                    ?.first()
                            val library =
                                checkNotNull(
                                    home,
                                ).childFragmentManager.fragments.filterIsInstance<LibraryFragment>().first()
                            val scanner =
                                library.childFragmentManager.findFragmentByTag(
                                    IsbnScannerDialog.TAG,
                                ) as IsbnScannerDialog?
                            val camera =
                                checkNotNull(scanner)
                                    .requireView()
                                    .findViewById<PreviewView>(R.id.isbn_scan_camera)
                            assertEquals(PreviewView.StreamState.STREAMING, camera.previewStreamState.value)
                            listOf(0L, 150L, 300L, 450L, 600L).forEach { timestamp ->
                                scanner.onBarcodeFrame(
                                    IsbnFrameAnalyzer.Frame(listOf("9780306406157"), timestamp, true),
                                )
                            }
                        }
                    }
                    waitUntil {
                        scenario.onActivity { activity ->
                            val home =
                                activity.supportFragmentManager
                                    .findFragmentById(R.id.main_nav_host)
                                    ?.childFragmentManager
                                    ?.fragments
                                    ?.filterIsInstance<HomeFragment>()
                                    ?.first()
                            val library =
                                checkNotNull(
                                    home,
                                ).childFragmentManager.fragments.filterIsInstance<LibraryFragment>().first()
                            val sheet =
                                library.childFragmentManager.findFragmentByTag(
                                    IsbnReviewDialog.TAG,
                                ) as IsbnReviewDialog?
                            val dialog = checkNotNull(sheet).requireDialog()
                            val web = dialog.findViewById<android.webkit.WebView>(R.id.isbn_review_web)
                            assertTrue(web.isShown)
                            assertTrue(!web.settings.javaScriptEnabled)
                            assertTrue(!web.settings.allowFileAccess && !web.settings.allowContentAccess)
                            assertTrue(web.settings.blockNetworkLoads)
                            assertTrue(web.contentHeight > 0)
                            assertEquals(
                                context.getString(R.string.isbn_scan_result, "9780306406157"),
                                dialog.findViewById<TextView>(R.id.isbn_review_scanned_code).text.toString(),
                            )
                            assertEquals(
                                1,
                                library.childFragmentManager.fragments
                                    .filterIsInstance<IsbnReviewDialog>()
                                    .size,
                            )
                            assertTrue(library.isVisible)
                            val root = checkNotNull(dialog.window).decorView
                            val bitmap =
                                android.graphics.Bitmap.createBitmap(
                                    root.width,
                                    root.height,
                                    android.graphics.Bitmap.Config.ARGB_8888,
                                )
                            root.draw(android.graphics.Canvas(bitmap))
                            java.io.File(activity.getExternalFilesDir(null), "isbn-review.png").outputStream().use {
                                assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                            }
                            dialog.findViewById<View>(R.id.isbn_review_close).performClick()
                        }
                    }
                    android.os.ParcelFileDescriptor
                        .AutoCloseInputStream(
                            instrumentation.uiAutomation.executeShellCommand(
                                "cp ${context.getExternalFilesDir(
                                    null,
                                )}/isbn-review.png /data/local/tmp/isbn-review.png",
                            ),
                        ).use { it.readBytes() }
                    screenshot(scenario, "personal-library.png")
                    scenario.onActivity { activity ->
                        checkNotNull(
                            find(activity.window.decorView) {
                                it.contentDescription == context.getString(R.string.personal_library_history)
                            },
                        ).performClick()
                    }
                    waitUntil { assertText(scenario, R.string.personal_library_in_progress) }
                    scenario.recreate()
                    waitUntil { assertText(scenario, R.string.personal_library_in_progress) }
                    scenario.onActivity {
                        val back = it.findViewById<View>(R.id.library_back_to_collections)
                        assertTrue(back.isShown)
                        back.performClick()
                    }
                    waitUntil {
                        scenario.onActivity { activity ->
                            assertNotNull(
                                find(activity.window.decorView) {
                                    it is TextView && it.text.toString() == "Payment fixture book"
                                },
                            )
                        }
                    }
                    click(scenario, R.string.profile_doc_nghe)
                    waitUntil {
                        scenario.onActivity { assertTrue(it.findViewById<View>(R.id.book_detail_read).isEnabled) }
                    }
                    scenario.onActivity { it.findViewById<View>(R.id.book_detail_back).performClick() }
                    waitUntil {
                        scenario.onActivity {
                            assertTrue(
                                it.findViewById<View>(R.id.library_shortcuts).isShown,
                            )
                        }
                    }
                    scenario.onActivity { it.findViewById<View>(R.id.navigation_profile).performClick() }
                    waitUntil {
                        scenario.onActivity {
                            assertNotNull(
                                it.findViewById<View>(R.id.profile_membership_title),
                            )
                        }
                    }
                    scenario.onActivity { assertTrue(it.findViewById<View>(R.id.library_shortcuts) == null) }
                    screenshot(scenario, "profile-account-only.png")
                }
            }
        } finally {
            tokens.clear()
        }
    }

    @Test fun profileCardShowsServerBalanceAndMembership() {
        assumeTrue(BuildConfig.API_BASE_URL == "http://localhost:18080/api/v1/")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 37) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.ACCESS_LOCAL_NETWORK,
            )
        }
        val tokens = KeystoreAuthTokenStore(context)
        assertTrue(tokens.save("fixture-token"))
        try {
            PaymentFixture().use {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    waitUntil {
                        scenario.onActivity {
                            assertEquals(
                                R.id.homeFragment,
                                it.findNavController(R.id.main_nav_host).currentDestination?.id,
                            )
                        }
                    }
                    scenario.onActivity { it.findViewById<View>(R.id.navigation_profile).performClick() }
                    waitUntil {
                        scenario.onActivity {
                            assertEquals(
                                context.getString(R.string.profile_hoi_vien_thuong),
                                it.findViewById<TextView>(R.id.profile_membership_title).text.toString(),
                            )
                            assertEquals(
                                vnd(500000),
                                it.findViewById<TextView>(R.id.profile_wallet_balance).text.toString(),
                            )
                        }
                    }
                    screenshot(scenario, "profile-account.png")
                    scenario.onActivity { it.findViewById<View>(R.id.profile_transactions_action).performClick() }
                    waitUntil {
                        scenario.onActivity { activity ->
                            val modal = checkNotNull(walletDialogRoot(activity))
                            assertTrue(activity.findViewById<View>(R.id.profile_transactions_action).isShown)
                            val reference =
                                checkNotNull(
                                    find(modal) {
                                        it is TextView && it.text.toString() == "TKC7H2K9QXM"
                                    },
                                )
                            (reference.parent as View).performClick()
                        }
                    }
                    waitUntil { assertText(scenario, R.string.payment_cancel) }
                    scenario.recreate()
                    waitUntil { assertText(scenario, R.string.payment_cancel) }
                    scenario.onActivity { activity ->
                        val modal = checkNotNull(walletDialogRoot(activity))
                        checkNotNull(
                            find(modal) {
                                it.contentDescription == context.getString(R.string.social_close)
                            },
                        ).performClick()
                    }
                    waitUntil { scenario.onActivity { assertTrue(walletDialogRoot(it) == null) } }
                    scenario.onActivity { it.findViewById<View>(R.id.profile_membership_action).performClick() }
                    waitUntil { assertText(scenario, R.string.payment_vip_active) }
                }
            }
        } finally {
            tokens.clear()
        }
    }

    @Test fun checkoutRestoresOrderAndOpensOwnedBookAfterServerConfirmation() {
        assumeTrue(BuildConfig.API_BASE_URL == "http://localhost:18080/api/v1/")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 37) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.ACCESS_LOCAL_NETWORK,
            )
        }
        val tokens = KeystoreAuthTokenStore(context)
        assertTrue(tokens.save("fixture-token"))
        PaymentFixture().use { fixture ->
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                waitUntil {
                    scenario.onActivity {
                        assertEquals(R.id.homeFragment, it.findNavController(R.id.main_nav_host).currentDestination?.id)
                    }
                }
                scenario.onActivity { activity ->
                    val home =
                        activity.supportFragmentManager
                            .findFragmentById(R.id.main_nav_host)
                            ?.childFragmentManager
                            ?.fragments
                            ?.filterIsInstance<HomeFragment>()
                            ?.first()
                    checkNotNull(home)
                        .childFragmentManager
                        .beginTransaction()
                        .replace(R.id.main_content_container, BookDetailFragment.newInstance("tay-du-ky"))
                        .addToBackStack(null)
                        .commit()
                }
                waitUntil {
                    scenario.onActivity {
                        assertTrue(it.findViewById<View>(R.id.book_detail_unlock).isShown)
                        assertTrue(!it.findViewById<View>(R.id.book_detail_read).isShown)
                        assertTrue(!it.findViewById<View>(R.id.book_detail_listen).isShown)
                    }
                }
                scenario.onActivity { it.findViewById<View>(R.id.book_detail_unlock).performClick() }
                waitUntil { assertText(scenario, R.string.social_confirm) }
                screenshot(scenario, "payment-quote.png")
                click(scenario, R.string.social_confirm)
                waitUntil { assertText(scenario, R.string.payment_purchase_success) }
                assertEquals(1, fixture.creates.get())
                scenario.recreate()
                waitUntil { assertText(scenario, R.string.payment_purchase_success) }
                assertEquals(1, fixture.creates.get())
                screenshot(scenario, "payment-paid.png")
                click(scenario, R.string.payment_invoice_export)
                waitUntil {
                    scenario.onActivity { activity ->
                        val home =
                            activity.supportFragmentManager
                                .findFragmentById(R.id.main_nav_host)
                                ?.childFragmentManager
                                ?.fragments
                                ?.filterIsInstance<HomeFragment>()
                                ?.first()
                        val payment =
                            checkNotNull(home)
                                .childFragmentManager
                                .findFragmentByTag(PaymentFragment.WALLET_DIALOG) as PaymentFragment
                        val invoice =
                            payment.childFragmentManager.findFragmentByTag(
                                "payment_invoice",
                            ) as? PaymentInvoiceDialog
                        val root = checkNotNull(invoice).requireDialog().window?.decorView
                        val web =
                            checkNotNull(
                                find(checkNotNull(root)) { it is android.webkit.WebView },
                            ) as android.webkit.WebView
                        assertTrue(web.contentHeight > 0)
                        assertTrue(!web.settings.javaScriptEnabled && !web.settings.allowFileAccess)
                        assertTrue(!web.settings.allowContentAccess && web.settings.blockNetworkLoads)
                        val print =
                            find(root) {
                                it is Button &&
                                    it.text.toString() == context.getString(R.string.payment_invoice_print)
                            }
                        assertTrue(checkNotNull(print).isEnabled)
                        checkNotNull(
                            find(root) { it.contentDescription == context.getString(R.string.social_close) },
                        ).performClick()
                    }
                }
                click(scenario, R.string.payment_open_purchase)
                waitUntil { assertText(scenario, R.string.payment_access_owned) }
                scenario.onActivity {
                    assertTrue(it.findViewById<View>(R.id.book_detail_read).isEnabled)
                    assertTrue(it.findViewById<View>(R.id.book_detail_listen).isEnabled)
                }
                scenario.onActivity { activity ->
                    val home =
                        activity.supportFragmentManager
                            .findFragmentById(R.id.main_nav_host)
                            ?.childFragmentManager
                            ?.fragments
                            ?.filterIsInstance<HomeFragment>()
                            ?.first()
                    checkNotNull(home)
                        .childFragmentManager
                        .beginTransaction()
                        .replace(R.id.main_content_container, PaymentFragment.newInstance("vip"))
                        .addToBackStack(null)
                        .commit()
                }
                waitUntil { assertText(scenario, R.string.payment_vip_active) }
                screenshot(scenario, "payment-vip.png")
                assertTrue(fixture.authenticated.get() > 0)
            }
        }
        tokens.clear()
    }

    @Test fun profileTopUpRestoresQrAndReloadsConfirmedBalance() {
        assumeTrue(BuildConfig.API_BASE_URL == "http://localhost:18080/api/v1/")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 37) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.ACCESS_LOCAL_NETWORK,
            )
        }
        val tokens = KeystoreAuthTokenStore(context)
        assertTrue(tokens.save("fixture-token"))
        try {
            PaymentFixture().use { fixture ->
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    waitUntil {
                        scenario.onActivity {
                            assertEquals(
                                R.id.homeFragment,
                                it.findNavController(R.id.main_nav_host).currentDestination?.id,
                            )
                        }
                    }
                    scenario.onActivity { it.findViewById<View>(R.id.navigation_profile).performClick() }
                    waitUntil {
                        scenario.onActivity {
                            assertEquals(
                                vnd(500000),
                                it.findViewById<TextView>(R.id.profile_wallet_balance).text.toString(),
                            )
                            assertTrue(it.findViewById<View>(R.id.profile_wallet_top_up).isShown)
                        }
                    }
                    scenario.onActivity { it.findViewById<View>(R.id.profile_wallet_top_up).performClick() }
                    waitUntil { assertText(scenario, R.string.wallet_choose_amount) }
                    scenario.onActivity {
                        assertNotNull(walletDialogRoot(it))
                        assertTrue(it.findViewById<View>(R.id.profile_wallet_balance).isShown)
                    }
                    onView(withText(vnd(100000))).perform(click())
                    onView(withText(context.getString(R.string.wallet_top_up_confirm, vnd(100000))))
                        .check(
                            androidx.test.espresso.assertion.ViewAssertions.matches(
                                androidx.test.espresso.matcher.ViewMatchers
                                    .isDisplayed(),
                            ),
                        )
                    onView(withId(android.R.id.button1)).check(
                        androidx.test.espresso.assertion.ViewAssertions.matches(
                            withText(R.string.social_confirm),
                        ),
                    )
                    onView(withId(android.R.id.button1)).perform(click())
                    waitUntil { assertText(scenario, R.string.payment_pending) }
                    scenario.recreate()
                    waitUntil { assertText(scenario, R.string.payment_pending) }
                    assertEquals(1, fixture.topUpCreates.get())
                    waitUntil {
                        scenario.onActivity { activity ->
                            val modal = checkNotNull(walletDialogRoot(activity))
                            assertEquals(
                                "TKC9H2K9QXM",
                                modal.findViewById<TextView>(R.id.top_up_reference).text.toString(),
                            )
                            assertEquals(vnd(100000), modal.findViewById<TextView>(R.id.top_up_amount).text.toString())
                            assertEquals(
                                "TEST RECEIVER",
                                modal.findViewById<TextView>(R.id.top_up_account_name).text.toString(),
                            )
                            assertEquals(View.VISIBLE, modal.findViewById<View>(R.id.top_up_bank_badge).visibility)
                            assertEquals(View.GONE, modal.findViewById<View>(R.id.top_up_bank_fallback).visibility)
                            val image = modal.findViewById<android.widget.ImageView>(R.id.top_up_qr)
                            assertTrue(image.width > 0 && image.width == image.height)
                            assertNotNull(image.drawable)
                            modal.findViewById<View>(R.id.top_up_copy_transfer_content).performClick()
                            val clipboard =
                                context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as
                                    android.content.ClipboardManager
                            assertEquals(
                                "TKC9H2K9QXM",
                                clipboard.primaryClip
                                    ?.getItemAt(0)
                                    ?.text
                                    .toString(),
                            )
                        }
                    }
                    fixture.topUpPaid.set(true)
                    click(scenario, R.string.payment_refresh)
                    waitUntil { assertText(scenario, R.string.wallet_top_up_success) }
                    waitUntil {
                        scenario.onActivity {
                            assertNotNull(
                                find(checkNotNull(walletDialogRoot(it))) { view ->
                                    view is TextView &&
                                        view.text.contains(vnd(600000))
                                },
                            )
                            assertTrue(
                                find(checkNotNull(walletDialogRoot(it))) { view ->
                                    view.contentDescription ==
                                        context.getString(R.string.payment_qr_description)
                                } == null,
                            )
                        }
                    }
                    scenario.onActivity { activity ->
                        checkNotNull(
                            find(checkNotNull(walletDialogRoot(activity))) {
                                it.contentDescription == context.getString(R.string.social_close)
                            },
                        ).performClick()
                    }
                    waitUntil {
                        scenario.onActivity {
                            assertTrue(walletDialogRoot(it) == null)
                            assertEquals(
                                vnd(600000),
                                it.findViewById<TextView>(R.id.profile_wallet_balance).text.toString(),
                            )
                        }
                    }
                }
            }
        } finally {
            tokens.clear()
        }
    }

    @Test fun qrPreservesExactServerPayload() {
        val payload = "000201010212-VietQR-fixture-TKC7H2K9QXM"
        val bitmap = paymentQr(payload, 640)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val decoded =
            MultiFormatReader().decode(
                BinaryBitmap(HybridBinarizer(RGBLuminanceSource(bitmap.width, bitmap.height, pixels))),
            )
        assertEquals(payload, decoded.text)
    }

    private fun featuredPosition(activity: MainActivity): Int {
        val slider = activity.findViewById<RecyclerView>(R.id.library_featured_slider)
        assertEquals(RecyclerView.SCROLL_STATE_IDLE, slider.scrollState)
        val position = (slider.layoutManager as LinearLayoutManager).findFirstCompletelyVisibleItemPosition()
        assertTrue(position != RecyclerView.NO_POSITION)
        return position
    }

    private fun walletDialogRoot(activity: MainActivity): View? {
        val home =
            activity.supportFragmentManager
                .findFragmentById(R.id.main_nav_host)
                ?.childFragmentManager
                ?.fragments
                ?.filterIsInstance<HomeFragment>()
                ?.firstOrNull()
        return (home?.childFragmentManager?.findFragmentByTag(PaymentFragment.WALLET_DIALOG) as? PaymentFragment)
            ?.dialog
            ?.window
            ?.decorView
    }

    private fun click(
        scenario: ActivityScenario<MainActivity>,
        resource: Int,
    ) {
        scenario.onActivity { activity ->
            checkNotNull(
                find(walletDialogRoot(activity) ?: activity.window.decorView) {
                    it is Button &&
                        it.text.toString() == activity.getString(resource)
                },
            ).performClick()
        }
    }

    private fun assertText(
        scenario: ActivityScenario<MainActivity>,
        resource: Int,
    ) {
        scenario.onActivity { activity ->
            assertNotNull(
                find(walletDialogRoot(activity) ?: activity.window.decorView) {
                    it is TextView &&
                        it.text.toString() == activity.getString(resource)
                },
            )
        }
    }

    private fun find(
        root: View,
        matches: (View) -> Boolean,
    ): View? {
        if (matches(root)) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) find(root.getChildAt(i), matches)?.let { return it }
        return null
    }

    private fun waitUntil(assertion: () -> Unit) {
        val deadline = System.currentTimeMillis() + 15_000
        var last: Throwable? = null
        while (System.currentTimeMillis() < deadline) {
            try {
                assertion()
                return
            } catch (error: AssertionError) {
                last = error
            } catch (error: Exception) {
                last =
                    error
            }
            Thread.sleep(100)
        }
        throw AssertionError("Timed out waiting for payment UI", last)
    }

    private fun screenshot(
        scenario: ActivityScenario<MainActivity>,
        name: String,
    ) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(150)
        scenario.onActivity { activity ->
            val root = activity.window.decorView
            val bitmap =
                android.graphics.Bitmap.createBitmap(
                    root.width,
                    root.height,
                    android.graphics.Bitmap.Config.ARGB_8888,
                )
            root.draw(android.graphics.Canvas(bitmap))
            java.io.File(activity.getExternalFilesDir(null), name).outputStream().use {
                assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = java.io.File(context.getExternalFilesDir(null), name).absolutePath
        android.os.ParcelFileDescriptor
            .AutoCloseInputStream(
                InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(
                    "cp $source /data/local/tmp/$name",
                ),
            ).use { it.readBytes() }
    }
}

private class PaymentFixture : AutoCloseable {
    private val socket = ServerSocket(18080)
    val paid = AtomicBoolean(false)
    val creates = AtomicInteger()
    val topUpPaid = AtomicBoolean(false)
    val topUpCreates = AtomicInteger()
    val authenticated = AtomicInteger()
    private val product = """
        {"type":"book",
        "book":{"id":12,
        "slug":"tay-du-ky",
        "title":"Payment fixture book",
        "access_level":"premium"},
        "vip_package":null}
    """
    private val worker =
        thread(isDaemon = true, name = "Payment fixture") {
            while (!socket.isClosed) {
                try {
                    socket.accept().use { connection ->
                        connection.soTimeout = 5000
                        val reader = connection.getInputStream().bufferedReader()
                        val start = reader.readLine().split(' ')
                        val method = start[0]
                        val path = start[1].substringBefore('?').removePrefix("/api/v1")
                        val headers = mutableMapOf<String, String>()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            headers[line.substringBefore(':').lowercase()] = line.substringAfter(':').trim()
                        }
                        var remaining = headers["content-length"]?.toIntOrNull() ?: 0
                        while (remaining > 0) {
                            if (reader.read() < 0) break
                            remaining--
                        }
                        if (headers["authorization"] == "Bearer fixture-token") authenticated.incrementAndGet()
                        val data =
                            when {
                                path == "/books/isbn-lookup" ->
                                    """
                                    {"status":"not_found","input_isbn":"9780306406157","language":"vi",
                                    "book":null,"introduction":null,"reviews":[],"praise":[],"criticism":[],
                                    "edition_notes":[],"review_coverage":"not_applicable",
                                    "limitations":["No public record"],"sources":[],
                                    "grounding":{"search_suggestions_html":null}}
                                    """
                                path == "/auth/me" ->
                                    """
                                    {"id":7,"username":"fixture.reader","full_name":"Fixture Reader",
                                    "birth_date":"1990-01-01","phone_number":"0900000000",
                                    "email":"reader@example.test","role":"reader","membership":"standard"}
                                    """
                                path == "/books/tay-du-ky" -> book()
                                path == "/me/library" ->
                                    """
                                    [{"book":{"id":12,"slug":"tay-du-ky","title":"Payment fixture book",
                                    "access_level":"premium"},"acquired_at":"2026-12-10T07:05:00Z",
                                    "order_reference":"TKC7H2K9QXM"}]
                                    """
                                path == "/payments/quote" -> quote()
                                path == "/me/wallet" ->
                                    """{"balance_vnd":${500000 + (if (topUpPaid.get()) 100000 else 0) - (if (paid.get()) 49000 else 0)},"top_up_amounts_vnd":[50000,100000],"top_up_enabled":true}"""
                                path == "/payments/top-ups" && method == "POST" -> {
                                    topUpCreates.incrementAndGet()
                                    topUpOrder()
                                }
                                path == "/payments/orders" -> "[${order()}]"
                                path == "/payments/orders/TKC9H2K9QXM" -> topUpOrder()
                                path == "/payments/purchases" && method == "POST" -> {
                                    creates.incrementAndGet()
                                    paid.set(true)
                                    order()
                                }
                                path.startsWith("/payments/orders/") -> order()
                                path == "/me/membership" ->
                                    """
 {"is_active":true,
 "expires_at":"2099-12-10T07:00:00Z",
 "periods":[]}
 """
                                path == "/payments/vip-packages" ->
                                    """
        [{"code":"vip_1m",
        "name":"VIP fixture",
        "price_vnd":69000,
        "duration_days":30,
        "projected_starts_at":"2099-12-10T07:00:00Z",
        "projected_expires_at":"2100-01-09T07:00:00Z",
        "renewal_note":"Extends existing membership"}]
    """
                                else -> "{}"
                            }
                        val response =
                            if (path in setOf("/me/library", "/payments/orders")) {
                                """{"data":$data,"meta":{"current_page":1,"last_page":1}}"""
                            } else {
                                """{"data":$data}"""
                            }
                        val bytes = response.toByteArray(Charsets.UTF_8)
                        val output = connection.getOutputStream()
                        output.write(
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                                .toByteArray(),
                        )
                        output.write(bytes)
                        output.flush()
                    }
                } catch (_: SocketException) {
                    if (!socket.isClosed) throw IllegalStateException("Fixture socket failed")
                }
            }
        }

    private fun book() =
        """
        {"id":12,
        "slug":"tay-du-ky",
        "title":"Payment fixture book",
        "author":{"name":"Fixture author"},
        "synopsis":"Fixture synopsis",
        "access_level":"premium",
        "price_vnd":49000,
        "vip_price_vnd":44100,
        "is_purchasable":${!paid.get()},
        "is_owned":${paid.get()},
        "can_access":${paid.get()},
        "access_reason":${if (paid.get()) "\"owned\"" else "null"},
        "has_epub":true,
        "has_audiobook":true}
    """

    private fun quote() =
        """
        {"product":$product,
        "list_price_vnd":49000,
        "discount_vnd":0,
        "discounts":[],
        "amount_vnd":49000,
        "benefits":"Permanent ebook and audiobook",
        "vip_duration_days":null,
        "vip_starts_at":null,
        "vip_expires_at":null}
    """

    private fun order(): String {
        val json = JsonParser.parseString(quote()).asJsonObject
        json.remove("benefits")
        json.addProperty("reference", "TKC7H2K9QXM")
        json.addProperty("status", if (paid.get()) "paid" else "pending")
        json.addProperty("refund_status", "none")
        json.addProperty("created_at", "2026-12-10T07:00:00Z")
        json.addProperty("expires_at", Instant.now().plusSeconds(1800).toString())
        json.addProperty("paid_at", if (paid.get()) Instant.now().toString() else null)
        json.add(
            "support",
            JsonParser.parseString("""{"message":"Do not pay twice","contact":"support@example.test"}"""),
        )
        if (paid.get()) {
            json.add(
                "fulfilment",
                JsonParser.parseString(
                    """
        {"type":"book_ownership",
        "book_id":12,
        "acquired_at":"2026-12-10T07:05:00Z",
        "starts_at":null,
        "ends_at":null,
        "revoked_at":null}
    """,
                ),
            )
        } else {
            val instructions =
                JsonObject().apply {
                    addProperty("bank_name", "BIDV")
                    addProperty("account_number", "962470001")
                    addProperty("account_name", "TEST RECEIVER")
                    addProperty("amount_vnd", 49000)
                    addProperty("transfer_content", "TKC7H2K9QXM")
                    addProperty("qr_payload", "VietQR fixture payload TKC7H2K9QXM")
                    addProperty("expires_at", Instant.now().plusSeconds(1800).toString())
                }
            json.add("instructions", instructions)
        }
        return json.toString()
    }

    private fun topUpOrder(): String {
        val json = JsonParser.parseString(order()).asJsonObject
        json.addProperty("reference", "TKC9H2K9QXM")
        json.addProperty("status", if (topUpPaid.get()) "paid" else "pending")
        json.add("product", JsonParser.parseString("""{"type":"wallet_top_up","book":null,"vip_package":null}"""))
        json.addProperty("amount_vnd", 100000)
        json.addProperty("list_price_vnd", 100000)
        json.addProperty("discount_vnd", 0)
        json.remove("fulfilment")
        json.remove("instructions")
        if (topUpPaid.get()) {
            json.add(
                "fulfilment",
                JsonObject().apply {
                    addProperty("type", "wallet_credit")
                    addProperty("acquired_at", Instant.now().toString())
                },
            )
        } else {
            json.add(
                "instructions",
                JsonObject().apply {
                    addProperty("bank_name", "BIDV")
                    addProperty("account_number", "962470001")
                    addProperty("account_name", "TEST RECEIVER")
                    addProperty("amount_vnd", 100000)
                    addProperty("transfer_content", "TKC9H2K9QXM")
                    addProperty("qr_payload", "VietQR fixture payload TKC9H2K9QXM")
                    addProperty("expires_at", Instant.now().plusSeconds(1800).toString())
                },
            )
        }
        return json.toString()
    }

    override fun close() {
        socket.close()
        worker.join(1000)
    }
}
