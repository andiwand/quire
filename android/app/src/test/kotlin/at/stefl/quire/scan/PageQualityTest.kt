package at.stefl.quire.scan

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pages drawn in the test (spec/quality.md), the same as PageQualityTests.swift on iOS: lines of
 * text, sharp and blurred with a Gaussian of sigma 3 px at 1000 px; the same page taken again
 * (moved, turned, under other light, with noise) and different pages for the print.
 */
class PageQualityTest {
    private val width = 707
    private val height = 1000

    /** A small random generator, the same as in the iOS test. */
    private class Seeded(var state: Long) {
        fun next(lo: Int, hi: Int): Int {
            state = state * 6364136223846793005L + 1442695040888963407L
            return lo + ((state ushr 33) % (hi - lo + 1)).toInt()
        }
    }

    /**
     * A page: paper at 235, a title of thick letters, then up to [lines] lines of words (letters of
     * strokes 2 px wide, 14 px high) in ink at 40. [picture] 1 puts a flat picture (grey 90) in the
     * lower part, 2 in the upper part, instead of the text there. [seed] picks the words.
     */
    private fun page(seed: Long, picture: Int = 0, lines: Int = 100): FloatArray {
        val random = Seeded(seed)
        val g = FloatArray(width * height) { 235f }
        fun box(x0: Int, y0: Int, x1: Int, y1: Int, v: Float) {
            for (y in max(0, y0) until min(height, y1)) for (x in max(0, x0) until min(width, x1)) {
                g[y * width + x] = v
            }
        }
        var x = 60
        while (x < 420) {
            box(x, 70, x + 5, 104, 30f)
            box(x, 70, x + 18, 75, 30f)
            x += 26
        }
        var y = 140
        var n = 0
        while (y < 930 && n < lines) {
            val inPicture = (picture == 1 && y >= 560) || (picture == 2 && y <= 450)
            if (!inPicture) {
                val end = 640 - random.next(0, 160)
                x = 60
                while (x < end) {
                    repeat(random.next(2, 8)) {
                        box(x, y, x + 2, y + 14, 40f)
                        if (random.next(0, 1) == 1) box(x, y, x + 8, y + 2, 40f)
                        if (random.next(0, 1) == 1) box(x, y + 6, x + 8, y + 8, 40f)
                        if (random.next(0, 1) == 1) box(x, y + 12, x + 8, y + 14, 40f)
                        if (random.next(0, 1) == 1) box(x + 6, y, x + 8, y + 14, 40f)
                        x += 11
                    }
                    x += 9
                }
                n++
            }
            y += 26
        }
        if (picture == 1) box(60, 600, 640, 920, 90f)
        if (picture == 2) box(60, 140, 640, 440, 90f)
        return g
    }

    /** [g] blurred with a Gaussian of [sigma] pixels, the edges repeated. */
    private fun blur(g: FloatArray, sigma: Double): FloatArray {
        val r = (sigma * 3).roundToInt()
        val kernel =
            FloatArray(2 * r + 1) { exp(-((it - r) * (it - r)) / (2 * sigma * sigma)).toFloat() }
        val total = kernel.sum()
        for (i in kernel.indices) kernel[i] /= total
        val across = FloatArray(g.size)
        for (y in 0 until height) for (x in 0 until width) {
            var v = 0f
            for (k in -r..r) v += g[y * width + (x + k).coerceIn(0, width - 1)] * kernel[k + r]
            across[y * width + x] = v
        }
        val out = FloatArray(g.size)
        for (y in 0 until height) for (x in 0 until width) {
            var v = 0f
            for (k in -r..r) v +=
                across[(y + k).coerceIn(0, height - 1) * width + x] * kernel[k + r]
            out[y * width + x] = v
        }
        return out
    }

    /**
     * [g] taken again: moved by [dx], [dy] pixels, turned by [degrees] around the centre, times
     * [gain] under a light that falls off by [light] from the top left to the bottom right, with
     * noise of ±[noise].
     */
    private fun again(
        g: FloatArray,
        dx: Float = 0f,
        dy: Float = 0f,
        degrees: Float = 0f,
        light: Float = 0f,
        noise: Float = 0f,
        gain: Float = 1f,
    ): FloatArray {
        val random = Seeded(7)
        val angle = degrees * Math.PI.toFloat() / 180
        val c = cos(angle)
        val s = sin(angle)
        val cx = width / 2f
        val cy = height / 2f
        return FloatArray(g.size) {
            val x = it % width
            val y = it / width
            val u = c * (x - cx) + s * (y - cy) + cx - dx
            val v = -s * (x - cx) + c * (y - cy) + cy - dy
            val x0 = u.toInt().coerceIn(0, width - 2)
            val y0 = v.toInt().coerceIn(0, height - 2)
            val fx = (u - x0).coerceIn(0f, 1f)
            val fy = (v - y0).coerceIn(0f, 1f)
            val top = g[y0 * width + x0] * (1 - fx) + g[y0 * width + x0 + 1] * fx
            val bottom = g[(y0 + 1) * width + x0] * (1 - fx) + g[(y0 + 1) * width + x0 + 1] * fx
            val lit = gain * (1f - light * (x + y) / (width + height))
            val n = (random.next(0, 2000) / 1000f - 1f) * noise
            ((top * (1 - fy) + bottom * fy) * lit + n).coerceIn(0f, 255f)
        }
    }

    private fun sharpness(g: FloatArray) = PageQuality.sharpness(g, width, height)

    private fun print(g: FloatArray) = PageQuality.print(g, width, height)

