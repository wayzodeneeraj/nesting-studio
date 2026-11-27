package com.geoproof.pro.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class EdgeDetectorTest {
    private fun maxCornerError(found: NQuad, expected: List<P>, w: Int, h: Int): Double {
        val f = found.points().map { P(it.x.toDouble() * w, it.y.toDouble() * h) }
        return f.indices.maxOf { hypot(f[it].x - expected[it].x, f[it].y - expected[it].y) } / hypot(w.toDouble(), h.toDouble())
    }

    @Test fun detectsAxisAlignedDocument() {
        val q = listOf(P(120.0, 90.0), P(680.0, 100.0), P(670.0, 960.0), P(130.0, 950.0))
        val r = EdgeDetector.detect(SyntheticImages.document(800, 1067, q))
        assertNotNull("document should be detected", r)
        val err = maxCornerError(r!!.quad, q, 800, 1067)
        assertTrue("corner error ${"%.4f".format(err)} of diagonal", err < 0.02)
    }

    @Test fun detectsPerspectiveDistortedDocument() {
        val q = listOf(P(210.0, 160.0), P(820.0, 230.0), P(900.0, 1240.0), P(90.0, 1150.0))
        val r = EdgeDetector.detect(SyntheticImages.document(1000, 1333, q, seed = 7))
        assertNotNull(r)
        val err = maxCornerError(r!!.quad, q, 1000, 1333)
        assertTrue("corner error ${"%.4f".format(err)}", err < 0.025)
    }

    @Test fun detectsRotatedDocumentWithShadow() {
        val q = listOf(P(300.0, 80.0), P(960.0, 330.0), P(720.0, 1180.0), P(60.0, 930.0))
        val r = EdgeDetector.detect(SyntheticImages.document(1000, 1300, q, seed = 3, shadow = true))
        assertNotNull(r)
        val err = maxCornerError(r!!.quad, q, 1000, 1300)
        assertTrue("corner error ${"%.4f".format(err)}", err < 0.03)
    }

    @Test fun lowContrastDocumentOnLightBackground() {
        val q = listOf(P(150.0, 150.0), P(650.0, 140.0), P(660.0, 900.0), P(140.0, 910.0))
        val r = EdgeDetector.detect(SyntheticImages.document(800, 1067, q, seed = 11, bg = 170, paper = 235, noise = 10))
        assertNotNull(r)
        val err = maxCornerError(r!!.quad, q, 800, 1067)
        assertTrue("corner error ${"%.4f".format(err)}", err < 0.03)
    }

    @Test fun returnsNullForPureNoise() {
        val img = GrayImage(640, 480)
        val rnd = java.util.Random(5)
        for (i in img.px.indices) img.px[i] = (128 + rnd.nextGaussian() * 30).toInt().coerceIn(0, 255)
        val r = EdgeDetector.detect(img)
        assertTrue("noise should not produce a confident document, got $r", r == null || r.confidence < 0.6f)
    }

    @Test fun cornersAreOrderedClockwiseFromTopLeft() {
        val q = listOf(P(120.0, 90.0), P(680.0, 100.0), P(670.0, 960.0), P(130.0, 950.0))
        val r = EdgeDetector.detect(SyntheticImages.document(800, 1067, q))!!
        val p = r.quad
        assertTrue(p.tl.x < p.tr.x && p.bl.x < p.br.x && p.tl.y < p.bl.y && p.tr.y < p.br.y)
    }
}

class GeometryTest {
    @Test fun homographyMapsCornersExactly() {
        val src = listOf(P(10.0, 20.0), P(300.0, 40.0), P(280.0, 400.0), P(30.0, 380.0))
        val dst = listOf(P(0.0, 0.0), P(100.0, 0.0), P(100.0, 150.0), P(0.0, 150.0))
        val hm = Homography.fromPoints(src, dst)
        src.zip(dst).forEach { (s, d) ->
            val m = hm.map(s)
            assertEquals(d.x, m.x, 1e-6); assertEquals(d.y, m.y, 1e-6)
        }
    }

    @Test fun convexHullAndMaxQuad() {
        val pts = listOf(P(0.0, 0.0), P(10.0, 0.0), P(10.0, 10.0), P(0.0, 10.0), P(5.0, 5.0), P(5.0, 0.0), P(9.0, 9.5))
        val hull = Geometry.convexHull(pts)
        assertEquals(100.0, Geometry.area(hull), 1e-9)
        val q = Geometry.maxAreaQuad(hull)!!
        assertEquals(100.0, Geometry.area(q), 1e-9)
        val ordered = Geometry.orderQuad(q)
        assertEquals(P(0.0, 0.0), ordered[0])
        assertEquals(P(10.0, 10.0), ordered[2])
    }
}

class DeskewTest {
    @Test fun estimatesPositiveSkew() {
        val a = Deskew.estimateLineAngle(SyntheticImages.textLines(900, 1200, 4.0))
        assertEquals(4.0, a.toDouble(), 0.6)
    }

    @Test fun estimatesNegativeSkew() {
        val a = Deskew.estimateLineAngle(SyntheticImages.textLines(900, 1200, -7.5))
        assertEquals(-7.5, a.toDouble(), 0.6)
    }

    @Test fun straightPageReportsNearZero() {
        val a = Deskew.estimateLineAngle(SyntheticImages.textLines(900, 1200, 0.0))
        assertEquals(0.0, a.toDouble(), 0.4)
    }

    @Test fun detectsNinetyDegreeRotation() {
        assertTrue(Deskew.looksRotated90(SyntheticImages.textLines(900, 1200, 90.0)))
        assertTrue(!Deskew.looksRotated90(SyntheticImages.textLines(900, 1200, 0.0)))
    }
}
