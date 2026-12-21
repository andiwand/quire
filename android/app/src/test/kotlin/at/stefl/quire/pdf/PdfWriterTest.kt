package at.stefl.quire.pdf

import at.stefl.quire.TextLine
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.imageio.ImageIO
import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfWriterTest {
    /** A page drawn in the test: white with a dark bar where the text is. */
    private fun jpeg(width: Int, height: Int): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color.WHITE
        g.fillRect(0, 0, width, height)
        g.color = Color.DARK_GRAY
        g.fillRect(width / 10, height / 10, width / 2, height / 30)
        g.dispose()
        return ByteArrayOutputStream().also { ImageIO.write(image, "jpg", it) }.toByteArray()
    }

    private fun page(lines: List<TextLine>): PdfPage {
        val (width, height) = PdfWriter.pageSize(620, 877)
        return PdfPage(jpeg(620, 877), 620, 877, grey = false, width, height, lines)
    }

    private val created = ZonedDateTime.of(2026, 12, 21, 18, 30, 0, 0, ZoneId.of("Europe/Vienna"))

    @Test
    fun theTextLayerCanBeReadAndSearched() {
        val first =
            page(
                listOf(
                    TextLine("Wien Energie", 0.1f, 0.1f, 0.5f, 0.035f),
                    TextLine("Rechnung für Strom (Jänner)", 0.1f, 0.2f, 0.6f, 0.02f),
                )
            )
        val second = page(listOf(TextLine("Seite zwei – 12,50 €", 0.1f, 0.5f, 0.5f, 0.02f)))
        val bytes =
            ByteArrayOutputStream()
                .also {
                    val pages = listOf(first, second)
                    PdfWriter.write(
                        pages.size,
                        PdfInfo("2026-12-21 Wien Energie", "1.0.0", created),
                        it,
                        pages::get,
                    )
                }
                .toByteArray()

        Loader.loadPDF(bytes).use { document ->
            assertEquals(2, document.numberOfPages)
            val box = document.getPage(0).mediaBox
            assertEquals(842f, box.height, 0.01f)
            assertEquals(595.4f, box.width, 0.5f)
            assertEquals("2026-12-21 Wien Energie", document.documentInformation.title)
            assertEquals("Open Scanner", document.documentInformation.creator)
            assertEquals("Open Scanner 1.0.0", document.documentInformation.producer)
            assertEquals(
                2026,
                document.documentInformation.creationDate.get(java.util.Calendar.YEAR),
            )

            val stripper = PDFTextStripper()
            stripper.startPage = 1
            stripper.endPage = 1
            val text = stripper.getText(document)
            assertTrue(text, "Wien Energie" in text)
            assertTrue(text, "Rechnung für Strom (Jänner)" in text)
            stripper.startPage = 2
            stripper.endPage = 2
            assertTrue("Seite zwei – 12,50 €" in stripper.getText(document))
        }
    }

    @Test
    fun charactersWinAnsiDoesNotHaveAreDropped() {
        assertEquals("ab", String(PdfWriter.winAnsi("a中b"), Charsets.ISO_8859_1))
    }

    @Test
    fun theLongSideIsA4() {
        assertEquals(842f to 421f, PdfWriter.pageSize(2000, 1000))
    }
}
