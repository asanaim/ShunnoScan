package com.shunnoscan.app.core

import kotlin.math.abs

/** Spatial grouping of OCR words into rows and cells (table to CSV, line based redaction). */
object Layout {

    /**
     * Groups words into horizontal rows by vertical centroid. A word joins the most recent row whose
     * mean centre is within 0.6 x the word height (at least 12 px). Rows are top to bottom and
     * each row holds word indices sorted left to right.
     */
    fun rows(words: List<OcrWord>): List<List<Int>> {
        val order = words.indices.sortedBy { words[it].box.centerY }
        val rows = ArrayList<MutableList<Int>>()
        val sums = ArrayList<Long>()
        for (i in order) {
            val w = words[i]
            val tolerance = (w.box.height * 0.6f).toInt().coerceAtLeast(12)
            var target = -1
            for (r in rows.indices.reversed()) {
                val mean = (sums[r] / rows[r].size).toInt()
                if (abs(w.box.centerY - mean) <= tolerance) {
                    target = r
                    break
                }
            }
            if (target == -1) {
                rows.add(mutableListOf(i))
                sums.add(w.box.centerY.toLong())
            } else {
                rows[target].add(i)
                sums[target] = sums[target] + w.box.centerY
            }
        }
        return rows.map { row -> row.sortedBy { words[it].box.left } }
    }

    /**
     * Rebuilds printed tables as RFC 4180 CSV. Within a row, a horizontal gap larger than
     * 1.3 x the word height (at least 24 px) starts a new cell. Multi page input gets a
     * "--- Page n ---" marker line before each page that has words.
     */
    fun toCsv(pages: List<List<OcrWord>>): String {
        val sb = StringBuilder()
        pages.forEachIndexed { pageIndex, words ->
            if (words.isEmpty()) return@forEachIndexed
            if (pages.size > 1) sb.append("--- Page ").append(pageIndex + 1).append(" ---\n")
            for (row in rows(words)) {
                val cells = ArrayList<String>()
                val cell = StringBuilder()
                var lastRight = Int.MIN_VALUE
                for (i in row) {
                    val w = words[i]
                    val threshold = (w.box.height * 1.3f).toInt().coerceAtLeast(24)
                    if (lastRight != Int.MIN_VALUE && w.box.left - lastRight > threshold) {
                        cells.add(escapeCsv(cell.toString().trim()))
                        cell.setLength(0)
                    } else if (cell.isNotEmpty()) {
                        cell.append(' ')
                    }
                    cell.append(w.text)
                    lastRight = w.box.right
                }
                if (cell.isNotEmpty()) cells.add(escapeCsv(cell.toString().trim()))
                sb.append(cells.joinToString(",")).append('\n')
            }
        }
        return sb.toString().trim()
    }

    fun escapeCsv(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"" + value.replace("\"", "\"\"") + "\"" else value
    }
}
