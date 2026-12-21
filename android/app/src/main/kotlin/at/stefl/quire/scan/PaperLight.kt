package at.stefl.quire.scan

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The light on the paper (spec/looks.md): how bright and what colour the bare paper is at each
 * place of a page. Dividing the page by it makes the paper the same white everywhere and on every
 * page, whatever the light in the room, the shadows and the white balance of the camera were.
 *
 * The paper of each cell of a grid is its brightest pixels. Cells that are not paper (a picture, a
 * coloured box) are found against a smooth fit of the light over the page and get the fit instead.
 * Pure Kotlin, on a small copy of the page; the iOS app does the same (PaperLight.swift).
 */
class PaperLight(
    /** The cells across and down. */
    val columns: Int,
    val rows: Int,
    /** The paper of each cell, row by row, as r, g, b in 0..1. */
    val paper: FloatArray,
    /** The grey of the darkest ink after dividing (spec/looks.md: the levels), 0..1. */
    val black: Float,
) {
    /**
     * The paper at a point of the page (fractions 0..1 from the top left), channel [k]: between the
     * centres of the cells it is interpolated, as a resize of the grid does.
     */
    fun paperAt(x: Float, y: Float, k: Int): Float {
        val gx = (x * columns - 0.5f).coerceIn(0f, columns - 1f)
        val gy = (y * rows - 0.5f).coerceIn(0f, rows - 1f)
        val x0 = gx.toInt()
        val y0 = gy.toInt()
        val x1 = min(x0 + 1, columns - 1)
        val y1 = min(y0 + 1, rows - 1)
        val fx = gx - x0
        val fy = gy - y0
        fun at(c: Int, r: Int) = paper[(r * columns + c) * 3 + k]
        val top = at(x0, y0) + (at(x1, y0) - at(x0, y0)) * fx
        val bottom = at(x0, y1) + (at(x1, y1) - at(x0, y1)) * fx
        return top + (bottom - top) * fy
    }

    /** A value of channel [k] at a point made even: divided by the paper, then the levels. */
    fun even(value: Float, x: Float, y: Float, k: Int): Float =
        ((value / paperAt(x, y, k) - black) / (WHITE - black)).coerceIn(0f, 1f)

    /** The grey that becomes black: the darkest 1 % of the page after dividing. */
    private fun black(rgb: FloatArray, width: Int, height: Int): Float {
        val bins = IntArray(BINS)
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            val fx = (x + 0.5f) / width
            val fy = (y + 0.5f) / height
            var grey = 0f
            for (k in 0 until 3) grey += WEIGHTS[k] * rgb[i * 3 + k] / paperAt(fx, fy, k)
            bins[(min(1f, grey) * (BINS - 1)).toInt()]++
        }
        val limit = width * height / 100
        var sum = 0
        for (bin in 0 until BINS) {
            sum += bins[bin]
            if (sum > limit) return min(MAX_BLACK, bin / (BINS - 1f))
        }
        return MAX_BLACK
    }

    companion object {
        private const val BINS = 1024
        private val WEIGHTS = floatArrayOf(0.299f, 0.587f, 0.114f)

        /** The long side of the small copy that is looked at. */
        const val SIDE = 512

        /** The paper becomes white from this grey on, after dividing. */
        const val WHITE = 0.94f

        private const val CELLS = 32
        private const val BRIGHTEST = 0.95
        private const val DARKER = 0.6f
        private const val COLOUR = 0.05f
        private const val MAX_BLACK = 0.25f

        /** The paper is never taken darker than this: a fold or a dark edge is not lit up more. */
        private const val DARKEST_PAPER = 0.15f

        /** The light of a page of [width] × [height] pixels, [rgb] three floats (0..1) each. */
        fun of(rgb: FloatArray, width: Int, height: Int): PaperLight {
            require(rgb.size == width * height * 3)
            val cell = max(4, (max(width, height) / CELLS.toFloat()).roundToInt())
            val columns = ceil(width / cell.toFloat()).toInt()
            val rows = ceil(height / cell.toFloat()).toInt()
            val cells = FloatArray(columns * rows * 3)
            val greys = FloatArray(cell * cell)
            for (row in 0 until rows) for (column in 0 until columns) {
                val x0 = column * cell
                val y0 = row * cell
                val x1 = min(width, x0 + cell)
                val y1 = min(height, y0 + cell)
                var n = 0
                for (y in y0 until y1) for (x in x0 until x1) greys[n++] = grey(rgb, y * width + x)
                val sorted = greys.copyOf(n).also { it.sort() }
                val limit = sorted[min(n - 1, (n * BRIGHTEST).toInt())]
                var r = 0f
                var g = 0f
                var b = 0f
                var m = 0
                for (y in y0 until y1) for (x in x0 until x1) {
                    val i = y * width + x
                    if (grey(rgb, i) >= limit) {
                        r += rgb[i * 3]
                        g += rgb[i * 3 + 1]
                        b += rgb[i * 3 + 2]
                        m++
                    }
                }
                val c = (row * columns + column) * 3
                cells[c] = r / m
                cells[c + 1] = g / m
                cells[c + 2] = b / m
            }
            val paper = smooth(paperOf(cells, columns, rows), columns, rows)
            for (i in paper.indices) paper[i] = max(paper[i], DARKEST_PAPER)
            val light = PaperLight(columns, rows, paper, 0f)
            return PaperLight(columns, rows, paper, light.black(rgb, width, height))
        }

        private fun grey(rgb: FloatArray, i: Int) =
            0.299f * rgb[i * 3] + 0.587f * rgb[i * 3 + 1] + 0.114f * rgb[i * 3 + 2]

        /** The cells that are paper keep their own light; the others get the fit. */
        private fun paperOf(cells: FloatArray, columns: Int, rows: Int): FloatArray {
            val count = columns * rows
            val isPaper = BooleanArray(count) { true }
            var fit: FloatArray? = null
            repeat(3) {
                fit = fit(cells, columns, rows, isPaper) ?: return@repeat
                for (i in 0 until count) isPaper[i] = looksLikePaper(cells, fit!!, i)
            }
            val smooth = fit ?: return cells
            return FloatArray(count * 3) { if (isPaper[it / 3]) cells[it] else smooth[it] }
        }

        private fun looksLikePaper(cells: FloatArray, fit: FloatArray, i: Int): Boolean {
            val cellSum = cells[i * 3] + cells[i * 3 + 1] + cells[i * 3 + 2]
            val fitSum = fit[i * 3] + fit[i * 3 + 1] + fit[i * 3 + 2]
            if (fitSum <= 0f || cellSum < DARKER * fitSum) return false
            for (k in 0 until 3) {
                if (abs(cells[i * 3 + k] / cellSum - fit[i * 3 + k] / fitSum) > COLOUR) return false
            }
            return true
        }

        /**
         * A smooth light over the page: per channel a quadratic in x and y, fitted to the cells
         * that are paper by least squares. Null if too few cells are paper.
         */
        private fun fit(
            cells: FloatArray,
            columns: Int,
            rows: Int,
            isPaper: BooleanArray,
        ): FloatArray? {
            val terms = 6
            fun basis(column: Int, row: Int): DoubleArray {
                val u = if (columns > 1) column * 2.0 / (columns - 1) - 1 else 0.0
                val v = if (rows > 1) row * 2.0 / (rows - 1) - 1 else 0.0
                return doubleArrayOf(1.0, u, v, u * u, u * v, v * v)
            }
            if (isPaper.count { it } < terms * 2) return null
            val a = Array(terms) { DoubleArray(terms) }
            val b = Array(3) { DoubleArray(terms) }
            for (row in 0 until rows) for (column in 0 until columns) {
                val i = row * columns + column
                if (!isPaper[i]) continue
                val f = basis(column, row)
                for (p in 0 until terms) {
                    for (q in 0 until terms) a[p][q] += f[p] * f[q]
                    for (k in 0 until 3) b[k][p] += f[p] * cells[i * 3 + k]
                }
            }
            val weights = Array(3) { solve(a, b[it]) ?: return null }
            val out = FloatArray(columns * rows * 3)
            for (row in 0 until rows) for (column in 0 until columns) {
                val f = basis(column, row)
                for (k in 0 until 3) {
                    out[(row * columns + column) * 3 + k] =
                        f.indices.sumOf { f[it] * weights[k][it] }.toFloat()
                }
            }
            return out
        }

        /** Solves a × w = b (Gauss with pivoting); null if a is singular. */
        private fun solve(a: Array<DoubleArray>, b: DoubleArray): DoubleArray? {
            val n = b.size
            val m = Array(n) { a[it].copyOf(n + 1).also { row -> row[n] = b[it] } }
            for (col in 0 until n) {
                val pivot = (col until n).maxBy { abs(m[it][col]) }
                if (abs(m[pivot][col]) < 1e-9) return null
                val t = m[col]
                m[col] = m[pivot]
                m[pivot] = t
                for (r in 0 until n) {
                    if (r == col) continue
                    val factor = m[r][col] / m[col][col]
                    for (c in col..n) m[r][c] -= factor * m[col][c]
                }
            }
            return DoubleArray(n) { m[it][n] / m[it][it] }
        }

        /** A 3 × 3 average, so the light has no steps between cells. */
        private fun smooth(cells: FloatArray, columns: Int, rows: Int): FloatArray {
            val out = FloatArray(cells.size)
            for (row in 0 until rows) for (column in 0 until columns) for (k in 0 until 3) {
                var sum = 0f
                var n = 0
                for (dy in -1..1) for (dx in -1..1) {
                    val r = row + dy
                    val c = column + dx
                    if (r in 0 until rows && c in 0 until columns) {
                        sum += cells[(r * columns + c) * 3 + k]
                        n++
                    }
                }
                out[(row * columns + column) * 3 + k] = sum / n
            }
            return out
        }
    }
}
