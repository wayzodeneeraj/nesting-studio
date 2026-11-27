package com.geoproof.pro.pdf

import kotlinx.serialization.Serializable

@Serializable
enum class PdfQuality(val label: String, val jpegQuality: Int, val maxSidePx: Int) {
    LOW("Low", 55, 1240),
    MEDIUM("Medium", 72, 1754),
    HIGH("High", 85, 2480),
    ORIGINAL("Original", 95, Int.MAX_VALUE),
}

@Serializable
enum class PageSizeChoice(val label: String, val widthMm: Float, val heightMm: Float) {
    A4("A4", 210f, 297f),
    A3("A3", 297f, 420f),
    A5("A5", 148f, 210f),
    LETTER("Letter", 215.9f, 279.4f),
    LEGAL("Legal", 215.9f, 355.6f),
    ORIGINAL("Original size", 0f, 0f),
    CUSTOM("Custom", 0f, 0f),
}

@Serializable
enum class ExportFormat(val label: String, val ext: String, val mime: String) {
    PDF("PDF", "pdf", "application/pdf"),
    JPG("JPG images", "jpg", "image/jpeg"),
    PNG("PNG images", "png", "image/png"),
    TXT("Text (OCR)", "txt", "text/plain"),
}

fun mmToPt(mm: Float): Float = mm * 72f / 25.4f
