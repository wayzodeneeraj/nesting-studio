package com.geoproof.pro.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormattersTest {
    @Test fun dmsNorthEast() {
        assertEquals("18°31'13.5\"N", Formatters.latitude(18.520430, CoordinateFormat.DMS))
        assertEquals("73°51'24.3\"E", Formatters.longitude(73.856743, CoordinateFormat.DMS))
    }

    @Test fun dmsSouthWestAndCarry() {
        assertEquals("33°52'07.8\"S", Formatters.latitude(-33.868820, CoordinateFormat.DMS))
        assertEquals("151°12'33.4\"E", Formatters.longitude(151.209290, CoordinateFormat.DMS))
        // 0.999999° → seconds round to 60 must carry into minutes/degrees.
        assertEquals("1°00'00.0\"W", Formatters.longitude(-0.99999999, CoordinateFormat.DMS))
    }

    @Test fun decimalFormatUsesSixDecimalsAndDotSeparator() {
        java.util.Locale.setDefault(java.util.Locale.GERMANY)
        assertEquals("18.520430°", Formatters.latitude(18.52043, CoordinateFormat.DECIMAL))
        assertEquals("-0.127600°", Formatters.longitude(-0.1276, CoordinateFormat.DECIMAL))
        java.util.Locale.setDefault(java.util.Locale.US)
    }

    @Test fun compassPoints() {
        assertEquals("N 0°", Formatters.compass(0f))
        assertEquals("NE 45°", Formatters.compass(45f))
        assertEquals("N 359°", Formatters.compass(359f))
        assertEquals("W 270°", Formatters.compass(-90f))
    }

    @Test fun timeZoneNeverPrintsZ() {
        val old = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"))
        assertEquals("GMT+00:00", Formatters.timeZone(0L))
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Kolkata"))
        assertEquals("GMT+05:30", Formatters.timeZone(0L))
        java.util.TimeZone.setDefault(old)
    }

    @Test fun fileSizes() {
        assertEquals("512 B", Formatters.fileSize(512))
        assertEquals("2 KB", Formatters.fileSize(2048))
        assertEquals("1.5 MB", Formatters.fileSize(1_572_864))
    }

    @Test fun accuracy() {
        assertEquals("±4.5 m", Formatters.accuracy(4.5f))
        assertEquals("±35 m", Formatters.accuracy(35f))
    }
}

class FileNamerTest {
    @Test fun buildsFromRule() {
        val n = FileNamer.build(NamingRule(prefix = "Site", includeLocation = true), 1_764_201_600_000L, 7, "Bridge Repair", "Pune")
        assertTrue(n, n.startsWith("Site_"))
        assertTrue(n, n.endsWith("_Bridge-Repair_Pune_0007"))
    }

    @Test fun neverEmpty() {
        val n = FileNamer.build(NamingRule(prefix = "", includeDateTime = false, includeProject = false, includeSequence = false), 0L, 1)
        assertTrue(n.isNotBlank())
    }

    @Test fun uniqueAvoidsOverwrite() {
        val existing = setOf("Photo", "Photo (2)")
        assertEquals("Photo (3)", FileNamer.unique("Photo", existing))
        assertEquals("Other", FileNamer.unique("Other", existing))
    }

    @Test fun sanitizeRemovesPathCharacters() {
        val s = FileNamer.sanitize("a/b\\c:d*e?f\"g<h>i|j")
        assertFalse(s.any { it in "/\\:*?\"<>|" })
    }
}
