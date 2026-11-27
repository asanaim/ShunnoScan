package com.shunnoscan.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Looper
import android.view.View
import android.widget.ListView
import org.robolectric.RuntimeEnvironment
import com.shunnoscan.app.core.OcrScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileNotFoundException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppRobolectricTest {

    private fun waitForEngine() {
        repeat(200) {
            shadowOf(Looper.getMainLooper()).idle()
            if (ScanEngine.loaded) return
            Thread.sleep(20)
        }
    }

    private fun sampleDocs() = listOf(
        DocRecord(
            id = 3, title = "বাংলাদেশ_কৃষি_ব্যাংক_9445.pdf", pdfUri = Uri.parse("content://x/pdfs/3/a.pdf"), pageCount = 2,
            date = "Nov 27, 2026 • 06:40 PM", scriptLabel = "Bangla + English",
            ocrText = "বাংলাদেশ কৃষি ব্যাংক\nবনানী কর্পোরেট শাখা\nPhone: [REDACTED]", csvTable = "a,b", phone = null,
            email = "info@example.com", isRedacted = true, isSearchable = true,
        ),
        DocRecord(
            id = 2, title = "ShunnoScan_0002.pdf", pdfUri = null, pageCount = 3, date = "Nov 27, 2026 • 06:41 PM",
            scriptLabel = "English", ocrText = "", progress = "Reading page 2 of 3…",
        ),
        DocRecord(
            id = 1, title = "Electricity_Bill_1042.pdf", pdfUri = Uri.parse("content://x/pdfs/1/b.pdf"), pageCount = 1,
            date = "Nov 26, 2026 • 09:12 AM", scriptLabel = "English",
            ocrText = "DESCO Electricity Bill\nAccount 12 1500 30000", isSearchable = true, isIdStitch = true,
        ),
    )

    private fun render(view: View, name: String) {
        val w = view.width
        val h = view.height
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun screen(name: String) {
        waitForEngine()
        ScanEngine.docs.clear()
        ScanEngine.docs.addAll(sampleDocs())
        ScanEngine.installed.add(OcrScript.LATIN)
        ScanEngine.installed.add(OcrScript.BANG_ENG)
        ScanEngine.stitchId = true
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        activity.onChanged()
        shadowOf(Looper.getMainLooper()).idle()
        val root = activity.window.decorView
        val list = activity.findViewById<View>(R.id.content_column).let { findList(it) }!!
        assertEquals(3, list.adapter.count)
        render(root, name)
        controller.pause().stop().destroy()
        ScanEngine.stitchId = false
    }

    private fun findList(v: View): ListView? {
        if (v is ListView) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) findList(v.getChildAt(i))?.let { return it }
        return null
    }

    @Test
    fun mainScreenRendersLight() = screen("main_light")

    @Test
    @Config(qualifiers = "+night")
    fun mainScreenRendersDark() = screen("main_dark")

    @Test
    fun bundledModelsAreInstalledAndLibraryPersists() {
        waitForEngine()
        val ctx = RuntimeEnvironment.getApplication()
        val tess = File(ctx.filesDir, "tessdata")
        assertEquals(4_113_088L, File(tess, "eng.traineddata").length())
        assertEquals(855_841L, File(tess, "ben.traineddata").length())
        assertTrue(ModelStore(ctx).isInstalled(OcrScript.BANG_ENG))
        assertFalse(ModelStore(ctx).isInstalled(OcrScript.JAPANESE_ENG))

        val store = DocStore(ctx)
        val doc = sampleDocs()[0]
        store.upsert(doc)
        store.upsert(doc.copy(title = "renamed.pdf"))
        val all = store.all()
        assertEquals(1, all.size)
        assertEquals("renamed.pdf", all[0].title)
        assertEquals(doc.ocrText, all[0].ocrText)
        assertEquals(doc.pdfUri, all[0].pdfUri)
        assertTrue(all[0].isRedacted)
    }

    @Test
    fun providerServesOnlyLibraryFiles() {
        val ctx = RuntimeEnvironment.getApplication()
        val dir = File(ctx.filesDir, "pdfs/42").apply { mkdirs() }
        File(dir, "a.pdf").writeText("%PDF-1.4")
        File(ctx.filesDir, "secret.txt").writeText("x")
        val provider = Robolectric.setupContentProvider(PdfProvider::class.java, PdfProvider.authority(ctx.packageName))
        val ok = PdfProvider.uriFor(ctx.packageName, "42/a.pdf")
        provider.openFile(ok, "r").close()
        provider.query(ok, null, null, null, null).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("a.pdf", c.getString(0))
        }
        val escape = Uri.parse("content://${PdfProvider.authority(ctx.packageName)}/pdfs/..%2Fsecret.txt")
        assertTrue(runCatching { provider.openFile(escape, "r") }.exceptionOrNull() is FileNotFoundException)
        val other = Uri.parse("content://${PdfProvider.authority(ctx.packageName)}/files/secret.txt")
        assertTrue(runCatching { provider.openFile(other, "r") }.exceptionOrNull() is FileNotFoundException)
        assertTrue(runCatching { provider.openFile(ok, "rw") }.exceptionOrNull() is SecurityException)
    }
    @Test
    fun crashRecorderKeepsTraceForNextLaunchOnce() {
        val ctx = RuntimeEnvironment.getApplication()
        var delegated = false
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> delegated = true }
        CrashLog.install(ctx)
        Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), IllegalStateException("boom"))
        assertTrue(delegated)
        val report = CrashLog.takePending(ctx)!!
        assertTrue(report.contains("IllegalStateException: boom"))
        assertTrue(report.contains("Shunno Scan"))
        assertEquals(null, CrashLog.takePending(ctx))
    }

    @Test
    fun errorOnScanThreadFailsOnlyThatScan() {
        waitForEngine()
        val ctx = RuntimeEnvironment.getApplication()
        val img = File(ctx.cacheDir, "page.png")
        Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }
            .compress(Bitmap.CompressFormat.PNG, 100, img.outputStream())
        var uncaught: Throwable? = null
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught = e }
        val before = ScanEngine.docs.size
        // Bangla uses Tesseract; its native library cannot load on the JVM, which throws an Error.
        ScanEngine.selected = OcrScript.BANG_ENG
        repeat(2) { ScanEngine.submit(listOf(Uri.fromFile(img))) ; Thread.sleep(5) }
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            if (ScanEngine.docs.size == before) return@repeat
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(null, uncaught)
        assertEquals(before, ScanEngine.docs.size)
    }
}
