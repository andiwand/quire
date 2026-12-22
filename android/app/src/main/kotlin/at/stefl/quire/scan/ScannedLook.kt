package at.stefl.quire.scan

import java.util.Random
import kotlin.math.max
import kotlin.math.min

/**
 * The numbers of the look of a scanner (spec/scanned.md, Scanned), without OpenCV so they can be
 * tested: the seed of a page, its tilt, the blur of the toner, the tone of a pixel and the shadow
 * of the lid along the edges. [PageRenderer] applies them to the picture of the page.
 */
object ScannedLook {
    /** The smallest and the largest tilt, in degrees. */
    const val MIN_ANGLE = 0.2
    const val MAX_ANGLE = 0.6

    /** The blur of the toner in pixels at [REFERENCE_SIDE] pixels on the long side. */
    const val BLUR = 0.6
    const val REFERENCE_SIDE = 2480

    /** The contrast raised around the middle grey. */
    const val CONTRAST = 1.15

    /** The white of a scanner's paper. */
    const val PAPER = 0.96

    /** The standard deviation of the grain, in grey (0..1). */
    const val GRAIN = 0.015

    /** How much darker the edge is, and over which part of the short side it fades. */
    const val EDGE = 0.08
    const val EDGE_WIDTH = 0.015

    /**
     * The seed of the page [id]: FNV-1a over its characters, so the same page always looks the
     * same.
     */
    fun seed(id: String): Long {
        var hash = -0x340d631b7bdddcdbL // 14695981039346656037
        for (c in id) {
            hash = hash xor c.code.toLong()
            hash *= 0x100000001b3L
        }
        return hash
    }

    /** The tilt for [seed] in degrees: between [MIN_ANGLE] and [MAX_ANGLE], either way. */
    fun angle(seed: Long): Double {
        val random = Random(seed)
        val size = MIN_ANGLE + (MAX_ANGLE - MIN_ANGLE) * random.nextDouble()
        return if (random.nextBoolean()) size else -size
    }

    /** The sigma of the blur of the toner for a picture [longSide] pixels long. */
    fun blurSigma(longSide: Int): Double = BLUR * longSide / REFERENCE_SIDE

    /** Toner and paper for one value [grey] (0..1): the contrast raised, then the paper white. */
    fun tone(grey: Double): Double = ((grey - 0.5) * CONTRAST + 0.5).coerceIn(0.0, 1.0) * PAPER

    /**
     * The light at a pixel [distance] pixels from the nearest edge of a picture whose short side is
     * [shortSide] pixels: [1 - EDGE] at the edge, rising in a straight line to 1 at [EDGE_WIDTH] of
     * the short side.
     */
    fun edge(distance: Double, shortSide: Int): Double {
        val width = edgeWidth(shortSide)
        if (width <= 0.0 || distance >= width) return 1.0
        return 1 - EDGE * (1 - max(0.0, distance) / width)
    }

    /** The width of the shadow along the edges in pixels. */
    fun edgeWidth(shortSide: Int): Double = EDGE_WIDTH * shortSide

    /**
     * The light of the pixels of the rectangle [left], [top], [width] × [height] of a picture of
     * [pictureWidth] × [pictureHeight] pixels, row by row: the distance of a pixel is to the
     * nearest edge, measured from the centre of the pixel.
     */
    fun edgeLight(
        pictureWidth: Int,
        pictureHeight: Int,
        left: Int,
        top: Int,
        width: Int,
        height: Int,
    ): FloatArray {
        val short = min(pictureWidth, pictureHeight)
        val out = FloatArray(width * height)
        for (y in 0 until height) {
            val py = top + y + 0.5
            val dy = min(py, pictureHeight - py)
            for (x in 0 until width) {
                val px = left + x + 0.5
                val d = min(dy, min(px, pictureWidth - px))
                out[y * width + x] = edge(d, short).toFloat()
            }
        }
        return out
    }
}
