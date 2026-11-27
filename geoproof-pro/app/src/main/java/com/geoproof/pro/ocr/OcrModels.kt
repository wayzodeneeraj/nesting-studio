package com.geoproof.pro.ocr

import kotlinx.serialization.Serializable

@Serializable
enum class OcrScript(val label: String, val languages: String) {
    LATIN("Latin script", "English and other Latin-script languages"),
    DEVANAGARI("Devanagari script", "Hindi, Marathi (Devanagari) and Latin"),
}

@Serializable
data class OcrBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
}

@Serializable
data class OcrWord(val text: String, val box: OcrBox)

@Serializable
data class OcrLine(val text: String, val box: OcrBox, val words: List<OcrWord>)

/** Recognised text with word boxes in the coordinate space of the recognised bitmap. */
@Serializable
data class OcrResult(
    val text: String,
    val lines: List<OcrLine>,
    val imageWidth: Int,
    val imageHeight: Int,
    val script: OcrScript,
)
