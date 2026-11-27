package com.shunnoscan.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.shunnoscan.app.core.Layout
import com.shunnoscan.app.core.Naming
import com.shunnoscan.app.core.OcrScript
import com.shunnoscan.app.core.OcrWord
import com.shunnoscan.app.core.Pii
import com.shunnoscan.app.core.SearchablePdf
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * App wide state and the scan pipeline. Lives as long as the process, so a scan keeps running
 * through rotation, theme changes or leaving the screen.
 *
 * Threading: all public state is read and written on the main thread. Scans run one at a time on
 * [worker] (OCR engines are single threaded objects); model downloads run on [net].
 */
object ScanEngine {

    fun interface Listener {
        fun onChanged()
    }

    private const val CREATOR = "Shunno Scan https://github.com/asanaim/ShunnoScan"

    // Application context only (set in init), so holding it statically does not leak an Activity.
    @SuppressLint("StaticFieldLeak")
    private lateinit var app: Context
    private lateinit var store: DocStore
    @SuppressLint("StaticFieldLeak")
    private lateinit var models: ModelStore
    private lateinit var ocr: Ocr
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "scan").apply { priority = Thread.NORM_PRIORITY - 1 } }
    private val net = Executors.newSingleThreadExecutor { Thread(it, "models") }
    private val main = Handler(Looper.getMainLooper())
    private val listeners = LinkedHashSet<Listener>()
    private val font: ByteArray by lazy { app.assets.open("glyphless.ttf").use { it.readBytes() } }

    val docs = ArrayList<DocRecord>()
    var loaded = false
        private set

    var selected = OcrScript.BANG_ENG
    var stitchId = false
    var redactPii = false
    val installed = LinkedHashSet<OcrScript>()
    var downloading: OcrScript? = null
        private set
    var downloadPercent = 0
        private set

    /** One shot messages for the visible screen (toast). */
    var onMessage: ((String) -> Unit)? = null

    fun init(context: Context) {
        app = context.applicationContext
        store = DocStore(app)
        models = ModelStore(app)
        ocr = Ocr(models)
        worker.execute {
            runCatching { models.ensureBundled() }
            val saved = runCatching { store.all() }.getOrDefault(emptyList())
            val have = OcrScript.entries.filter { models.isInstalled(it) }
            main.post {
                docs.addAll(saved)
                installed.addAll(have)
                loaded = true
                changed()
            }
        }
    }

    fun addListener(l: Listener) {
        listeners.add(l)
    }

    fun removeListener(l: Listener) {
        listeners.remove(l)
    }

    private fun changed() = listeners.toList().forEach { it.onChanged() }

    private fun message(text: String) = onMessage?.invoke(text)

    /** Releases the warm Tesseract instance; called when the app is backgrounded under memory pressure. */
    fun trimMemory() = worker.execute { runCatching { ocr.releaseTesseract() } }

    // Scanning

    fun submit(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val id = System.currentTimeMillis()
        val script = selected
        val stitch = stitchId && uris.size >= 2
        val redact = redactPii
        val date = SimpleDateFormat("MMM dd, yyyy • hh:mm a", Locale.getDefault()).format(Date(id))
        val pages = if (stitch) uris.size - 1 else uris.size
        val placeholder = DocRecord(
            id = id, title = "ShunnoScan_${id % 10000}.pdf", pdfUri = null, pageCount = pages, date = date,
            scriptLabel = script.label, ocrText = "", isRedacted = redact, isIdStitch = stitch,
            progress = "Waiting…",
        )
        docs.add(0, placeholder)
        changed()
        worker.execute {
            val result = try {
                process(placeholder, uris, script, stitch, redact)
            } catch (e: OutOfMemoryError) {
                null.also { main.post { message("Not enough memory for this scan. Try fewer pages.") } }
            } catch (e: Throwable) {
                // Throwable, not Exception: a LinkageError or other Error from a native library must
                // fail this scan, not kill the worker thread and the whole app.
                null.also { main.post { message("Scan failed: ${e.message ?: e.javaClass.simpleName}") } }
            } finally {
                // Gallery imports hold a persistable read grant only while queued (see MainActivity).
                for (u in uris) {
                    runCatching { app.contentResolver.releasePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                }
            }
            main.post {
                val i = docs.indexOfFirst { it.id == id }
                if (result == null) {
                    if (i >= 0) docs.removeAt(i)
                } else if (i >= 0) {
                    docs[i] = result
                }
                changed()
            }
        }
    }

    private fun progress(id: Long, text: String) = main.post {
        val i = docs.indexOfFirst { it.id == id }
        if (i >= 0) {
            docs[i] = docs[i].copy(progress = text)
            changed()
        }
    }

    /** Runs on [worker]. Decodes, recognises, redacts and writes one page at a time. */
    private fun process(doc: DocRecord, uris: List<Uri>, script: OcrScript, stitch: Boolean, redact: Boolean): DocRecord {
        val cr = app.contentResolver
        val dir = File(File(app.filesDir, PdfProvider.ROOT_PDFS), doc.id.toString()).apply { mkdirs() }
        val part = File(dir, "scan.pdf.part")
        val texts = ArrayList<String>()
        val words = ArrayList<List<OcrWord>>()
        var skipped = 0
        val total = doc.pageCount
        val base: String
        try {
            SearchablePdf(FileOutputStream(part), font).use { pdf ->
                var i = 0
                while (i < uris.size) {
                    val bitmap: Bitmap? = if (stitch && i == 0) {
                        i = 2
                        stitchFirstTwo(cr, uris)
                    } else {
                        Images.decode(cr, uris[i++])
                    }
                    if (bitmap == null) {
                        skipped++
                        continue
                    }
                    progress(doc.id, "Reading page ${pdf.pageCount + 1} of $total…")
                    try {
                        val page = ocr.recognize(bitmap, script)
                        var pageWords = page.words
                        var text = page.text.trim()
                        if (redact) {
                            val hits = Pii.sensitiveWords(pageWords)
                            Images.blackOut(bitmap, hits.map { pageWords[it].box })
                            pageWords = pageWords.filterIndexed { k, _ -> k !in hits }
                            text = Pii.redactText(text)
                        }
                        pdf.addPage(Images.jpeg(bitmap), bitmap.width, bitmap.height, pageWords)
                        words.add(pageWords)
                        texts.add(text)
                    } finally {
                        bitmap.recycle()
                    }
                }
                if (pdf.pageCount == 0) throw IOException("no readable images")
                base = Naming.baseName(texts.firstOrNull(), doc.id)
                pdf.finish(base, CREATOR)
            }
        } catch (e: Throwable) {
            part.delete()
            dir.delete()
            throw e
        }
        val name = "$base.pdf"
        val pdfFile = File(dir, name)
        if (!part.renameTo(pdfFile)) throw IOException("could not save PDF")

        val combined = texts.mapIndexedNotNull { k, t ->
            if (t.isEmpty()) null else if (texts.size == 1) t else "--- Page ${k + 1} ---\n$t"
        }.joinToString("\n\n")
        val csv = Layout.toCsv(words)

        progress(doc.id, "Saving…")
        val savedPdf = Exports.toDownloads(app, name, "application/pdf") { out -> pdfFile.inputStream().use { it.copyTo(out) } }
        if (combined.isNotBlank()) {
            Exports.toDownloads(app, "$base.txt", "text/plain") { it.write(combined.toByteArray(Charsets.UTF_8)) }
        }
        if (csv.isNotBlank()) {
            Exports.toDownloads(app, "${base}_table.csv", "text/csv") { it.write(csv.toByteArray(Charsets.UTF_8)) }
        }

        val result = doc.copy(
            title = name,
            pdfUri = PdfProvider.uriFor(app.packageName, "${doc.id}/$name"),
            pageCount = texts.size,
            ocrText = combined,
            csvTable = csv,
            phone = Pii.firstPhone(combined),
            email = Pii.firstEmail(combined),
            isSearchable = combined.isNotBlank(),
            progress = null,
        )
        store.upsert(result)
        main.post {
            val note = if (skipped > 0) " ($skipped image(s) could not be read)" else ""
            message(if (savedPdf) "Saved $name to Downloads/ShunnoScan$note" else "Saved $name in Shunno Scan$note")
        }
        return result
    }

    private fun stitchFirstTwo(cr: android.content.ContentResolver, uris: List<Uri>): Bitmap? {
        val front = Images.decode(cr, uris[0]) ?: return Images.decode(cr, uris[1])
        val back = Images.decode(cr, uris[1]) ?: return front
        return try {
            Images.stitchOnA4(front, back)
        } finally {
            front.recycle()
            back.recycle()
        }
    }

    // Language models

    fun download(script: OcrScript) {
        if (downloading != null || script.isBuiltIn) return
        downloading = script
        downloadPercent = 0
        changed()
        net.execute {
            val ok = runCatching {
                models.download(script) { pct -> main.post { downloadPercent = pct; changed() } }
            }.isSuccess
            main.post {
                downloading = null
                if (ok) {
                    installed.add(script)
                    selected = script
                    message("${script.label} downloaded for offline use")
                } else {
                    message("Download failed. Check the internet connection and try again.")
                }
                changed()
            }
        }
    }

    fun remove(script: OcrScript) {
        if (script.isBuiltIn) return
        installed.remove(script)
        if (selected == script) selected = OcrScript.BANG_ENG
        changed()
        // On the worker so a running scan that uses this model finishes first.
        worker.execute {
            runCatching { ocr.releaseTesseract() }
            models.delete(script)
            main.post { message("${script.label} removed") }
        }
    }
}
