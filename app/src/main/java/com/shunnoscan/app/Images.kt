package com.shunnoscan.app

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.shunnoscan.app.core.Box
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Bitmap decode, compositing and encoding for the scan pipeline. */
object Images {

    /** Long edge cap for decoded pages: A4 at 300 dpi; bounds memory per page (bitmap, Tesseract copy, JPEG). */
    const val MAX_EDGE = 2480

    /** Stitched ID page width: A4 at 300 dpi. */
    private const val A4_WIDTH = 2480

    const val JPEG_QUALITY = 80

    /** Decodes [uri] as a mutable sRGB ARGB_8888 bitmap, upright (EXIF applied), long edge <= [MAX_EDGE]. */
    fun decode(cr: ContentResolver, uri: Uri): Bitmap? = runCatching {
        val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(cr, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                d.isMutableRequired = true
                d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                val w = info.size.width
                val h = info.size.height
                val s = MAX_EDGE.toFloat() / max(w, h)
                if (s < 1f) d.setTargetSize(max(1, (w * s).roundToInt()), max(1, (h * s).roundToInt()))
            }
        } else {
            decodeLegacy(cr, uri)
        }
        if (bmp != null && (bmp.config != Bitmap.Config.ARGB_8888 || !bmp.isMutable)) {
            bmp.copy(Bitmap.Config.ARGB_8888, true).also { bmp.recycle() }
        } else {
            bmp
        }
    }.getOrNull()

    private fun decodeLegacy(cr: ContentResolver, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val rotation = cr.openInputStream(uri)?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
        val s = min(1f, MAX_EDGE.toFloat() / max(bmp.width, bmp.height))
        if (rotation != 0f || s < 1f) {
            val m = Matrix().apply {
                postScale(s, s)
                postRotate(rotation)
            }
            val t = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (t !== bmp) bmp.recycle()
            bmp = t
        }
        return bmp
    }

    /** Centres [front] over [back] on a white A4 portrait page (ID card 2-in-1). */
    fun stitchOnA4(front: Bitmap, back: Bitmap): Bitmap {
        val width = max(front.width, back.width).coerceIn(1600, A4_WIDTH)
        val height = (width * 1.414f).toInt()
        val page = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(page)
        canvas.drawColor(Color.WHITE)
        val pad = (width * 0.06f).toInt()
        val slotW = width - pad * 2
        val slotH = (height - pad * 3) / 2
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        fun draw(b: Bitmap, top: Int) {
            val s = min(slotW.toFloat() / b.width, slotH.toFloat() / b.height)
            val w = (b.width * s).toInt()
            val h = (b.height * s).toInt()
            val l = (width - w) / 2
            val t = top + (slotH - h) / 2
            canvas.drawBitmap(b, null, Rect(l, t, l + w, t + h), paint)
        }
        draw(front, pad)
        draw(back, pad * 2 + slotH)
        return page
    }

    /** Paints solid black bars into the pixels, so the redacted content is gone from the image. */
    fun blackOut(bitmap: Bitmap, boxes: List<Box>) {
        if (boxes.isEmpty()) return
        val canvas = Canvas(bitmap)
        val paint = Paint().apply { color = Color.BLACK }
        for (b in boxes) {
            val padX = (b.height * 0.15f).toInt()
            val padY = (b.height * 0.12f).toInt()
            canvas.drawRect(Rect(b.left - padX, b.top - padY, b.right + padX, b.bottom + padY), paint)
        }
    }

    fun jpeg(bitmap: Bitmap): ByteArray {
        val bos = ByteArrayOutputStream(bitmap.width * bitmap.height / 6)
        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, bos)
        return bos.toByteArray()
    }
}
