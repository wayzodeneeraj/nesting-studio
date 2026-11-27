package com.geoproof.pro.scanner

/** Applies a scanner filter + adjustments to ARGB pixels in place. Pure Kotlin. */
object ScanFilters {
    fun apply(px: IntArray, w: Int, h: Int, filter: ScanFilter, adj: ScanAdjustments) {
        val normalizes = filter == ScanFilter.BLACK_WHITE || filter == ScanFilter.DOCUMENT_CLEAN || filter == ScanFilter.ENGINEERING
        if (adj.shadowRemoval && !normalizes) ImageOps.normalizeBackground(px, w, h)
        if (adj.denoise) ImageOps.median3(px, w, h)
        when (filter) {
            ScanFilter.ORIGINAL -> Unit
            ScanFilter.ENHANCED -> {
                ImageOps.autoLevels(px, 0.005f, 0.995f, perChannel = true)
                ImageOps.saturation(px, 1.15f)
                ImageOps.unsharp(px, w, h, 0.5f, 1)
            }
            ScanFilter.GRAYSCALE -> {
                ImageOps.grayscale(px)
                ImageOps.autoLevels(px, 0.005f, 0.995f, perChannel = false)
            }
            ScanFilter.BLACK_WHITE -> {
                ImageOps.normalizeBackground(px, w, h)
                ImageOps.adaptiveThreshold(px, w, h)
            }
            ScanFilter.HIGH_CONTRAST -> {
                ImageOps.grayscale(px)
                ImageOps.autoLevels(px, 0.02f, 0.98f, perChannel = false)
                ImageOps.sCurve(px, 0.6f)
            }
            ScanFilter.DOCUMENT_CLEAN -> {
                ImageOps.normalizeBackground(px, w, h)
                ImageOps.autoLevels(px, 0.01f, 0.99f, perChannel = false)
                ImageOps.whiten(px, 228)
                ImageOps.unsharp(px, w, h, 0.6f, 1)
            }
            ScanFilter.PHOTO -> {
                ImageOps.autoLevels(px, 0.002f, 0.998f, perChannel = true)
                ImageOps.saturation(px, 1.05f)
            }
            ScanFilter.ENGINEERING -> {
                ImageOps.normalizeBackground(px, w, h)
                ImageOps.grayscale(px)
                ImageOps.gamma(px, 1.8f)
                ImageOps.autoLevels(px, 0.01f, 0.995f, perChannel = false)
                ImageOps.whiten(px, 225)
                ImageOps.unsharp(px, w, h, 0.8f, 1)
            }
        }
        ImageOps.brightnessContrast(px, adj.brightness, adj.contrast)
        if (adj.sharpen) ImageOps.unsharp(px, w, h, 1.0f, 1)
    }
}
