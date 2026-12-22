package at.stefl.quire.scan

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The look at a page after it was added (spec/quality.md): how sharp it is and its print, so a
 * blurry page and a page taken twice can be marked. Pure Kotlin on the grey of the straightened
 * page (0..255), so the numbers are those of the iOS app (PageQuality.swift).
 */
object PageQuality {
    /** The long side the page is scaled to for the sharpness. */
    const val SIDE = 1000

    /** The part left out on each side: the edge of the page and the table are not looked at. */
    private const val MARGIN = 0.05

    /** A page below this sharpness may be blurry. */
    const val BLURRY = 100.0

    /** A page whose print is at least this similar to the page before may be the same page. */
    const val SAME = 0.6

    /** The size of the print: cells across and down. */
    const val PRINT_WIDTH = 96
    const val PRINT_HEIGHT = 128

    /** The print is compared in tiles: across and down. */
    private const val TILES_ACROSS = 3
    private const val TILES_DOWN = 4

    /** How far a tile is moved to find its best match, in cells (±23 px at 1000 px). */
    private const val SHIFT = 3

    /** A tile of a print with less spread (standard deviation) than this is empty. */
    private const val EMPTY = 0.01

    /** What the look found: the sharpness and the print ([PRINT_WIDTH] × [PRINT_HEIGHT]). */
    class Measure(val sharpness: Double, val print: FloatArray)

    /** A mark of a page on Pages and One page. */
    sealed interface Mark {
        data object Blurry : Mark

        /** The same as the page [number] (1-based), the page before it. */
        data class Same(val number: Int) : Mark
    }

    /** The measure of a page of [width] × [height] pixels, [grey] one float (0..255) each. */
    fun measure(grey: FloatArray, width: Int, height: Int) =
        Measure(sharpness(grey, width, height), print(grey, width, height))

    /**
     * The variance of the Laplacian (0 1 0 / 1 -4 1 / 0 1 0) of the page scaled to [side] pixels on
     * the long side (area average), without the outer 5 % on each side.
     */
    fun sharpness(grey: FloatArray, width: Int, height: Int, side: Int = SIDE): Double {
        require(grey.size == width * height)
        val scale = side.toDouble() / max(width, height)
        val w = max(3, (width * scale).roundToInt())
        val h = max(3, (height * scale).roundToInt())
        val g = scaled(grey, width, height, w, h)
        val x0 = max(1, (w * MARGIN).roundToInt())
        val y0 = max(1, (h * MARGIN).roundToInt())
        val x1 = min(w - 1, w - x0)
        val y1 = min(h - 1, h - y0)
        var sum = 0.0
        var squares = 0.0
        var n = 0
        for (y in y0 until y1) for (x in x0 until x1) {
            val i = y * w + x
            val l = (g[i - w] + g[i + w] + g[i - 1] + g[i + 1] - 4 * g[i]).toDouble()
            sum += l
            squares += l * l
            n++
        }
        if (n == 0) return 0.0
        val mean = sum / n
        return squares / n - mean * mean
    }

    /**
     * The print of a page: its grey divided by the light on the paper ([PaperLight], as the looks
     * do, spec/looks.md), so the light does not matter; scaled to [PRINT_WIDTH] × [PRINT_HEIGHT]
     * (area average); smoothed twice with 1 2 1 each way; minus itself smoothed 8 times more, so
     * only the shapes of the text and the edges are left, not the layout of the page.
     */
    fun print(grey: FloatArray, width: Int, height: Int): FloatArray {
        require(grey.size == width * height)
        val scale = min(1.0, PaperLight.SIDE.toDouble() / max(width, height))
        val w = max(1, (width * scale).roundToInt())
        val h = max(1, (height * scale).roundToInt())
        val small = scaled(grey, width, height, w, h)
        val values = FloatArray(w * h) { small[it] / 255f }
        val light = PaperLight.of(FloatArray(w * h * 3) { values[it / 3] }, w, h)
        val even =
            FloatArray(w * h) {
                light.even(values[it], (it % w + 0.5f) / w, (it / w + 0.5f) / h, 0)
            }
        var print = scaled(even, w, h, PRINT_WIDTH, PRINT_HEIGHT)
        repeat(2) { print = smoothed(print) }
        var background = print
        repeat(8) { background = smoothed(background) }
        return FloatArray(print.size) { print[it] - background[it] }
    }

