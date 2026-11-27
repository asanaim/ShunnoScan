package com.shunnoscan.app

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.OutputStream

/** Copies of finished scans in the public Downloads/ShunnoScan folder (Android 10 and later). */
object Exports {

    private val folder = Environment.DIRECTORY_DOWNLOADS + "/ShunnoScan"

    /**
     * Writes a new Downloads entry through MediaStore (no storage permission needed). Returns false
     * on Android 9 and earlier, where the file stays in the app library and can be shared from there.
     */
    fun toDownloads(context: Context, name: String, mime: String, write: (OutputStream) -> Unit): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val cr = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, folder)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            cr.openOutputStream(uri)?.use(write) ?: error("no stream")
            cr.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            true
        } catch (e: Exception) {
            cr.delete(uri, null, null)
            false
        }
    }
}
