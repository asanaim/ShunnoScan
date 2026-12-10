package com.shunnoscan.app

import android.app.ActivityManager
import android.content.ComponentName
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

/** Camera Scan on a phone that has Play services with the scanner and enough RAM. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScannerLaunchTest {

    @After
    fun detachScreens() = ScanEngine.detachScreensForTests()


    @Test
    fun cameraScanLaunchesScannerDelegate() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        shadowOf(activity.getSystemService(ActivityManager::class.java))
            .setMemoryInfo(ActivityManager.MemoryInfo().apply { totalMem = 4L shl 30; availMem = 2L shl 30 })
        val pm = shadowOf(activity.packageManager)
        pm.installPackage(
            PackageInfo().apply {
                packageName = GMS
                longVersionCode = 254_000_000
                applicationInfo = ApplicationInfo().apply { packageName = GMS; enabled = true }
            },
        )
        val scan = ComponentName(GMS, "$GMS.mlkit.ScanActivity")
        pm.addActivityIfNotPresent(scan)
        pm.addIntentFilterForActivity(scan, IntentFilter("$GMS.mlkit.ACTION_SCAN_DOCUMENT").apply { addCategory("android.intent.category.DEFAULT") })

        var uncaught: Throwable? = null
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught = e }
        find(activity.window.decorView, "Camera Scan")!!.performClick()
        repeat(50) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }

        assertEquals(null, uncaught)
        assertEquals(null, ShadowAlertDialog.getLatestAlertDialog())
        // The IntentSender from ML Kit points at its delegate activity inside this app.
        val started = shadowOf(activity).nextStartedActivityForResult
        assertNotNull(started)
        assertTrue(started.intent.component!!.className.endsWith("GmsDocumentScanningDelegateActivity"))
        // The delegate (ML Kit's AndroidX activity inside this app) hands over to Play services' scanner.
        val delegate = Robolectric.buildActivity(
            Class.forName(started.intent.component!!.className).asSubclass(android.app.Activity::class.java),
            started.intent,
        ).setup().get()
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }
        assertEquals(null, uncaught)
        val toGms = shadowOf(delegate).nextStartedActivityForResult ?: shadowOf(delegate).nextStartedActivity?.let { null }
        assertEquals("$GMS.mlkit.ACTION_SCAN_DOCUMENT", toGms!!.intent.action)
        controller.pause().stop().destroy()
    }

    private fun find(v: View, text: String): View? {
        if (v is TextView && v.text.toString() == text) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), text)?.let { return it }
        return null
    }

    private companion object {
        const val GMS = "com.google.android.gms"
    }
}
