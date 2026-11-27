package com.geoproof.pro.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/** Projects real rectangles through a pinhole camera and checks the recovered aspect. */
class PerspectiveAspectTest {
    companion object {
        /** Corners TL, TR, BR, BL of a W x H rectangle rotated (deg) and placed at distance z, projected with focal f. */
        fun project(w: Double, h: Double, rx: Double, ry: Double, rz: Double, z: Double, f: Double, imgW: Int, imgH: Int, tx: Double = 0.0, ty: Double = 0.0): List<P> {
            val (a, b, c) = Triple(Math.toRadians(rx), Math.toRadians(ry), Math.toRadians(rz))
            val corners = listOf(-w / 2 to -h / 2, w / 2 to -h / 2, w / 2 to h / 2, -w / 2 to h / 2)
            return corners.map { (x0, y0) ->
                var x = x0; var y = y0; var zz = 0.0
                // Rz
                val x1 = x * cos(c) - y * sin(c); val y1 = x * sin(c) + y * cos(c); x = x1; y = y1
                // Rx
                val y2 = y * cos(a) - zz * sin(a); val z2 = y * sin(a) + zz * cos(a); y = y2; zz = z2
                // Ry
                val x3 = x * cos(b) + zz * sin(b); val z3 = -x * sin(b) + zz * cos(b); x = x3; zz = z3
                val Z = zz + z
                P(f * (x + tx) / Z + imgW / 2.0, f * (y + ty) / Z + imgH / 2.0)
            }
        }
    }

    @Test fun recoversA4UnderStrongPerspective() {
        val q = project(210.0, 297.0, rx = 35.0, ry = 10.0, rz = 4.0, z = 450.0, f = 3000.0, imgW = 3000, imgH = 4000)
        val r = PerspectiveAspect.widthOverHeight(q, 3000, 4000)!!
        assertEquals(210.0 / 297.0, r, 0.02)
    }

    @Test fun recoversLandscapeCardAndOffCentre() {
        val q = project(85.6, 54.0, rx = -25.0, ry = 28.0, rz = -8.0, z = 220.0, f = 2800.0, imgW = 4000, imgH = 3000, tx = 15.0, ty = -10.0)
        val r = PerspectiveAspect.widthOverHeight(q, 4000, 3000)!!
        assertEquals(85.6 / 54.0, r, 0.04)
    }

    @Test fun frontoParallelReturnsNullForFallback() {
        val q = listOf(P(100.0, 100.0), P(900.0, 100.0), P(900.0, 1231.0), P(100.0, 1231.0))
        assertNull(PerspectiveAspect.widthOverHeight(q, 1000, 1400))
    }
}
