package at.stefl.quire.scan

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScannedLookTest {
    @Test
    fun theSamePageAlwaysHasTheSameTilt() {
        val id = "0b7c8a52-3c1e-4c55-9a9e-2f6d1c1f2b10"
        assertEquals(ScannedLook.seed(id), ScannedLook.seed(id))
        assertEquals(
            ScannedLook.angle(ScannedLook.seed(id)),
            ScannedLook.angle(ScannedLook.seed(id)),
            0.0,
        )
        assertNotEquals(ScannedLook.seed(id), ScannedLook.seed(id + "x"))
    }

    @Test
    fun theTiltIsSmallAndGoesBothWays() {
        val angles = (0 until 500).map { ScannedLook.angle(ScannedLook.seed("page $it")) }
        for (angle in angles) {
            assertTrue(
                "$angle",
                abs(angle) >= ScannedLook.MIN_ANGLE && abs(angle) <= ScannedLook.MAX_ANGLE,
            )
        }
        assertTrue(angles.any { it > 0 })
        assertTrue(angles.any { it < 0 })
    }

    @Test
    fun theBlurScalesWithTheSize() {
        assertEquals(0.6, ScannedLook.blurSigma(2480), 1e-9)
        assertEquals(0.4, ScannedLook.blurSigma(1654), 0.001)
    }

    @Test
    fun theToneRaisesTheContrastAndTheWhiteIsPaper() {
        assertEquals(0.96, ScannedLook.tone(1.0), 1e-9)
        assertEquals(0.0, ScannedLook.tone(0.0), 1e-9)
        assertEquals(0.48, ScannedLook.tone(0.5), 1e-9)
        // Light grey becomes lighter, dark grey darker.
        assertEquals((0.25 * 1.15 + 0.5) * 0.96, ScannedLook.tone(0.75), 1e-9)
        assertEquals((-0.25 * 1.15 + 0.5) * 0.96, ScannedLook.tone(0.25), 1e-9)
    }

    @Test
    fun theEdgeIsDarkerAndFadesOverOneAndAHalfPercentOfTheShortSide() {
        val short = 2480
        val width = ScannedLook.edgeWidth(short)
        assertEquals(37.2, width, 1e-9)
        assertEquals(0.92, ScannedLook.edge(0.0, short), 1e-9)
        assertEquals(0.96, ScannedLook.edge(width / 2, short), 1e-9)
        assertEquals(1.0, ScannedLook.edge(width, short), 1e-9)
        assertEquals(1.0, ScannedLook.edge(500.0, short), 1e-9)
    }

    @Test
    fun theLightOfAStripIsByTheNearestEdge() {
        // A picture of 200 x 100: the short side is 100, so the shadow is 1.5 px wide.
        val light = ScannedLook.edgeLight(200, 100, 0, 0, 200, 3)
        // The corner pixel (0.5 px from both edges) and a pixel in the middle of the top row.
        val corner = light[0]
        val top = light[100]
        assertEquals(ScannedLook.edge(0.5, 100), corner.toDouble(), 1e-6)
        assertEquals(corner, top, 1e-6f)
        // The third row is 2.5 px from the top: no shadow.
        assertEquals(1f, light[2 * 200 + 100], 0f)
        assertFalse(light.any { it < 1 - ScannedLook.EDGE - 1e-6 })
    }

    @Test
    fun atMostAHundredPagesAreTakenFromAPdf() {
        assertEquals(12, PdfImport.Count(12).taken)
        assertFalse(PdfImport.Count(100).cut)
        assertEquals(100, PdfImport.Count(250).taken)
        assertTrue(PdfImport.Count(101).cut)
    }
}
