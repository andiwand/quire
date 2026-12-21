package at.stefl.quire.scan

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pages drawn in the test, as the small copy of a photo (360 × 512, A4 at about 1.7 px per mm):
 * lines of small letters, with a logo, a highlighter or a grey photo; Auto picks their look.
 */
class AutoLookTest {
    private val width = 360
    private val height = 512

    /**
     * Ink coverage (0..1) of letters: strokes of 1 px in boxes of 5 × 7, blurred as a lens does.
     */
    private fun text(): FloatArray {
        val ink = FloatArray(width * height)
        val random = Random(7)
        var y = 40
        while (y < 470) {
            var x = 30
            while (x < 330) {
                // A word of 2..8 letters, then a space.
                repeat(random.nextInt(2, 9)) {
                    if (x + 5 < 330) {
                        letter(ink, x, y, random)
                        x += 6
                    }
                }
                x += 5
            }
            y += 13
        }
        return blur(ink)
    }

    private fun letter(ink: FloatArray, x0: Int, y0: Int, random: Random) {
        fun dot(x: Int, y: Int) {
            ink[y * width + x] = 1f
        }
        // Two or three strokes of a letter: sides, a top, a middle or a bottom.
        if (random.nextBoolean()) for (y in y0 until y0 + 7) dot(x0, y)
        if (random.nextBoolean()) for (y in y0 + 2 until y0 + 7) dot(x0 + 4, y)
        for (x in x0..x0 + 4) {
            when (random.nextInt(3)) {
                0 -> dot(x, y0 + 2)
                1 -> dot(x, y0 + 6)
                else -> dot(x, y0 + 4)
            }
        }
    }

    /** A 3 × 3 blur with the centre weighed 4: letters have soft edges in a photo. */
    private fun blur(ink: FloatArray): FloatArray {
        val out = FloatArray(ink.size)
        for (y in 1 until height - 1) for (x in 1 until width - 1) {
            var sum = 0f
            for (dy in -1..1) for (dx in -1..1) {
                val w = if (dx == 0 && dy == 0) 4f else if (dx == 0 || dy == 0) 1f else 0.5f
                sum += w * ink[(y + dy) * width + x + dx]
            }
            out[y * width + x] = (sum / 6f).coerceAtMost(1f)
        }
        return out
    }

    /** A photo of [page] (r, g, b without light at a pixel) under [light]. */
    private fun photo(
        page: (Int, Int) -> FloatArray,
        light: (Float, Float) -> FloatArray = { _, _ -> floatArrayOf(0.9f, 0.9f, 0.9f) },
    ): FloatArray {
        val rgb = FloatArray(width * height * 3)
        for (y in 0 until height) for (x in 0 until width) {
            val p = page(x, y)
            val l = light(x / width.toFloat(), y / height.toFloat())
            for (k in 0 until 3) rgb[(y * width + x) * 3 + k] = (p[k] * l[k]).coerceIn(0f, 1f)
        }
        return rgb
    }

    private val ink = text()
    private val paper = floatArrayOf(0.95f, 0.95f, 0.93f)
    private val black = floatArrayOf(0.08f, 0.08f, 0.1f)

    /** Paper with the letters on it. */
    private fun letters(x: Int, y: Int): FloatArray {
        val a = ink[y * width + x]
        return FloatArray(3) { paper[it] + (black[it] - paper[it]) * a }
    }

    /** Warm lamp light from the left, darker to the right, with a shadow at the bottom. */
    private val lamp = { x: Float, y: Float ->
        val bright = (1f - 0.45f * x) * if (y > 0.85f) 0.65f else 1f
        floatArrayOf(1f * bright, 0.82f * bright, 0.58f * bright)
    }

    private fun shares(rgb: FloatArray) =
        AutoLook.shares(rgb, width, height).also { println("$it") }

    @Test
    fun textIsBlackAndWhite() {
        val shares = shares(photo(::letters))
        assertEquals(Look.BW, AutoLook.pick(shares))
    }

    @Test
    fun textUnderALampIsStillBlackAndWhite() {
        val shares = shares(photo(::letters, lamp))
        assertEquals(Look.BW, AutoLook.pick(shares))
    }

    @Test
    fun aSmallLogoIsColour() {
        // A red logo of 32 × 32 px (about 19 mm on A4) in the top right: 0.56 % of the page.
        val shares =
            shares(
                photo({ x, y ->
                    if (x in 298..329 && y in 8..39) floatArrayOf(0.85f, 0.15f, 0.12f)
                    else letters(x, y)
                })
            )
        assertEquals(Look.COLOUR, AutoLook.pick(shares))
    }

    @Test
    fun aHighlighterIsColour() {
        // A yellow stroke over one line of text.
        val shares =
            shares(
                photo({ x, y ->
                    val l = letters(x, y)
                    if (x in 60..240 && y in 92..104) floatArrayOf(l[0], l[1] * 0.98f, l[2] * 0.45f)
                    else l
                })
            )
        assertEquals(Look.COLOUR, AutoLook.pick(shares))
    }

    @Test
    fun aGreyPhotoIsGrey() {
        // A photo in grey of 120 × 90 px with soft shades from dark to light.
        val shares =
            shares(
                photo({ x, y ->
                    if (x in 200..319 && y in 300..389) {
                        val g = 0.15f + 0.7f * ((x - 200) / 119f + (y - 300) / 89f) / 2f
                        floatArrayOf(g, g, g)
                    } else letters(x, y)
                })
            )
        assertEquals(Look.GREY, AutoLook.pick(shares))
    }

    @Test
    fun picksByTheShares() {
        assertEquals(Look.COLOUR, AutoLook.pick(AutoLook.Shares(0.003f, 0f)))
        assertEquals(Look.BW, AutoLook.pick(AutoLook.Shares(0.001f, 0.1f, 0.009f)))
        assertEquals(Look.GREY, AutoLook.pick(AutoLook.Shares(0.001f, 0.1f, 0.011f)))
    }
}
