package com.shunnoscan.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Calendar
import java.util.concurrent.TimeUnit
import java.util.zip.Inflater
import javax.imageio.ImageIO

class SearchablePdfTest {

    private val font = File("src/main/assets/glyphless.ttf").readBytes()

    private fun jpeg(w: Int, h: Int): ByteArray {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.color = Color.WHITE
        g.fillRect(0, 0, w, h)
        g.color = Color.BLACK
        g.fillRect(40, 40, 200, 30)
        g.dispose()
        return ByteArrayOutputStream().also { ImageIO.write(img, "jpg", it) }.toByteArray()
    }

    private val words = listOf(
        OcrWord("বাংলাদেশ", Box(40, 40, 240, 70)),
        OcrWord("Krishi", Box(260, 40, 360, 70)),
        OcrWord("Bank", Box(370, 40, 440, 70)),
        OcrWord("中文", Box(40, 100, 120, 130)),
    )

    private fun build(pages: Int = 2): ByteArray {
        val bos = ByteArrayOutputStream()
        SearchablePdf(bos, font).use { pdf ->
            repeat(pages) { pdf.addPage(jpeg(600, 800), 600, 800, words) }
            pdf.finish("বাংলা Title", "Shunno Scan", Calendar.getInstance())
        }
        return bos.toByteArray()
    }

    @Test
    fun xrefOffsetsPointAtObjects() {
        val bytes = build()
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue(text.startsWith("%PDF-1.4\n"))
        assertTrue(text.endsWith("%%EOF\n"))
        val startxref = Regex("startxref\n(\\d+)\n").find(text)!!.groupValues[1].toInt()
        assertTrue(text.startsWith("xref\n", startxref))
        val header = Regex("xref\n0 (\\d+)\n").find(text, startxref)!!
        val size = header.groupValues[1].toInt()
        val entries = text.substring(header.range.last + 1).lines().take(size)
        assertEquals("0000000000 65535 f ", entries[0])
        for (id in 1 until size) {
            val off = entries[id].substring(0, 10).toInt()
            assertTrue("object $id", text.startsWith("$id 0 obj\n", off))
        }
        // 9 fixed objects + 3 per page
        assertEquals(10 + 2 * 3, size)
    }

    @Test
    fun imageIsEmbeddedAsJpegAndTextIsInvisibleUtf16() {
        val bytes = build(1)
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue(text.contains("/Filter /DCTDecode"))
        assertTrue(text.contains("/MediaBox [0 0 631.5 842]"))
        // Decompress the page content stream (object 11) and check the text operators.
        val m = Regex("11 0 obj\n<< /Filter /FlateDecode /Length (\\d+) >>\nstream\n").find(text)!!
        val len = m.groupValues[1].toInt()
        val start = m.range.last + 1
        val inflater = Inflater().apply { setInput(bytes, start, len) }
        val out = ByteArray(64 * 1024)
        val n = inflater.inflate(out)
        inflater.end()
        val content = String(out, 0, n, Charsets.ISO_8859_1)
        assertTrue(content.contains("BT 3 Tr"))
        // "Bank " as UTF-16BE code units
        assertTrue(content.contains("<00420061006E006B0020> Tj"))
        // Bangla code units are carried unchanged (ব = U+09AC)
        assertTrue(content.contains("<09AC"))
    }

    @Test
    fun numbersAreLocaleIndependent() {
        assertEquals("0", SearchablePdf.num(0f))
        assertEquals("1.5", SearchablePdf.num(1.5f))
        assertEquals("-2.25", SearchablePdf.num(-2.25f))
        assertEquals("842", SearchablePdf.num(842f))
        assertEquals("0.01", SearchablePdf.num(0.006f))
    }

    @Test
    fun finishRequiresPages() {
        val pdf = SearchablePdf(ByteArrayOutputStream(), font)
        val failure = runCatching { pdf.finish("x", "y") }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
    }

    /** Runs only where poppler (pdftotext) and qpdf are installed. */
    @Test
    fun externalToolsAcceptTheFileAndExtractUnicode() {
        assumeTrue(onPath("pdftotext") && onPath("qpdf"))
        val file = File.createTempFile("shunno", ".pdf").apply { deleteOnExit() }
        file.writeBytes(build())
        val check = run("qpdf", "--check", file.path)
        assertTrue(check.second, check.first == 0)
        val extracted = run("pdftotext", "-enc", "UTF-8", file.path, "-")
        assertEquals(0, extracted.first)
        assertTrue(extracted.second, extracted.second.contains("বাংলাদেশ Krishi Bank"))
        assertTrue(extracted.second, extracted.second.contains("中文"))
    }

    private fun onPath(tool: String) = System.getenv("PATH").orEmpty().split(File.pathSeparator).any { File(it, tool).canExecute() }

    private fun run(vararg cmd: String): Pair<Int, String> {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        p.waitFor(60, TimeUnit.SECONDS)
        return p.exitValue() to out
    }
}