    /**
     * How alike two prints are, -1..1: the print is cut into [TILES_ACROSS] × [TILES_DOWN] tiles;
     * each tile that is not empty in one of them is matched (Pearson correlation) against the other
     * print moved by up to [SHIFT] cells each way, the best of these counts; the result is the
     * worst tile. Two pages without anything on them are not alike (0).
     */
    fun similarity(a: FloatArray, b: FloatArray): Double {
        require(a.size == PRINT_WIDTH * PRINT_HEIGHT && b.size == a.size)
        val w = PRINT_WIDTH
        val h = PRINT_HEIGHT
        var worst = Double.MAX_VALUE
        for (ty in 0 until TILES_DOWN) for (tx in 0 until TILES_ACROSS) {
            val x0 = tx * w / TILES_ACROSS
            val x1 = (tx + 1) * w / TILES_ACROSS
            val y0 = ty * h / TILES_DOWN
            val y1 = (ty + 1) * h / TILES_DOWN
            if (spread(a, x0, y0, x1, y1) < EMPTY && spread(b, x0, y0, x1, y1) < EMPTY) continue
            var best = -1.0
            for (dy in -SHIFT..SHIFT) for (dx in -SHIFT..SHIFT) {
                var sa = 0.0
                var sb = 0.0
                var aa = 0.0
                var bb = 0.0
                var ab = 0.0
                var n = 0
                for (y in max(y0, -dy) until min(y1, h - dy)) {
                    for (x in max(x0, -dx) until min(x1, w - dx)) {
                        val p = a[y * w + x].toDouble()
                        val q = b[(y + dy) * w + x + dx].toDouble()
                        sa += p
                        sb += q
                        aa += p * p
                        bb += q * q
                        ab += p * q
                        n++
                    }
                }
                val va = aa / n - (sa / n) * (sa / n)
                val vb = bb / n - (sb / n) * (sb / n)
                val r =
                    if (va <= 1e-12 || vb <= 1e-12) 0.0
                    else (ab / n - sa / n * sb / n) / sqrt(va * vb)
                best = max(best, r)
            }
            worst = min(worst, best)
        }
        return if (worst == Double.MAX_VALUE) 0.0 else worst
    }

    /** Whether the pages of two prints may be the same page. */
    fun same(a: FloatArray, b: FloatArray) = similarity(a, b) >= SAME

    /** The standard deviation of a tile of a print. */
    private fun spread(p: FloatArray, x0: Int, y0: Int, x1: Int, y1: Int): Double {
        var s = 0.0
        var ss = 0.0
        for (y in y0 until y1) for (x in x0 until x1) {
            val v = p[y * PRINT_WIDTH + x].toDouble()
            s += v
            ss += v * v
        }
        val n = ((x1 - x0) * (y1 - y0)).toDouble()
        return sqrt(max(0.0, ss / n - (s / n) * (s / n)))
    }

    /** A print smoothed with 1 2 1 across and down, the edges repeated. */
    private fun smoothed(p: FloatArray): FloatArray {
        val w = PRINT_WIDTH
        val h = PRINT_HEIGHT
        val across = FloatArray(p.size)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w
            across[i + x] = (p[i + max(0, x - 1)] + 2 * p[i + x] + p[i + min(w - 1, x + 1)]) / 4
        }
        return FloatArray(p.size) {
            val x = it % w
            val y = it / w
            (across[max(0, y - 1) * w + x] + 2 * across[it] + across[min(h - 1, y + 1) * w + x]) / 4
        }
    }

    /**
     * The mark of a page with [measure], after a page with [before] (null: none, or not looked at;
     * its number is [beforeNumber]). The same page wins over blurry: Delete is the better help. A
     * page that was never photographed ([photographed] false: a page of a PDF) is never blurry.
     */
    fun mark(
        measure: Measure?,
        before: Measure?,
        beforeNumber: Int,
        photographed: Boolean = true,
    ): Mark? =
        when {
            measure == null -> null
            before != null && same(measure.print, before.print) -> Mark.Same(beforeNumber)
            photographed && measure.sharpness < BLURRY -> Mark.Blurry
            else -> null
        }

    /** [grey] scaled to [w] × [h] by the area average: each pixel the mean of what it covers. */
    fun scaled(grey: FloatArray, width: Int, height: Int, w: Int, h: Int): FloatArray {
        if (w == width && h == height) return grey
        val xs = spans(width, w)
        val ys = spans(height, h)
        // Across first, then down.
        val across = FloatArray(w * height)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until w) {
                val span = xs[x]
                var v = 0f
                for (k in span.indices) v += grey[row + span.first + k] * span.weights[k]
                across[y * w + x] = v
            }
        }
        val out = FloatArray(w * h)
        for (y in 0 until h) {
            val span = ys[y]
            for (x in 0 until w) {
                var v = 0f
                for (k in span.indices) v += across[(span.first + k) * w + x] * span.weights[k]
                out[y * w + x] = v
            }
        }
        return out
    }

    private class Span(val first: Int, val weights: FloatArray) {
        val indices
            get() = weights.indices
    }

    /** For each of [to] pixels, the source pixels of [from] it covers and how much (sum 1). */
    private fun spans(from: Int, to: Int): Array<Span> {
        val step = from.toDouble() / to
        return Array(to) { i ->
            val start = i * step
            val end = (i + 1) * step
            val first = start.toInt()
            val last = min(from - 1, kotlin.math.ceil(end).toInt() - 1)
            val weights =
                FloatArray(last - first + 1) { k ->
                    val p = first + k
                    ((min(end, p + 1.0) - max(start, p.toDouble())) / step).toFloat()
                }
            Span(first, weights)
        }
    }
}
