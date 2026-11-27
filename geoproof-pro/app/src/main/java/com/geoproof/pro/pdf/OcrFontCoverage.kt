package com.geoproof.pro.pdf

/** Code points present in assets/fonts/GeoProofOcrLayer.ttf (keep in sync with tools/make_ocr_font.py). */
object OcrFontCoverage {
    private val ranges = arrayOf(
        0x0020..0x007E, 0x00A0..0x024F, 0x0370..0x03FF, 0x0400..0x04FF,
        0x0900..0x097F, 0x1CD0..0x1CFF, 0x1E00..0x1EFF, 0x2000..0x206F,
        0x20A0..0x20CF, 0x2100..0x218F, 0x2190..0x22FF, 0x25A0..0x25FF,
        0xA8E0..0xA8FF, 0xFB00..0xFB06,
    )

    fun covers(cp: Int) = ranges.any { cp in it }

    /** Replace unsupported characters with '?', keep word length stable. */
    fun sanitize(s: String): String {
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            if (covers(cp)) sb.appendCodePoint(cp) else if (!Character.isWhitespace(cp)) sb.append('?')
            i += Character.charCount(cp)
        }
        return sb.toString()
    }
}
