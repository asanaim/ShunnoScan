package com.shunnoscan.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

class LayoutNamingTest {

    private fun w(t: String, l: Int, top: Int, r: Int, h: Int = 20) = OcrWord(t, Box(l, top, r, top + h))

    @Test
    fun rowsAndCellsFromGaps() {
        val words = listOf(
            w("Item", 0, 0, 40), w("Unit", 45, 2, 80), w("Price", 200, 1, 250),
            w("Tea,", 0, 40, 40), w("green", 45, 41, 90), w("120", 200, 39, 230),
        )
        assertEquals("Item Unit,Price\n\"Tea, green\",120", Layout.toCsv(listOf(words)))
    }

    @Test
    fun multiPageCsvHasMarkersAndSkipsEmptyPages() {
        val page = listOf(w("A", 0, 0, 10))
        assertEquals("--- Page 1 ---\nA\n--- Page 3 ---\nA", Layout.toCsv(listOf(page, emptyList(), page)))
    }

    @Test
    fun csvEscaping() {
        assertEquals("plain", Layout.escapeCsv("plain"))
        assertEquals("\"say \"\"hi\"\"\"", Layout.escapeCsv("say \"hi\""))
        assertEquals("\"a\nb\"", Layout.escapeCsv("a\nb"))
    }

    @Test
    fun rowsAreSortedLeftToRight() {
        val words = listOf(w("b", 100, 0, 120), w("a", 0, 3, 20))
        assertEquals(listOf(listOf(1, 0)), Layout.rows(words))
    }

    @Test
    fun banglaTitleKeepsVowelSignsAndHasanta() {
        assertEquals("বাংলাদেশ_কৃষি_ব্যাংক_9445", Naming.baseName("বাংলাদেশ কৃষি ব্যাংক\nশাখা", 1_700_000_009_445))
    }

    @Test
    fun englishTitleSkipsShortAndNumericLines() {
        assertEquals("Electricity_Bill_1042", Naming.baseName("12\n2026\nElectricity Bill\nAccount", 99_991_042))
    }

    @Test
    fun unsafeCharactersAndFallback() {
        assertEquals("a_b_c_1", Naming.baseName("a/b\\c", 10_001))
        assertEquals("ShunnoScan_12345", Naming.baseName("", 912_345))
        assertEquals("ShunnoScan_12345", Naming.baseName(null, 912_345))
    }

    @Test
    fun titleIsCappedAt32Characters() {
        val name = Naming.baseName("A".repeat(40), 7)
        assertEquals("A".repeat(32) + "_7", name)
    }

    @Test
    fun userNamesKeepLanguageAndSpacesButNotPathCharacters() {
        assertEquals("জমির দলিল ২০২৬", Naming.userBaseName("  জমির   দলিল ২০২৬.pdf "))
        assertEquals("Invoice_ March_2026", Naming.userBaseName("Invoice/ March:2026"))
        assertEquals("a_b", Naming.userBaseName("a\u0000\nb"))
        assertEquals("x", Naming.userBaseName("..x.."))
        assertEquals(null, Naming.userBaseName("   "))
        assertEquals(null, Naming.userBaseName(".pdf"))
        assertEquals(null, Naming.userBaseName("..."))
        assertEquals(null, Naming.userBaseName(" ../ "))
        assertEquals("২", Naming.userBaseName("২"))
        assertEquals(80, Naming.userBaseName("ক".repeat(200))!!.length)
    }
}
