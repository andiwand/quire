package at.stefl.quire.scan

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A page drawn in the test: white paper with lines of ink, a blue picture and a yellow mark, lit by
 * different lights. After evening, the paper is white and the pages look the same.
 */
class PaperLightTest {
    private val width = 360
    private val height = 512

    /** What the page is, without light: r, g, b of each pixel. */
    private fun paper(x: Int, y: Int): FloatArray =
        when {
            // A blue picture in the lower left.
            x in 30..170 && y in 300..460 -> floatArrayOf(0.1f, 0.2f, 0.55f)
            // A yellow mark on the right.
            x in 230..330 && y in 320..340 -> floatArrayOf(0.95f, 0.9f, 0.3f)
            // Lines of text: 3 px of ink every 12 px, in the upper half.
            y in 40..260 && x in 30..330 && y % 12 < 3 -> floatArrayOf(0.08f, 0.08f, 0.1f)
            else -> floatArrayOf(0.9f, 0.9f, 0.9f)
        }

    /** A photo of the page under [light] (r, g, b of the light at a point). */
    private fun photo(light: (Float, Float) -> FloatArray): FloatArray {
        val rgb = FloatArray(width * height * 3)
        for (y in 0 until height) for (x in 0 until width) {
            val p = paper(x, y)
            val l = light(x / width.toFloat(), y / height.toFloat())
            for (k in 0 until 3) rgb[(y * width + x) * 3 + k] = (p[k] * l[k]).coerceIn(0f, 1f)
        }
        return rgb
    }

    private fun even(rgb: FloatArray): FloatArray {
        val light = PaperLight.of(rgb, width, height)
        val out = FloatArray(rgb.size)
        for (y in 0 until height) for (x in 0 until width) for (k in 0 until 3) {
            val i = (y * width + x) * 3 + k
            out[i] = light.even(rgb[i], (x + 0.5f) / width, (y + 0.5f) / height, k)
        }
        return out
    }

    /** Warm lamp light from the left, darker to the right, with a shadow at the bottom. */
    private val lamp = { x: Float, y: Float ->
        val bright = (1f - 0.45f * x) * if (y > 0.85f) 0.65f else 1f
        floatArrayOf(1f * bright, 0.82f * bright, 0.58f * bright)
    }

    /** Cool, even daylight. */
    private val daylight = { _: Float, _: Float -> floatArrayOf(0.8f, 0.86f, 0.95f) }

    private fun at(rgb: FloatArray, x: Int, y: Int) =
        FloatArray(3) { rgb[(y * width + x) * 3 + it] }

    @Test
    fun thePaperIsWhiteEverywhere() {
        val out = even(photo(lamp))
        // The paper on the bright left, the dark right and in the shadow.
        for ((x, y) in listOf(10 to 10, 350 to 10, 350 to 290, 200 to 480, 10 to 500)) {
            val p = at(out, x, y)
            for (k in 0 until 3) assertTrue("paper at ${x},${y}: ${p.toList()}", p[k] > 0.95f)
        }
    }

    @Test
    fun inkStaysBlack() {
        val out = even(photo(lamp))
        for ((x, y) in listOf(40 to 48, 320 to 48, 180 to 252)) {
            val p = at(out, x, y)
            for (k in 0 until 3) assertTrue("ink at ${x},${y}: ${p.toList()}", p[k] < 0.25f)
        }
    }

    @Test
    fun colourIsKept() {
        val out = even(photo(lamp))
        val blue = at(out, 100, 380)
        assertTrue("blue: ${blue.toList()}", blue[2] > blue[0] + 0.25f && blue[2] < 0.8f)
        val yellow = at(out, 280, 330)
        assertTrue("yellow: ${yellow.toList()}", yellow[0] > 0.85f && yellow[2] < 0.5f)
    }

    @Test
    fun pagesUnderDifferentLightLookTheSame() {
        val warm = even(photo(lamp))
        val cool = even(photo(daylight))
        var difference = 0.0
        for (i in warm.indices) difference += abs(warm[i] - cool[i])
        assertEquals(0.0, difference / warm.size, 0.03)
    }
}
