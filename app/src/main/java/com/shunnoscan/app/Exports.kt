package com.shunnoscan.app

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.OutputStream

/** Copies of finished scans in the public Downloads/ShunnoScan folder (Android 10 and later). */
object Exports {

    private val folder = Environment.DIRECTORY_DOWNLOADS + "/ShunnoScan"

    /**
     * Writes a new Downloads entry through MediaStore (no storage permission needed) and returns its
     * URI, kept so the entry can be renamed later. Returns null on Android 9 and earlier, where the
     * file stays in the app library and can be shared from there.
     */
    fun toDownloads(context: Context, name: String, mime: String, write: (OutputStream) -> Unit): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val cr = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, folder)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            cr.openOutputStream(uri)?.use(write) ?: error("no stream")
            cr.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            uri
        } catch (e: Exception) {
            cr.delete(uri, null, null)
            null
        }
    }

    /**
     * Renames a Downloads entry this app created to [base] plus its own ending (".pdf", ".txt" or
     * "_table.csv"). Fails, without changing anything, when the user deleted or moved the file, or
     * when the app was reinstalled and no longer owns it. MediaStore adds " (1)" on a name clash.
     */
    fun rename(context: Context, uri: Uri, base: String): Boolean = runCatching {
        val cr = context.contentResolver
        val current = cr.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: return false
        val ending = ENDINGS.firstOrNull { current.endsWith(it, ignoreCase = true) } ?: return false
        if (current == base + ending) return true
        cr.update(uri, ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, base + ending) }, null, null) == 1
    }.getOrDefault(false)

    /** Deletes a Downloads entry this app created. False if it is already gone or not ours. */
    fun delete(context: Context, uri: Uri): Boolean =
        runCatching { context.contentResolver.delete(uri, null, null) == 1 }.getOrDefault(false)

    private val ENDINGS = listOf("_table.csv", ".pdf", ".txt")
}
