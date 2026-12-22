package at.stefl.quire.scan

import java.io.File

/** The look of a page (spec/flow.md): the clean-up applied to it. */
enum class Look {
    /** Colour, Grey or B&W for each page by what is on it (spec/looks.md, Auto). */
    AUTO,
    COLOUR,
    GREY,
    BW,
}

/**
 * The setting File size (spec/pdf.md): the long side of a page in the PDF in pixels and the quality
 * of its JPEG (0..100). B&W pages are 1-bit images at the same long side.
 */
enum class FileSize(val side: Int, val quality: Int) {
    /** 200 dpi for A4. */
    SMALL(1654, 60),
    /** 300 dpi for A4. */
    STANDARD(2480, 70),
    BEST(2480, 90),
}

/** A point in fractions of an image (0..1), from its top left corner. */
data class Point(val x: Float, val y: Float)

/** The four corners of a page in a photo: top left, top right, bottom right, bottom left. */
data class Quad(val tl: Point, val tr: Point, val br: Point, val bl: Point) {
    val points: List<Point>
        get() = listOf(tl, tr, br, bl)

    fun with(index: Int, point: Point): Quad =
        when (index) {
            0 -> copy(tl = point)
            1 -> copy(tr = point)
            2 -> copy(br = point)
            else -> copy(bl = point)
        }

    companion object {
        /** The whole photo. */
        val WHOLE = Quad(Point(0f, 0f), Point(1f, 0f), Point(1f, 1f), Point(0f, 1f))

        /** The corners of four points in any order. */
        fun of(points: List<Point>): Quad {
            require(points.size == 4)
            val tl = points.minBy { it.x + it.y }
            val br = points.maxBy { it.x + it.y }
            val tr = points.minBy { it.y - it.x }
            val bl = points.maxBy { it.y - it.x }
            return Quad(tl, tr, br, bl)
        }
    }
}

/**
 * A page of the document being made. [source] is the photo, upright, in the app's own storage;
 * [quad] is where the page is in it (null: the whole photo, kept as is).
 */
data class Page(
    val id: String,
    val source: File,
    val quad: Quad?,
    /** True if the page finder found the page (false: "Kept as is"). */
    val found: Boolean,
    /** Quarter turns clockwise, 0..3. */
    val rotation: Int = 0,
    /** Its own look; null for the look of the document. */
    val look: Look? = null,
    /**
     * The page put under this one (spec/pages.md): both are drawn on one A4 page, this one in the
     * upper half. Its own photo, corners and turn; its look and [under] are not used.
     */
    val under: Page? = null,
    /** Drawn from a page of a PDF (spec/scanned.md): it was never photographed, so never blurry. */
    val pdf: Boolean = false,
) {
    /** The parts of the page: itself, and the page under it if there is one. */
    val parts: List<Page>
        get() = if (under == null) listOf(this) else listOf(copy(under = null), under)

    /** What the text of the page depends on: OCR is done again when it changes. */
    val textKey: String
        get() = "$id|$quad|$rotation" + (under?.let { "+" + it.textKey } ?: "")

    /** What its look (spec/quality.md) depends on: done again when the corners change. */
    val qualityKey: String
        get() = "$id|$quad"

    fun lookIn(documentLook: Look): Look = look ?: documentLook

    /** What its look Auto depends on: chosen again when the corners change. */
    val autoKey: String
        get() = qualityKey
}
