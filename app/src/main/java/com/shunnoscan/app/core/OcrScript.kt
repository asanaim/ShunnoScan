package com.shunnoscan.app.core

/**
 * OCR language options. English uses ML Kit (Play services) with bundled Tesseract English as the
 * offline fallback; every other option uses Tesseract. Optional models are tessdata_fast files
 * pinned to [MODEL_COMMIT] and verified against [sha256] after download.
 */
enum class OcrScript(
    /** Shown on chips and stored in the library database (keep stable). */
    val label: String,
    val tessCode: String,
    /** Model file this option needs beyond the bundled eng + ben, or null. */
    val modelFile: String?,
    val sha256: String?,
    val sizeBytes: Long,
) {
    LATIN("English", "eng", null, null, 0),
    BANG_ENG("Bangla + English", "ben+eng", null, null, 0),
    DEVANAGARI_ENG(
        "Devanagari + English", "hin+eng", "hin.traineddata",
        "4c73ffc59d497c186b19d1e90f5d721d678ea6b2e277b719bee4e2af12271825", 1_122_751,
    ),
    CHINESE_ENG(
        "Chinese + English", "chi_sim+eng", "chi_sim.traineddata",
        "a5fcb6f0db1e1d6d8522f39db4e848f05984669172e584e8d76b6b3141e1f730", 2_469_156,
    ),
    JAPANESE_ENG(
        "Japanese + English", "jpn+eng", "jpn.traineddata",
        "1f5de9236d2e85f5fdf4b3c500f2d4926f8d9449f28f5394472d9e8d83b91b4d", 2_471_260,
    ),
    KOREAN_ENG(
        "Korean + English", "kor+eng", "kor.traineddata",
        "6b85e11d9bbf07863b97b3523b1b112844c43e713df8b66418a081fd1060b3b2", 1_677_415,
    );

    val isBuiltIn: Boolean get() = modelFile == null

    val sizeLabel: String
        get() = if (isBuiltIn) "Built-in" else "%.1f MB".format(java.util.Locale.US, sizeBytes / 1_048_576.0)

    val downloadUrl: String?
        get() = modelFile?.let { "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/$MODEL_COMMIT/$it" }

    companion object {
        const val MODEL_COMMIT = "87416418657359cb625c412a48b6e1d6d41c29bd"

        /** Bundled in assets/tessdata and copied to app storage on first use. */
        val BUNDLED = listOf(
            "eng.traineddata" to 4_113_088L,
            "ben.traineddata" to 855_841L,
        )
    }
}
