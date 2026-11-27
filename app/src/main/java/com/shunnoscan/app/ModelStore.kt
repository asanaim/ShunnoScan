package com.shunnoscan.app

import android.content.Context
import com.shunnoscan.app.core.OcrScript
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/** Tesseract model files in app private storage (filesDir/tessdata). */
class ModelStore(private val context: Context) {

    /** Parent directory passed to TessBaseAPI.init (it appends "tessdata"). */
    val dataPath: String get() = context.filesDir.absolutePath

    private val dir: File get() = File(context.filesDir, "tessdata").apply { mkdirs() }

    /** Copies the bundled eng + ben models out of the APK once (Tesseract needs real files). */
    @Throws(IOException::class)
    fun ensureBundled() = synchronized(INSTALL_LOCK) {
        for ((name, size) in OcrScript.BUNDLED) {
            val target = File(dir, name)
            if (target.isFile && target.length() == size) continue
            val tmp = File(dir, "$name.tmp")
            context.assets.open("tessdata/$name").use { input -> tmp.outputStream().use { input.copyTo(it, 64 * 1024) } }
            if (tmp.length() != size || !tmp.renameTo(target)) {
                tmp.delete()
                throw IOException("could not install $name")
            }
        }
    }

    fun isInstalled(script: OcrScript): Boolean {
        val name = script.modelFile ?: return true
        return File(dir, name).length() == script.sizeBytes
    }

    fun delete(script: OcrScript) {
        script.modelFile?.let { File(dir, it).delete() }
    }

    /**
     * Downloads [script]'s model over HTTPS from a pinned tessdata_fast commit, enforces the expected
     * size and SHA-256, then moves it into place atomically. Blocking; call off the main thread.
     */
    @Throws(IOException::class)
    fun download(script: OcrScript, onProgress: (Int) -> Unit) {
        val name = script.modelFile ?: return
        val url = URL(script.downloadUrl)
        val tmp = File(dir, "$name.part")
        val conn = url.openConnection() as HttpsURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.instanceFollowRedirects = false
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var lastPct = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > script.sizeBytes) throw IOException("unexpected size")
                        digest.update(buf, 0, n)
                        output.write(buf, 0, n)
                        val pct = (total * 100 / script.sizeBytes).toInt()
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct)
                        }
                    }
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            if (total != script.sizeBytes || hex != script.sha256) throw IOException("checksum mismatch")
            if (!tmp.renameTo(File(dir, name))) throw IOException("could not install $name")
        } finally {
            conn.disconnect()
            tmp.delete()
        }
    }

    private companion object {
        /** One lock for all instances: they share the same directory. */
        val INSTALL_LOCK = Any()
    }
}
