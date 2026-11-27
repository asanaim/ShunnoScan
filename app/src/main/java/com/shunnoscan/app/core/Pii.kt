package com.shunnoscan.app.core

/**
 * Detection of personal identifiers in OCR text: email addresses, phone numbers and long ID or
 * card numbers, in ASCII or Bengali digits. Detection is heuristic; see docs/SECURITY.md.
 */
object Pii {

    const val MASK = "[REDACTED]"

    private const val D = "[0-9০-৯]"
    private const val NOT_D_BEFORE = "(?<![0-9০-৯])"
    private const val NOT_D_AFTER = "(?![0-9০-৯])"

    private val email = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

    /** One token: 8 to 19 digits, optionally hyphenated, optional leading '+'. */
    private val compact = Regex("$NOT_D_BEFORE\\+?$D(?:-?$D){7,18}$NOT_D_AFTER")

    /** Space separated digit groups, filtered by [isSpacedIdentifier]. */
    private val spaced = Regex("$NOT_D_BEFORE\\+?$D{1,5}(?:[ -]$D{1,6}){1,5}$NOT_D_AFTER")

    enum class Kind { EMAIL, NUMBER }

    data class Span(val start: Int, val end: Int, val kind: Kind)

    /**
     * A spaced group sequence counts as an identifier only with 10 to 19 digits and either a
     * leading '+' or '0' (phone style) or groups of exactly four digits (card style). This keeps
     * ordinary table figures such as "12 1500 30000" readable.
     */
    private fun isSpacedIdentifier(value: String): Boolean {
        val digits = value.count { it.isDigitAny() }
        if (digits !in 10..19) return false
        val groups = value.trimStart('+').split(' ', '-')
        return value.startsWith('+') || value.startsWith('0') || value.startsWith('০') ||
            (groups.size >= 3 && groups.all { it.length == 4 })
    }

    private fun Char.isDigitAny(): Boolean = this in '0'..'9' || this in '০'..'৯'

    /** Non overlapping sensitive spans in [text], sorted by start. */
    fun spans(text: String): List<Span> {
        val found = ArrayList<Span>()
        email.findAll(text).forEach { found.add(Span(it.range.first, it.range.last + 1, Kind.EMAIL)) }
        compact.findAll(text).forEach { found.add(Span(it.range.first, it.range.last + 1, Kind.NUMBER)) }
        spaced.findAll(text).filter { isSpacedIdentifier(it.value) }
            .forEach { found.add(Span(it.range.first, it.range.last + 1, Kind.NUMBER)) }
        found.sortWith(compareBy<Span> { it.start }.thenByDescending { it.end })
        val merged = ArrayList<Span>()
        for (s in found) {
            val last = merged.lastOrNull()
            if (last != null && s.start < last.end) {
                if (s.end > last.end) merged[merged.size - 1] = last.copy(end = s.end)
            } else {
                merged.add(s)
            }
        }
        return merged
    }

    /** [text] with every sensitive span replaced by [MASK]. */
    fun redactText(text: String): String {
        val spans = spans(text)
        if (spans.isEmpty()) return text
        val sb = StringBuilder(text.length)
        var pos = 0
        for (s in spans) {
            sb.append(text, pos, s.start).append(MASK)
            pos = s.end
        }
        return sb.append(text, pos, text.length).toString()
    }

    /**
     * Indices of words that are part of a sensitive span. Words are joined line by line (see
     * [Layout.rows]) so identifiers split across several OCR words are still found.
     */
    fun sensitiveWords(words: List<OcrWord>): Set<Int> {
        val hits = HashSet<Int>()
        for (row in Layout.rows(words)) {
            val line = StringBuilder()
            val starts = IntArray(row.size)
            row.forEachIndexed { k, i ->
                if (k > 0) line.append(' ')
                starts[k] = line.length
                line.append(words[i].text)
            }
            val spans = spans(line.toString())
            if (spans.isEmpty()) continue
            row.forEachIndexed { k, i ->
                val start = starts[k]
                val end = start + words[i].text.length
                if (spans.any { it.start < end && start < it.end }) hits.add(i)
            }
        }
        return hits
    }

    fun firstEmail(text: String): String? = email.find(text)?.value

    fun firstPhone(text: String): String? =
        spans(text).firstOrNull { it.kind == Kind.NUMBER }?.let { text.substring(it.start, it.end).trim() }
}
