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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog
import java.io.File

/** OCR on/off switch and renaming. */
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

    /** Scans one image with OCR off and returns the saved document. */
    private fun scanWithoutOcr(): DocRecord {
        idleUntil { ScanEngine.loaded }
        ScanEngine.ocrEnabled = false
        ScanEngine.redactPii = true
        val before = ScanEngine.docs.map { it.id }.toSet()
        ScanEngine.submit(listOf(image()))
        val id = ScanEngine.docs.first { it.id !in before }.id
        idleUntil { ScanEngine.docs.firstOrNull { it.id == id }?.isProcessing == false || ScanEngine.docs.none { it.id == id } }
        return ScanEngine.docs.first { it.id == id }
    }

    @Test
    fun ocrOffMakesImageOnlyPdfWithoutRecognition() {
        // Tesseract cannot load on the JVM, so a successful scan proves recognition was skipped.
        val doc = scanWithoutOcr()
        assertEquals(ScanEngine.NO_OCR, doc.scriptLabel)
        assertFalse(doc.isSearchable)
        assertFalse(doc.isRedacted) // redaction needs OCR text, so it is not applied
        assertEquals("", doc.ocrText)
        assertEquals(1, doc.pageCount)
        val pdf = PdfProvider.fileFor(ctx, doc.pdfUri!!)!!
        assertTrue(pdf.isFile && pdf.readBytes().decodeToString(0, 5) == "%PDF-")
        assertTrue(doc.title.startsWith("ShunnoScan_"))
        // The choice is remembered.
        assertFalse(ctx.getSharedPreferences("settings", 0).getBoolean("ocr", true))
        ScanEngine.ocrEnabled = true
        ScanEngine.redactPii = false
    }

    @Test
    fun renameMovesFileUpdatesRecordAndPersists() {
        val doc = scanWithoutOcr()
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
        ScanEngine.ocrEnabled = true
    }

    @Test
    fun newScanOffersNameDialogThatRenames() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val doc = scanWithoutOcr()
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
        ScanEngine.ocrEnabled = true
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
