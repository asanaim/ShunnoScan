package com.shunnoscan.app.core

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.OutputStream
import java.util.Calendar
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

/**
 * Streaming writer for searchable ("sandwich") PDFs: each page is a JPEG image embedded as is
 * (DCTDecode, no re-encoding) with an invisible text layer (text render mode 3) on top.
 *
 * The text layer uses a glyphless TrueType font through a Type0 / Identity-H font whose CIDs are
 * UTF-16 code units, with a ToUnicode CMap that maps every CID to itself. Search and copy
 * therefore return the exact OCR Unicode for any script (Bangla conjuncts included) without
 * embedding real glyphs. This is the technique Tesseract's own PDF renderer uses.
 *
 * Pages are written as they are added, so memory use is one page regardless of document length.
 */
class SearchablePdf(output: OutputStream, private val glyphlessFont: ByteArray) : Closeable {

    private val out = Counting(BufferedOutputStream(output, 64 * 1024))
    private val offsets = HashMap<Int, Long>()
    private val pageIds = ArrayList<Int>()
    private var nextId = FIRST_PAGE_ID
    private var finished = false

    init {
        out.ascii("%PDF-1.4\n")
        out.write(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))
        writeFont()
    }

    val pageCount: Int get() = pageIds.size

    /**
     * Adds one page. [jpeg] is a baseline RGB JPEG of [widthPx] x [heightPx] pixels; [words] are in
     * the same pixel space. The page is sized so its long edge is 842 pt (A4 height).
     */
    fun addPage(jpeg: ByteArray, widthPx: Int, heightPx: Int, words: List<OcrWord>) {
        check(!finished) { "PDF already finished" }
        require(widthPx > 0 && heightPx > 0) { "empty page" }
        val scale = PAGE_LONG_EDGE_PT / maxOf(widthPx, heightPx)
        val wPt = widthPx * scale
        val hPt = heightPx * scale
        val pageId = nextId++
        val contentId = nextId++
        val imageId = nextId++

        writeStream(
            imageId,
            "/Type /XObject /Subtype /Image /Width $widthPx /Height $heightPx " +
                "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode",
            jpeg,
        )
        writeStream(contentId, "/Filter /FlateDecode", deflate(contentStream(wPt, hPt, scale, words).toByteArray(Charsets.ISO_8859_1)))
        writeObject(
            pageId,
            "<< /Type /Page /Parent $PAGES_ID 0 R /MediaBox [0 0 ${num(wPt)} ${num(hPt)}] " +
                "/Resources << /XObject << /Im0 $imageId 0 R >> /Font << /F1 $TYPE0_ID 0 R >> >> " +
                "/Contents $contentId 0 R >>",
        )
        pageIds.add(pageId)
    }

    /** Writes the page tree, document info and cross reference table. Does not close the stream. */
    fun finish(title: String, creator: String, now: Calendar = Calendar.getInstance()) {
        check(!finished) { "PDF already finished" }
        check(pageIds.isNotEmpty()) { "PDF needs at least one page" }
        finished = true
        writeObject(PAGES_ID, "<< /Type /Pages /Kids [${pageIds.joinToString(" ") { "$it 0 R" }}] /Count ${pageIds.size} >>")
        writeObject(CATALOG_ID, "<< /Type /Catalog /Pages $PAGES_ID 0 R >>")
        writeObject(
            INFO_ID,
            "<< /Title ${textString(title)} /Creator ${textString(creator)} /Producer ${textString(creator)} " +
                "/CreationDate (${pdfDate(now)}) >>",
        )
        val xref = out.count
        val size = nextId
        out.ascii("xref\n0 $size\n0000000000 65535 f \n")
        for (id in 1 until size) {
            val off = offsets[id] ?: error("object $id was never written")
            out.ascii(off.toString().padStart(10, '0') + " 00000 n \n")
        }
        out.ascii("trailer\n<< /Size $size /Root $CATALOG_ID 0 R /Info $INFO_ID 0 R >>\nstartxref\n$xref\n%%EOF\n")
        out.flush()
    }

    override fun close() {
        out.close()
    }

    private fun contentStream(wPt: Float, hPt: Float, scale: Float, words: List<OcrWord>): String {
        val sb = StringBuilder(64 + words.size * 64)
        sb.append("q ").append(num(wPt)).append(" 0 0 ").append(num(hPt)).append(" 0 0 cm /Im0 Do Q\n")
        if (words.isEmpty()) return sb.toString()
        sb.append("BT 3 Tr\n")
        for (w in words) {
            val text = w.text.filter { it >= ' ' }.trim()
            if (text.isEmpty() || w.box.width <= 0 || w.box.height <= 0) continue
            val fontSize = w.box.height * scale
            if (fontSize < 0.5f) continue
            val natural = text.length * fontSize * (GLYPH_WIDTH / 1000f)
            val tz = (100f * w.box.width * scale / natural).coerceIn(1f, 10_000f)
            val x = w.box.left * scale
            // Baseline at 20% of the box height so the 0.8 em ascent and 0.2 em descent span the box.
            val y = hPt - w.box.bottom * scale + fontSize * 0.2f
            sb.append("/F1 ").append(num(fontSize)).append(" Tf ")
                .append(num(tz)).append(" Tz 1 0 0 1 ").append(num(x)).append(' ').append(num(y)).append(" Tm <")
            for (c in text) hex4(sb, c.code)
            // Trailing space so copied text keeps word boundaries.
            hex4(sb, 0x20)
            sb.append("> Tj\n")
        }
        sb.append("ET\n")
        return sb.toString()
    }

    private fun writeFont() {
        writeObject(
            TYPE0_ID,
            "<< /Type /Font /Subtype /Type0 /BaseFont /GlyphLessFont /Encoding /Identity-H " +
                "/DescendantFonts [$CIDFONT_ID 0 R] /ToUnicode $TOUNICODE_ID 0 R >>",
        )
        writeObject(
            CIDFONT_ID,
            "<< /Type /Font /Subtype /CIDFontType2 /BaseFont /GlyphLessFont " +
                "/CIDSystemInfo << /Registry (Adobe) /Ordering (Identity) /Supplement 0 >> " +
                "/FontDescriptor $DESCRIPTOR_ID 0 R /DW $GLYPH_WIDTH /CIDToGIDMap $CIDTOGID_ID 0 R >>",
        )
        writeObject(
            DESCRIPTOR_ID,
            "<< /Type /FontDescriptor /FontName /GlyphLessFont /Flags 5 /FontBBox [0 -200 $GLYPH_WIDTH 800] " +
                "/ItalicAngle 0 /Ascent 800 /Descent -200 /CapHeight 800 /StemV 80 /FontFile2 $FONTFILE_ID 0 R >>",
        )
        writeStream(FONTFILE_ID, "/Length1 ${glyphlessFont.size}", glyphlessFont)
        // Every CID maps to glyph 1 (an empty glyph with advance 500).
        val map = ByteArray(65536 * 2) { i -> if (i % 2 == 1) 1 else 0 }
        writeStream(CIDTOGID_ID, "/Filter /FlateDecode", deflate(map))
        writeStream(TOUNICODE_ID, "/Filter /FlateDecode", deflate(toUnicodeCMap().toByteArray(Charsets.ISO_8859_1)))
    }

    private fun toUnicodeCMap(): String {
        val sb = StringBuilder()
        sb.append("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n")
            .append("/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n")
            .append("/CMapName /Adobe-Identity-UCS def\n/CMapType 2 def\n")
            .append("1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n")
        // Identity mapping, one range per high byte (a bfrange may only vary in its last byte).
        for (block in 0 until 256 step 100) {
            val end = minOf(block + 100, 256)
            sb.append(end - block).append(" beginbfrange\n")
            for (hi in block until end) {
                val h = "%02X".format(hi)
                sb.append('<').append(h).append("00> <").append(h).append("FF> <").append(h).append("00>\n")
            }
            sb.append("endbfrange\n")
        }
        sb.append("endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n")
        return sb.toString()
    }

    private fun writeObject(id: Int, body: String) {
        offsets[id] = out.count
        out.ascii("$id 0 obj\n$body\nendobj\n")
    }

    private fun writeStream(id: Int, dict: String, data: ByteArray) {
        offsets[id] = out.count
        out.ascii("$id 0 obj\n<< $dict /Length ${data.size} >>\nstream\n")
        out.write(data)
        out.ascii("\nendstream\nendobj\n")
    }

    private class Counting(private val target: OutputStream) : OutputStream() {
        var count = 0L
            private set

        override fun write(b: Int) {
            target.write(b)
            count++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            target.write(b, off, len)
            count += len
        }

        fun ascii(s: String) = write(s.toByteArray(Charsets.ISO_8859_1))

        override fun flush() = target.flush()

        override fun close() = target.close()
    }

    companion object {
        private const val CATALOG_ID = 1
        private const val PAGES_ID = 2
        private const val TYPE0_ID = 3
        private const val CIDFONT_ID = 4
        private const val DESCRIPTOR_ID = 5
        private const val FONTFILE_ID = 6
        private const val CIDTOGID_ID = 7
        private const val TOUNICODE_ID = 8
        private const val INFO_ID = 9
        private const val FIRST_PAGE_ID = 10
        private const val GLYPH_WIDTH = 500
        const val PAGE_LONG_EDGE_PT = 842f

        private const val HEX = "0123456789ABCDEF"

        private fun hex4(sb: StringBuilder, v: Int) {
            sb.append(HEX[(v shr 12) and 15]).append(HEX[(v shr 8) and 15]).append(HEX[(v shr 4) and 15]).append(HEX[v and 15])
        }

        /** Locale independent decimal with at most 2 fraction digits. */
        internal fun num(v: Float): String {
            val scaled = Math.round(v * 100.0)
            val neg = scaled < 0
            val a = kotlin.math.abs(scaled)
            val whole = a / 100
            val frac = (a % 100).toInt()
            val sb = StringBuilder()
            if (neg && a != 0L) sb.append('-')
            sb.append(whole)
            if (frac != 0) {
                sb.append('.').append(frac / 10)
                if (frac % 10 != 0) sb.append(frac % 10)
            }
            return sb.toString()
        }

        /** PDF text string as UTF-16BE hex with byte order mark (safe for any script). */
        internal fun textString(s: String): String {
            val sb = StringBuilder(6 + s.length * 4).append("<FEFF")
            for (c in s) hex4(sb, c.code)
            return sb.append('>').toString()
        }

        private fun pdfDate(c: Calendar): String {
            fun two(v: Int) = v.toString().padStart(2, '0')
            return "D:" + c.get(Calendar.YEAR) + two(c.get(Calendar.MONTH) + 1) + two(c.get(Calendar.DAY_OF_MONTH)) +
                two(c.get(Calendar.HOUR_OF_DAY)) + two(c.get(Calendar.MINUTE)) + two(c.get(Calendar.SECOND))
        }

        private fun deflate(data: ByteArray): ByteArray {
            val bos = ByteArrayOutputStream(maxOf(64, data.size / 4))
            val deflater = Deflater(Deflater.BEST_COMPRESSION)
            try {
                DeflaterOutputStream(bos, deflater).use { it.write(data) }
            } finally {
                deflater.end()
            }
            return bos.toByteArray()
        }
    }
}
