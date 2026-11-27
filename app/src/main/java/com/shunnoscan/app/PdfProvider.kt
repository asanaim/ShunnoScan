package com.shunnoscan.app

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Read only provider that shares library PDFs with other apps through temporary URI grants.
 * Not exported. Serves only files inside filesDir/pdfs ("pdfs/...") and, for libraries from
 * v2.x, cacheDir ("cache/..."); paths are canonicalised so "../" cannot escape those roots.
 */
class PdfProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    private fun resolve(uri: Uri): File {
        val ctx = context ?: throw FileNotFoundException("no context")
        val segments = uri.pathSegments
        if (segments.size < 2) throw FileNotFoundException("bad path")
        val root = when (segments[0]) {
            ROOT_PDFS -> File(ctx.filesDir, ROOT_PDFS)
            ROOT_LEGACY_CACHE -> ctx.cacheDir
            else -> throw FileNotFoundException("unknown root")
        }.canonicalFile
        val file = File(root, segments.drop(1).joinToString(File.separator)).canonicalFile
        if (!file.path.startsWith(root.path + File.separator)) throw FileNotFoundException("outside root")
        if (!file.isFile) throw FileNotFoundException("missing")
        return file
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("read only")
        return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val file = resolve(uri)
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val row = cols.map {
            when (it) {
                OpenableColumns.DISPLAY_NAME -> file.name
                OpenableColumns.SIZE -> file.length()
                else -> null
            }
        }
        return MatrixCursor(cols, 1).apply { addRow(row) }
    }

    override fun getType(uri: Uri): String = "application/pdf"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    companion object {
        const val ROOT_PDFS = "pdfs"
        private const val ROOT_LEGACY_CACHE = "cache"

        fun authority(packageName: String) = "$packageName.provider"

        /** URI for filesDir/pdfs/[relative]. */
        fun uriFor(packageName: String, relative: String): Uri =
            Uri.Builder().scheme("content").authority(authority(packageName)).appendPath(ROOT_PDFS)
                .apply { relative.split('/').forEach { appendPath(it) } }.build()
    }
}
