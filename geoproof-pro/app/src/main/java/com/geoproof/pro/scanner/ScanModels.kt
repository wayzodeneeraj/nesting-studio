package com.geoproof.pro.scanner

import kotlinx.serialization.Serializable

@Serializable
enum class ScanFilter(val label: String) {
    ORIGINAL("Original"),
    ENHANCED("Enhanced colour"),
    GRAYSCALE("Grayscale"),
    BLACK_WHITE("Black & white"),
    HIGH_CONTRAST("High contrast"),
    DOCUMENT_CLEAN("Document clean"),
    PHOTO("Photograph"),
    ENGINEERING("Engineering drawing"),
}

/**
 * Scanning modes. [aspect] (width / height, landscape orientation) forces the
 * output aspect for fixed-size documents; [physicalMm] is used for the PDF
 * "original size" option.
 */
@Serializable
enum class ScanMode(
    val label: String,
    val defaultFilter: ScanFilter,
    val aspect: Float? = null,
    val physicalMm: Pair<Float, Float>? = null,
) {
    DOCUMENT("Document", ScanFilter.DOCUMENT_CLEAN),
    MULTIPAGE("Multipage", ScanFilter.DOCUMENT_CLEAN),
    ID_CARD("ID card", ScanFilter.ENHANCED, 85.6f / 54f, 85.6f to 54f),
    BUSINESS_CARD("Business card", ScanFilter.ENHANCED, 89f / 51f, 89f to 51f),
    RECEIPT("Receipt", ScanFilter.BLACK_WHITE),
    INVOICE("Invoice", ScanFilter.DOCUMENT_CLEAN),
    BOOK("Book page", ScanFilter.DOCUMENT_CLEAN),
    CERTIFICATE("Certificate", ScanFilter.ENHANCED),
    WHITEBOARD("Whiteboard", ScanFilter.HIGH_CONTRAST),
    DRAWING("Engineering drawing", ScanFilter.ENGINEERING),
    PHOTO("Photograph", ScanFilter.PHOTO),
}

/** Normalised point (0..1 of image width/height). */
@Serializable
data class NPoint(val x: Float, val y: Float)

/** Document corners in normalised coordinates: top-left, top-right, bottom-right, bottom-left. */
@Serializable
data class NQuad(val tl: NPoint, val tr: NPoint, val br: NPoint, val bl: NPoint) {
    fun points() = listOf(tl, tr, br, bl)

    companion object {
        val FULL = NQuad(NPoint(0f, 0f), NPoint(1f, 0f), NPoint(1f, 1f), NPoint(0f, 1f))
        fun inset(f: Float) = NQuad(NPoint(f, f), NPoint(1 - f, f), NPoint(1 - f, 1 - f), NPoint(f, 1 - f))
    }
}

@Serializable
data class ScanAdjustments(
    val brightness: Float = 0f,   // -1..1
    val contrast: Float = 0f,     // -1..1
    val shadowRemoval: Boolean = false,
    val sharpen: Boolean = false,
    val denoise: Boolean = false,
)

/** Everything needed to re-derive a processed page from its untouched original. */
@Serializable
data class ScanPage(
    val id: String,
    /** Absolute path of the untouched captured / imported image. */
    val originalPath: String,
    val quad: NQuad = NQuad.FULL,
    /** Clockwise rotation applied after perspective correction: 0, 90, 180, 270. */
    val rotation: Int = 0,
    /** Fine skew correction in degrees (applied after rotation). */
    val skewDeg: Float = 0f,
    val filter: ScanFilter = ScanFilter.DOCUMENT_CLEAN,
    val adjustments: ScanAdjustments = ScanAdjustments(),
    /** Absolute path of the last rendered result (cache, may be regenerated). */
    val processedPath: String? = null,
    val ocrText: String? = null,
    /** JSON of OcrResult words for the searchable PDF text layer. */
    val ocrJson: String? = null,
)

@Serializable
data class ScanSessionState(
    val mode: ScanMode = ScanMode.DOCUMENT,
    val pages: List<ScanPage> = emptyList(),
    val title: String = "",
    val projectId: Long? = null,
)
