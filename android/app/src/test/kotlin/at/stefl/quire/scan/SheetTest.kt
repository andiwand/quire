package at.stefl.quire.scan

import at.stefl.quire.TextLine
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Two pages on one and one page in two (spec/pages.md), with pages drawn as sizes. */
class SheetTest {
    @Test
    fun theSheetIsA4AtTheSizeOfThePdf() {
        assertEquals(1754 to 2480, Sheet.size(FileSize.STANDARD.side))
        assertEquals(1169 to 1654, Sheet.size(FileSize.SMALL.side))
    }

    @Test
    fun aCardFrontAndBackAreDrawnAtTheRealSize() {
        val side = FileSize.STANDARD.side
        val perMm = side / 297.0
        // A photo of a card, straightened: 1000 × 631 px (85.6 × 54 mm).
        val front = Sheet.place(1000, 631, 0, side)
        val back = Sheet.place(1000, 631, 1, side)
        for (box in listOf(front, back)) {
            assertEquals(85.6 * perMm, box.width.toDouble(), 1.0)
            assertEquals(54.0 * perMm, box.height.toDouble(), 1.0)
            // Centred across.
            assertEquals((1754 - box.width - box.left).toDouble(), box.left.toDouble(), 1.0)
        }
        // Centred in the upper and the lower half.
        assertEquals(side / 4.0, front.top + front.height / 2.0, 1.0)
        assertEquals(side * 3 / 4.0, back.top + back.height / 2.0, 1.0)
        // The same at the small file size: the size in mm does not change.
        val small = Sheet.place(1000, 631, 0, FileSize.SMALL.side)
        assertEquals(85.6 * FileSize.SMALL.side / 297.0, small.width.toDouble(), 1.0)
    }

    @Test
    fun anUprightCardStaysUpright() {
        val box = Sheet.place(631, 1000, 0, 2970)
        assertEquals(540, box.width)
        assertEquals(856, box.height)
    }

    @Test
    fun onlyTheAspectOfACardIsACard() {
        assertTrue(Sheet.isCard(1450, 1000))
        assertTrue(Sheet.isCard(1000, 1750))
        assertFalse(Sheet.isCard(1440, 1000))
        assertFalse(Sheet.isCard(1760, 1000))
        // A receipt, an A4 page.
        assertFalse(Sheet.isCard(300, 1000))
        assertFalse(Sheet.isCard(1000, 1414))
    }

    @Test
    fun anyOtherPartFitsItsHalfWithMargins() {
        val side = 2970 // 10 px per mm
        // A long receipt: as high as the half without its margins (128.5 mm).
        val receipt = Sheet.place(400, 1000, 1, side)
        assertEquals(1285, receipt.height)
        assertEquals(514, receipt.width)
        assertEquals(1485 + 100, receipt.top)
        // A wide strip: as wide as the page without its margins (190 mm).
        val strip = Sheet.place(1000, 100, 0, side)
        assertEquals(1900, strip.width)
        assertEquals(100, strip.left)
        // A small part is scaled up.
        val a4 = Sheet.place(70, 99, 0, side)
        assertEquals(1285, a4.height)
        assertEquals(100, a4.top)
    }

    @Test
    fun theTextOfAPartIsWhereItIsDrawn() {
        val box = Box(100, 200, 500, 300)
        val lines = Sheet.lines(listOf(TextLine("Name", 0.1f, 0.5f, 0.4f, 0.1f)), box, 1000, 2000)
        val line = lines.single()
        assertEquals(0.15f, line.left, 1e-6f)
        assertEquals(0.175f, line.top, 1e-6f)
        assertEquals(0.2f, line.width, 1e-6f)
        assertEquals(0.015f, line.height, 1e-6f)
        assertEquals("Name", line.text)
    }

    @Test
    fun theLookOfBothPartsIsTheRichest() {
        assertEquals(Look.COLOUR, Sheet.look(listOf(Look.BW, Look.COLOUR)))
        assertEquals(Look.GREY, Sheet.look(listOf(Look.GREY, Look.BW)))
        assertEquals(Look.BW, Sheet.look(listOf(Look.BW, Look.BW)))
    }

    private val spread =
        Quad(Point(0.1f, 0.2f), Point(0.9f, 0.25f), Point(0.85f, 0.8f), Point(0.12f, 0.75f))

    private fun near(a: Point, b: Point) = abs(a.x - b.x) < 1e-6f && abs(a.y - b.y) < 1e-6f

    @Test
    fun aSpreadIsSplitAtTheMiddleOfItsTopAndBottom() {
        val (left, right) = Sheet.halves(spread, 0)
        val top = Point(0.5f, 0.225f)
        val bottom = Point(0.485f, 0.775f)
        assertEquals(spread.tl, left.tl)
        assertEquals(spread.bl, left.bl)
        assertTrue(near(top, left.tr) && near(bottom, left.br))
        // The two halves meet at the middle.
        assertEquals(left.tr, right.tl)
        assertEquals(left.br, right.bl)
        assertEquals(spread.tr, right.tr)
        assertEquals(spread.br, right.br)
    }

    @Test
    fun aTurnedSpreadIsSplitAsItIsShown() {
        // Upside down: the left half shown is the right half of the photo.
        val (left2, right2) = Sheet.halves(spread, 2)
        assertEquals(spread.tr, left2.tr)
        assertEquals(spread.tl, right2.tl)
        // Turned clockwise: the left half shown is the bottom of the photo.
        val (left1, right1) = Sheet.halves(spread, 1)
        assertEquals(spread.bl, left1.bl)
        assertEquals(spread.tl, right1.tl)
        assertEquals(left1.tl, right1.bl)
        assertEquals(left1.tr, right1.br)
        // Turned counter-clockwise: the left half shown is the top of the photo.
        val (left3, _) = Sheet.halves(spread, 3)
        assertEquals(spread.tl, left3.tl)
        assertTrue(near(left3.bl, Point(0.11f, 0.475f)))
    }

    @Test
    fun onlyAWidePageCanBeSplit() {
        val page = Quad(Point(0.1f, 0.1f), Point(0.9f, 0.1f), Point(0.9f, 0.6f), Point(0.1f, 0.6f))
        // 800 × 500 px in a square photo of 1000 px.
        assertTrue(Sheet.isWide(page, 1000, 1000, 0))
        assertFalse(Sheet.isWide(page, 1000, 1000, 1))
        // In a tall photo the same fractions are high.
        assertFalse(Sheet.isWide(page, 1000, 2000, 0))
        assertTrue(Sheet.isWide(page, 1000, 2000, 3))
    }
}
