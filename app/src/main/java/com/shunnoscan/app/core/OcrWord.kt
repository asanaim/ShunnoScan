package com.shunnoscan.app.core

/** Axis aligned box in page image pixels; origin top left, right and bottom exclusive. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val centerY: Int get() = (top + bottom) / 2
}

/** One recognized word with its position on the page image. */
data class OcrWord(val text: String, val box: Box)

/** OCR result for one page: positioned words plus the engine's own reading order text. */
data class PageText(val words: List<OcrWord>, val text: String) {
    companion object {
        val EMPTY = PageText(emptyList(), "")
    }
}
