package com.shunnoscan.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri

/** One library entry. [progress] is UI only (never stored): null when idle, else "page x of n". */
data class DocRecord(
    val id: Long,
    val title: String,
    val pdfUri: Uri?,
    val pageCount: Int,
    val date: String,
    val scriptLabel: String,
    val ocrText: String,
    val csvTable: String = "",
    val phone: String? = null,
    val email: String? = null,
    val isRedacted: Boolean = false,
    val isIdStitch: Boolean = false,
    val isSearchable: Boolean = false,
    /** Copies in Downloads/ShunnoScan (MediaStore URIs), renamed together with the document. */
    val exports: List<Uri> = emptyList(),
    val progress: String? = null,
) {
    val isProcessing: Boolean get() = progress != null
}

/**
 * Local library database (shunnoscan.db). Version 1 is the v2.x and 3.0.x schema; version 2 adds
 * the exports column. Upgrades only add that column, so existing libraries are kept.
 */
class DocStore(context: Context) : SQLiteOpenHelper(context, "shunnoscan.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE scanned_docs (id INTEGER PRIMARY KEY, title TEXT, pdf_uri TEXT, page_count INTEGER, " +
                "scan_date TEXT, script_label TEXT, ocr_text TEXT, csv_table TEXT, detected_phone TEXT, " +
                "detected_email TEXT, is_redacted INTEGER, is_id_stitch INTEGER, is_searchable INTEGER, exports TEXT)",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE scanned_docs ADD COLUMN exports TEXT")
    }

    fun upsert(doc: DocRecord) {
        val v = ContentValues(14).apply {
            put("id", doc.id)
            put("title", doc.title)
            put("pdf_uri", doc.pdfUri?.toString())
            put("page_count", doc.pageCount)
            put("scan_date", doc.date)
            put("script_label", doc.scriptLabel)
            put("ocr_text", doc.ocrText)
            put("csv_table", doc.csvTable)
            put("detected_phone", doc.phone)
            put("detected_email", doc.email)
            put("is_redacted", if (doc.isRedacted) 1 else 0)
            put("is_id_stitch", if (doc.isIdStitch) 1 else 0)
            put("is_searchable", if (doc.isSearchable) 1 else 0)
            put("exports", doc.exports.joinToString("\n"))
        }
        writableDatabase.insertWithOnConflict("scanned_docs", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun delete(id: Long) {
        writableDatabase.delete("scanned_docs", "id = ?", arrayOf(id.toString()))
    }

    fun all(): List<DocRecord> {
        val list = ArrayList<DocRecord>()
        readableDatabase.query("scanned_docs", null, null, null, null, null, "id DESC").use { c ->
            val iId = c.getColumnIndexOrThrow("id")
            val iTitle = c.getColumnIndexOrThrow("title")
            val iUri = c.getColumnIndexOrThrow("pdf_uri")
            val iPages = c.getColumnIndexOrThrow("page_count")
            val iDate = c.getColumnIndexOrThrow("scan_date")
            val iScript = c.getColumnIndexOrThrow("script_label")
            val iText = c.getColumnIndexOrThrow("ocr_text")
            val iCsv = c.getColumnIndexOrThrow("csv_table")
            val iPhone = c.getColumnIndexOrThrow("detected_phone")
            val iEmail = c.getColumnIndexOrThrow("detected_email")
            val iRed = c.getColumnIndexOrThrow("is_redacted")
            val iStitch = c.getColumnIndexOrThrow("is_id_stitch")
            val iSearch = c.getColumnIndexOrThrow("is_searchable")
            val iExports = c.getColumnIndexOrThrow("exports")
            while (c.moveToNext()) {
                val uri = c.getString(iUri)
                list.add(
                    DocRecord(
                        id = c.getLong(iId),
                        title = c.getString(iTitle).orEmpty(),
                        pdfUri = if (uri.isNullOrEmpty()) null else Uri.parse(uri),
                        pageCount = c.getInt(iPages),
                        date = c.getString(iDate).orEmpty(),
                        scriptLabel = c.getString(iScript) ?: "English",
                        ocrText = c.getString(iText).orEmpty(),
                        csvTable = c.getString(iCsv).orEmpty(),
                        phone = c.getString(iPhone),
                        email = c.getString(iEmail),
                        isRedacted = c.getInt(iRed) == 1,
                        isIdStitch = c.getInt(iStitch) == 1,
                        isSearchable = c.getInt(iSearch) == 1,
                        exports = c.getString(iExports).orEmpty().split('\n').filter { it.isNotBlank() }.map(Uri::parse),
                    ),
                )
            }
        }
        return list
    }
}
