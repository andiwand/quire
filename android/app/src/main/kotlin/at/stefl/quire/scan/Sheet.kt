package at.stefl.quire.scan

import at.stefl.quire.TextLine
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** A box in pixels, from the top left corner. */
data class Box(val left: Int, val top: Int, val width: Int, val height: Int)

/**
 * Two pages on one, one page in two (spec/pages.md): the layout of a page with a part under it (an
 * A4 sheet, the first part in the upper half, the second in the lower half) and the halves of a
 * page split in two.
 */
object Sheet {
    const val WIDTH_MM = 210.0
    const val HEIGHT_MM = 297.0

    /** An ID card (ID-1), landscape. */
    const val CARD_WIDTH_MM = 85.6
    const val CARD_HEIGHT_MM = 54.0

    /** The margins of a part that is not a card, in its half. */
    const val MARGIN_MM = 10.0

    /** A part whose long side divided by its short side is in this range is a card. */
    const val CARD_MIN = 1.45
    const val CARD_MAX = 1.75

    /** The size of the sheet in pixels (width, height) when its long side is [side]. */
    fun size(side: Int): Pair<Int, Int> = (side * WIDTH_MM / HEIGHT_MM).roundToInt() to side

    /** True if a part of [width] × [height] pixels (after its turn) is a card. */
    fun isCard(width: Int, height: Int): Boolean {
        val ratio = max(width, height).toDouble() / minOf(width, height).coerceAtLeast(1)
        return ratio in CARD_MIN..CARD_MAX
    }

    /**
     * Where a part of [width] × [height] pixels (after its turn) is drawn on a sheet whose long
     * side is [side]: in the upper half for [half] 0, in the lower for 1, centred. A card at the
     * real size of an ID card (upright if the part is upright), anything else as large as fits in
     * its half with the margins.
     */
    fun place(width: Int, height: Int, half: Int, side: Int): Box {
        val perMm = side / HEIGHT_MM
        val halfMm = HEIGHT_MM / 2
        val (wMm, hMm) =
            if (isCard(width, height)) {
                if (width >= height) CARD_WIDTH_MM to CARD_HEIGHT_MM
                else CARD_HEIGHT_MM to CARD_WIDTH_MM
            } else {
                val scale =
                    minOf(
                        (WIDTH_MM - 2 * MARGIN_MM) / width.coerceAtLeast(1),
                        (halfMm - 2 * MARGIN_MM) / height.coerceAtLeast(1),
                    )
                width * scale to height * scale
            }
        val w = (wMm * perMm).roundToInt().coerceAtLeast(1)
        val h = (hMm * perMm).roundToInt().coerceAtLeast(1)
        val (sheetWidth, _) = size(side)
        val left = (sheetWidth - w) / 2
        val top = ((half * halfMm + (halfMm - hMm) / 2) * perMm).roundToInt()
        return Box(left, top, w, h)
    }

    /**
     * The lines of text of a part (in fractions of the part) in fractions of a sheet of
     * [sheetWidth] × [sheetHeight] pixels, where the part is drawn at [box].
     */
    fun lines(lines: List<TextLine>, box: Box, sheetWidth: Int, sheetHeight: Int): List<TextLine> =
        lines.map {
            it.copy(
                left = (box.left + it.left * box.width) / sheetWidth,
                top = (box.top + it.top * box.height) / sheetHeight,
                width = it.width * box.width / sheetWidth,
                height = it.height * box.height / sheetHeight,
            )
        }

    /**
     * True if the page at [quad] in a photo of [photoWidth] × [photoHeight] pixels is wider than
     * high after [rotation] quarter turns.
     */
    fun isWide(quad: Quad, photoWidth: Int, photoHeight: Int, rotation: Int): Boolean {
        val p = quad.points.map { Point(it.x * photoWidth, it.y * photoHeight) }
        fun length(a: Point, b: Point) = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble())
        val width = max(length(p[0], p[1]), length(p[3], p[2]))
        val height = max(length(p[0], p[3]), length(p[1], p[2]))
        return if (rotation and 1 == 0) width > height else height > width
    }

    /**
     * The corners of the two halves of a page at [quad] turned by [rotation]: the left half as it
     * is shown, then the right half. The page is cut at the middle of its top and its bottom edge
     * as shown (for a page turned a quarter, of its left and its right edge in the photo).
     */
    fun halves(quad: Quad, rotation: Int): Pair<Quad, Quad> {
        fun mid(a: Point, b: Point) = Point((a.x + b.x) / 2, (a.y + b.y) / 2)
        val (tl, tr, br, bl) = quad.points
        return if (rotation and 1 == 0) {
            val top = mid(tl, tr)
            val bottom = mid(bl, br)
            val left = Quad(tl, top, bottom, bl)
            val right = Quad(top, tr, br, bottom)
            if (rotation and 3 == 0) left to right else right to left
        } else {
            val left = mid(tl, bl)
            val right = mid(tr, br)
            val upper = Quad(tl, tr, right, left)
            val lower = Quad(left, right, br, bl)
            // Turned clockwise, the bottom of the photo is on the left.
            if (rotation and 3 == 1) lower to upper else upper to lower
        }
    }

    /**
     * The look of a page with a part under it from the looks Auto picked for its parts (spec/
     * pages.md): Colour if one is Colour, else Grey if one is Grey, else B&W.
     */
    fun look(parts: List<Look>): Look =
        when {
            Look.COLOUR in parts || Look.AUTO in parts -> Look.COLOUR
            Look.GREY in parts -> Look.GREY
            else -> Look.BW
        }
}