    private fun similarity(a: FloatArray, b: FloatArray) =
        PageQuality.similarity(print(a), print(b))

    @Test
    fun sharpTextIsSharp() {
        val s = sharpness(page(1))
        println("sharp: $s")
        assertTrue("sharp $s", s >= PageQuality.BLURRY)
    }

    @Test
    fun blurredTextIsBlurry() {
        val s = sharpness(blur(page(1), 3.0))
        println("blurred: $s")
        assertTrue("blurred $s", s < PageQuality.BLURRY)
    }

    @Test
    fun aPageScaledUpIsMeasuredAt1000() {
        // The same page at 2000 px: scaled down to 1000 first, so about the same number.
        val g = page(1)
        val big = PageQuality.scaled(g, width, height, width * 2, height * 2)
        val s = PageQuality.sharpness(big, width * 2, height * 2)
        println("scaled: $s")
        assertTrue(s >= PageQuality.BLURRY)
        val alike = PageQuality.similarity(print(g), PageQuality.print(big, width * 2, height * 2))
        assertTrue("scaled $alike", alike > 0.95)
    }

    @Test
    fun anEmptyPageIsBlurry() {
        assertEquals(0.0, sharpness(FloatArray(width * height) { 240f }), 1e-6)
    }

    @Test
    fun theSamePageTakenAgainIsTheSame() {
        val text = page(1)
        val picture = page(6, picture = 1)
        val few = page(5, lines = 3)
        val cases =
            listOf(
                "identical" to similarity(text, text),
                "moved 8, 8" to similarity(text, again(text, 8f, 8f)),
                "moved -8, 5" to similarity(text, again(text, -8f, 5f)),
                "noise 8" to similarity(text, again(text, noise = 8f)),
                "light 15 %" to similarity(text, again(text, light = 0.15f)),
                "turned 1°" to similarity(text, again(text, degrees = 1f)),
                "turned -1°, moved 6, -6" to similarity(text, again(text, 6f, -6f, -1f)),
                "all, blurred 1" to
                    similarity(text, again(blur(text, 1.0), 8f, 8f, 1f, 0.15f, 6f, 0.9f)),
                "all, blurred 1.5" to
                    similarity(text, again(blur(text, 1.5), -8f, -8f, -1f, 0.15f, 8f, 0.8f)),
                "picture, all" to
                    similarity(picture, again(picture, 8f, -8f, 1f, 0.15f, 8f, 0.85f)),
                "few lines, all" to similarity(few, again(few, -8f, 8f, -1f, 0.15f, 8f, 0.85f)),
            )
        for ((name, alike) in cases) {
            println("same, %s: %.3f".format(name, alike))
            assertTrue("$name $alike", alike >= PageQuality.SAME)
        }
    }

    @Test
    fun differentPagesAreNotTheSame() {
        val text = page(1)
        val cases =
            listOf(
                "other text 2" to similarity(text, page(2)),
                "other text 3" to similarity(text, page(3)),
                "other text 4" to similarity(text, page(4)),
                "other text, taken" to
                    similarity(text, again(page(2), 4f, 4f, light = 0.15f, noise = 4f)),
                "few lines" to similarity(text, page(5, lines = 3)),
                "picture below" to similarity(text, page(6, picture = 1)),
                "picture above" to similarity(text, page(7, picture = 2)),
                "picture and picture" to similarity(page(6, picture = 1), page(8, picture = 1)),
                "few lines and few lines" to similarity(page(5, lines = 3), page(9, lines = 3)),
                "few lines and the title only" to
                    similarity(page(5, lines = 3), page(9, lines = 0)),
            )
        for ((name, alike) in cases) {
            println("different, %s: %.3f".format(name, alike))
            assertTrue("$name $alike", alike < PageQuality.SAME)
        }
    }

    @Test
    fun emptyPagesAreNotTheSame() {
        val empty = FloatArray(width * height) { 235f }
        assertEquals(0.0, similarity(empty, empty), 1e-9)
    }

    @Test
    fun scalingKeepsTheMean() {
        val g = page(1)
        val small = PageQuality.scaled(g, width, height, 9, 8)
        assertEquals(g.average(), small.average(), 0.5)
    }

    @Test
    fun marks() {
        val text = print(page(1))
        val other = print(page(2))
        val sharp = PageQuality.Measure(500.0, text)
        val blurry = PageQuality.Measure(20.0, text)
        val sharpOther = PageQuality.Measure(500.0, other)
        val blurryOther = PageQuality.Measure(20.0, other)
        assertNull(PageQuality.mark(null, sharp, 1))
        assertNull(PageQuality.mark(sharp, null, 0))
        assertNull(PageQuality.mark(sharp, sharpOther, 1))
        assertEquals(PageQuality.Mark.Blurry, PageQuality.mark(blurry, null, 0))
        assertEquals(PageQuality.Mark.Same(2), PageQuality.mark(sharp, sharp, 2))
        // Another page: not the same; blurry.
        assertEquals(PageQuality.Mark.Blurry, PageQuality.mark(blurryOther, sharp, 1))
        // The same page wins over blurry.
        assertEquals(PageQuality.Mark.Same(1), PageQuality.mark(blurry, sharp, 1))
        // A page of a PDF is never blurry, but can be the same (spec/scanned.md).
        assertNull(PageQuality.mark(blurryOther, sharp, 1, photographed = false))
        assertNull(PageQuality.mark(blurry, null, 0, photographed = false))
        assertEquals(
            PageQuality.Mark.Same(1),
            PageQuality.mark(blurry, sharp, 1, photographed = false),
        )
    }
}
