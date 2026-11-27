package com.shunnoscan.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PiiTest {

    private fun masked(s: String) = Pii.redactText(s)

    @Test
    fun emailIsRedacted() {
        assertEquals("Mail: [REDACTED] now", masked("Mail: naim.s@example.co.bd now"))
    }

    @Test
    fun compactPhoneAndNidAreRedacted() {
        assertEquals("Call [REDACTED]", masked("Call 01712345678"))
        assertEquals("Call [REDACTED]", masked("Call +8801712-345678"))
        assertEquals("NID [REDACTED]", masked("NID 19901234567890123")) // 17 digits
        assertEquals("NID [REDACTED]", masked("NID 1234567890")) // 10 digits
    }

    @Test
    fun bengaliDigitsAreRedacted() {
        assertEquals("ফোন [REDACTED]", masked("ফোন ০১৭১২৩৪৫৬৭৮"))
    }

    @Test
    fun spacedPhoneAndCardAreRedacted() {
        assertEquals("Tel [REDACTED]", masked("Tel +880 1712 345678"))
        assertEquals("Tel [REDACTED]", masked("Tel 017 1234 5678"))
        assertEquals("Card [REDACTED] exp", masked("Card 4111 1111 1111 1111 exp"))
    }

    @Test
    fun ordinaryFiguresStayReadable() {
        assertEquals("Qty 12 1500 30000", masked("Qty 12 1500 30000"))
        assertEquals("Total 1,500.00 Tk", masked("Total 1,500.00 Tk"))
        assertEquals("Year 2026 page 12", masked("Year 2026 page 12"))
        assertEquals("Ref 1234567", masked("Ref 1234567")) // 7 digits
    }

    @Test
    fun knownFalsePositiveDateWithHyphensIsRedacted() {
        // Documented limitation: 8+ hyphen joined digits look like an identifier.
        assertEquals("Date [REDACTED]", masked("Date 12-05-2026"))
    }

    @Test
    fun wordsSplitAcrossOcrTokensAreFound() {
        val words = listOf(
            OcrWord("Card", Box(0, 0, 60, 20)),
            OcrWord("4111", Box(70, 0, 120, 20)),
            OcrWord("1111", Box(130, 0, 180, 20)),
            OcrWord("1111", Box(190, 0, 240, 20)),
            OcrWord("1111", Box(250, 0, 300, 20)),
            OcrWord("Valid", Box(0, 40, 60, 60)),
        )
        assertEquals(setOf(1, 2, 3, 4), Pii.sensitiveWords(words))
    }

    @Test
    fun contactExtraction() {
        val text = "Syed Naim\nPhone: 01712-345678\nnaim@example.com"
        assertEquals("01712-345678", Pii.firstPhone(text))
        assertEquals("naim@example.com", Pii.firstEmail(text))
        assertNull(Pii.firstPhone("No numbers here 2026"))
    }

    @Test
    fun spansDoNotOverlap() {
        val spans = Pii.spans("+880 1712 345678 and +8801712345678")
        for (i in 1 until spans.size) assertTrue(spans[i].start >= spans[i - 1].end)
        assertFalse(spans.isEmpty())
    }
}
