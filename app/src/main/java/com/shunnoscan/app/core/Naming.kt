package com.shunnoscan.app.core

/** Unicode aware export names taken from the first heading line of page 1. */
object Naming {

    private val unsafe = Regex("[^\\p{L}\\p{M}\\p{N}_-]+")

    /**
     * First line of [firstPageText] with 3 to 45 characters and at least one letter, reduced to
     * letters, combining marks (Bangla vowel signs, hasanta), digits, '_' and '-', capped at 32
     * characters, plus "_" and the last four digits of [docId]. Falls back to "ShunnoScan_nnnnn".
     */
    fun baseName(firstPageText: String?, docId: Long): String {
        val line = firstPageText?.lineSequence()?.map { it.trim() }
            ?.firstOrNull { it.length in 3..45 && it.any(Char::isLetter) }
        val cleaned = line?.replace(unsafe, "_")?.trim('_')?.let { trimMarks(it.take(32)) }?.trim('_')
        return if (!cleaned.isNullOrBlank()) "${cleaned}_${docId % 10000}" else "ShunnoScan_${docId % 100000}"
    }

    /** take(32) can split a surrogate pair; drop a dangling high surrogate. */
    private fun trimMarks(s: String): String =
        if (s.isNotEmpty() && Character.isHighSurrogate(s.last())) s.dropLast(1) else s
}
