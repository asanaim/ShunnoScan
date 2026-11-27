package com.shunnoscan.app

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import com.shunnoscan.app.core.Box
import com.shunnoscan.app.core.OcrScript
import com.shunnoscan.app.core.OcrWord
import com.shunnoscan.app.core.PageText
import java.io.Closeable
import java.util.concurrent.TimeUnit

/**
 * OCR engines. Not thread safe: [ScanEngine] calls it from its single worker thread only.
 * English uses ML Kit through Play services; if that is unavailable (no Play services, model not
 * yet downloaded) it falls back to the bundled Tesseract English model, so it always works offline.
 * The Tesseract instance stays initialised between pages and documents of the same language.
 */
class Ocr(private val models: ModelStore) : Closeable {

    private var latin: com.google.mlkit.vision.text.TextRecognizer? = null
    private var tess: TessBaseAPI? = null
    private var tessLang: String? = null

    fun recognize(bitmap: Bitmap, script: OcrScript): PageText {
        if (script == OcrScript.LATIN) {
            runCatching { return mlKit(bitmap) }
        }
        return tesseract(bitmap, script.tessCode)
    }

    private fun mlKit(bitmap: Bitmap): PageText {
        val client = latin ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).also { latin = it }
        val result = Tasks.await(client.process(InputImage.fromBitmap(bitmap, 0)), 90, TimeUnit.SECONDS)
        val words = ArrayList<OcrWord>()
        for (block in result.textBlocks) for (line in block.lines) for (el in line.elements) {
            val r = el.boundingBox ?: continue
            if (el.text.isNotBlank()) words.add(OcrWord(el.text, r.toBox()))
        }
        return PageText(words, result.text)
    }

    private fun tesseract(bitmap: Bitmap, lang: String): PageText {
        val api = tessFor(lang) ?: return PageText.EMPTY
        try {
            api.setImage(bitmap)
            val text = api.utF8Text?.trim().orEmpty()
            val words = ArrayList<OcrWord>()
            val it = api.resultIterator
            if (it != null) {
                try {
                    it.begin()
                    do {
                        val w = it.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                        val r = it.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                        if (!w.isNullOrBlank() && r != null) words.add(OcrWord(w, r.toBox()))
                    } while (it.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
                } finally {
                    it.delete()
                }
            }
            return PageText(words, text)
        } finally {
            api.clear()
        }
    }

    private fun tessFor(lang: String): TessBaseAPI? {
        if (tessLang == lang) tess?.let { return it }
        tess?.recycle()
        tess = null
        tessLang = null
        models.ensureBundled()
        val api = TessBaseAPI()
        return if (api.init(models.dataPath, lang, TessBaseAPI.OEM_LSTM_ONLY)) {
            tess = api
            tessLang = lang
            api
        } else {
            api.recycle()
            null
        }
    }

    /** Frees the Tesseract instance and its loaded model when the queue is idle. */
    fun releaseTesseract() {
        tess?.recycle()
        tess = null
        tessLang = null
    }

    override fun close() {
        latin?.close()
        latin = null
        releaseTesseract()
    }

    private fun Rect.toBox() = Box(left, top, right, bottom)
}
