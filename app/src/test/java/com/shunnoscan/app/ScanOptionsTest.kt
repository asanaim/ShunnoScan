package com.shunnoscan.app

import android.app.AlertDialog
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import android.widget.EditText
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import com.shunnoscan.app.core.Box
import com.shunnoscan.app.core.OcrWord
import com.shunnoscan.app.core.PageText
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog
import java.io.File

/** OCR text display switch, renaming and deleting. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScanOptionsTest {

    private val ctx get() = RuntimeEnvironment.getApplication()

    private fun idleUntil(timeoutMs: Long = 15_000, done: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!done()) {
            check(System.currentTimeMillis() < end) { "timed out" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun image(): Uri {
        val f = File(ctx.cacheDir, "page_${System.nanoTime()}.png")
        Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }
            .compress(Bitmap.CompressFormat.PNG, 100, f.outputStream())
        return Uri.fromFile(f)
    }

    /** Scans one image with a stand-in recognizer and returns the saved document. */
    private fun scan(ocrShown: Boolean = true): DocRecord {
        idleUntil { ScanEngine.loaded }
        ScanEngine.ocrEnabled = ocrShown
        ScanEngine.recognizerForTests = { _, _ ->
            val words = listOf(OcrWord("Electricity", Box(40, 40, 260, 80)), OcrWord("Bill", Box(280, 40, 360, 80)))
            PageText(words, "Electricity Bill")
        }
        val before = ScanEngine.docs.map { it.id }.toSet()
        ScanEngine.submit(listOf(image()))
        val id = ScanEngine.docs.first { it.id !in before }.id
        idleUntil { ScanEngine.docs.firstOrNull { it.id == id }?.isProcessing == false || ScanEngine.docs.none { it.id == id } }
        return ScanEngine.docs.first { it.id == id }
    }

    @After
    fun reset() {
        ScanEngine.detachScreensForTests()
        ScanEngine.ocrEnabled = true
    }

    @Test
    fun ocrOffHidesTextOnCardsButPdfStaysSearchable() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val doc = scan(ocrShown = false)
        ShadowAlertDialog.getLatestAlertDialog()?.dismiss()
        // Text is still recognised and stored, and the PDF carries the text layer.
        assertTrue(doc.isSearchable)
        assertEquals("Electricity Bill", doc.ocrText)
        val pdf = PdfProvider.fileFor(ctx, doc.pdfUri!!)!!.readBytes().decodeToString()
        assertTrue(pdf.startsWith("%PDF-") && pdf.contains("/ToUnicode"))
        assertTrue(doc.title.startsWith("Electricity_Bill_"))
        // Cards hide the text while OCR is off, and show it again when it is turned on.
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(null, visibleText(activity.window.decorView, "Full OCR"))
        assertFalse(ctx.getSharedPreferences("settings", 0).getBoolean("ocr", true))
        visibleText(activity.window.decorView, "OCR Off")!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(visibleText(activity.window.decorView, "Full OCR"))
        activity.finish()
    }

    /** A shown TextView with exactly [text], inside shown parents. */
    private fun visibleText(v: android.view.View, text: String): android.view.View? {
        if (!v.isShown) return null
        if (v is android.widget.TextView && v.text.toString() == text) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) visibleText(v.getChildAt(i), text)?.let { return it }
        return null
    }

    @Test
    fun deleteRemovesFilesRowAndCard() {
        val doc = scan()
        val folder = PdfProvider.fileFor(ctx, doc.pdfUri!!)!!.parentFile!!
        assertTrue(folder.isDirectory)
        assertFalse(ScanEngine.delete(-1, withDownloads = true))
        assertTrue(ScanEngine.delete(doc.id, withDownloads = true))
        assertTrue(ScanEngine.docs.none { it.id == doc.id })
        idleUntil { !folder.exists() }
        idleUntil { DocStore(ctx).all().none { it.id == doc.id } }
    }

    @Test
    fun renameMovesFileUpdatesRecordAndPersists() {
        val doc = scan()
        val oldFile = PdfProvider.fileFor(ctx, doc.pdfUri!!)!!
        assertFalse(ScanEngine.rename(doc.id, " ../ "))      // nothing usable left
        assertTrue(ScanEngine.rename(doc.id, "জমির দলিল: ২০২৬"))
        idleUntil { ScanEngine.docs.first { it.id == doc.id }.title != doc.title }
        val renamed = ScanEngine.docs.first { it.id == doc.id }
        assertEquals("জমির দলিল_ ২০২৬.pdf", renamed.title)
        val newFile = PdfProvider.fileFor(ctx, renamed.pdfUri!!)!!
        assertEquals(oldFile.parentFile, newFile.parentFile)
        assertTrue(newFile.isFile)
        assertFalse(oldFile.exists())
        // Provider serves the new name, and the library database has it.
        ctx.contentResolver.openFileDescriptor(renamed.pdfUri!!, "r")!!.close()
        assertEquals(renamed.title, DocStore(ctx).all().first { it.id == doc.id }.title)
    }

    @Test
    fun newScanOffersNameDialogThatRenames() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val doc = scan()
        val dialog = ShadowAlertDialog.getLatestAlertDialog() as AlertDialog
        assertTrue(dialog.isShowing)
        val input = ((dialog.findViewById<FrameLayout>(android.R.id.custom) ?: error("no view"))
            .let { find(it) })!!
        assertEquals(doc.title.removeSuffix(".pdf"), input.text.toString())
        input.setText("Electricity bill")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idleUntil { ScanEngine.docs.first { it.id == doc.id }.title == "Electricity bill.pdf" }
        assertFalse(dialog.isShowing)
        activity.finish()
    }

    private fun find(v: android.view.View): EditText? {
        if (v is EditText) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
        return null
    }

    @Test
    fun version1LibraryUpgradesAndKeepsDocuments() {
        val path = ctx.getDatabasePath("shunnoscan.db").apply { parentFile?.mkdirs(); delete() }
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            db.execSQL(
                "CREATE TABLE scanned_docs (id INTEGER PRIMARY KEY, title TEXT, pdf_uri TEXT, page_count INTEGER, " +
                    "scan_date TEXT, script_label TEXT, ocr_text TEXT, csv_table TEXT, detected_phone TEXT, " +
                    "detected_email TEXT, is_redacted INTEGER, is_id_stitch INTEGER, is_searchable INTEGER)",
            )
            db.execSQL("INSERT INTO scanned_docs VALUES (7, 'Old.pdf', '', 1, 'd', 'English', 'text', '', NULL, NULL, 0, 0, 1)")
            db.version = 1
        }
        val store = DocStore(ctx)
        val old = store.all().single()
        assertEquals("Old.pdf", old.title)
        assertTrue(old.exports.isEmpty())
        val withExports = old.copy(exports = listOf(Uri.parse("content://media/external/downloads/1"), Uri.parse("content://media/external/downloads/2")))
        store.upsert(withExports)
        assertEquals(withExports.exports, DocStore(ctx).all().single().exports)
        assertNotNull(store.readableDatabase)
        assertEquals(2, store.readableDatabase.version)
    }
}
