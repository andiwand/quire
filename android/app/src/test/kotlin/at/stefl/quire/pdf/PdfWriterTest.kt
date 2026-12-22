package at.stefl.quire.pdf

import at.stefl.quire.TextLine
import at.stefl.quire.scan.ScannedLook
import java.awt.Color
import java.awt.Font
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.imageio.ImageIO
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject
import org.apache.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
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
        return PdfPage(jpeg(620, 877), 620, 877, PdfImage.COLOUR, width, height, lines)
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
                        page = pages::get,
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

    /** A PDF of the one [page]. */
    private fun pdf(page: PdfPage): ByteArray =
        ByteArrayOutputStream()
            .also { PdfWriter.write(1, PdfInfo("Test", "1.0.0", created), it) { page } }
            .toByteArray()

    /** The pixels of [image], one byte each. */
    private fun greyBytes(image: BufferedImage): ByteArray {
        val grey = BufferedImage(image.width, image.height, BufferedImage.TYPE_BYTE_GRAY)
        grey.createGraphics().apply { drawImage(image, 0, 0, null) }.dispose()
        return (grey.raster.dataBuffer as java.awt.image.DataBufferByte).data
    }

    @Test
    fun aBlackAndWhitePageIsOneBitAPixel() {
        // 11 pixels wide, so each row is padded; a black pixel at a few known places.
        val width = 11
        val height = 3
        val grey = ByteArray(width * height) { 255.toByte() }
        val black = listOf(0 to 0, 7 to 0, 8 to 1, 10 to 2)
        for ((x, y) in black) grey[y * width + x] = 0
        val bits = PdfWriter.packBits(grey, width, height)
        assertEquals(2 * height, bits.size)
        assertEquals(0x7e, bits[0].toInt() and 0xff)

        val (w, h) = PdfWriter.pageSize(width, height)
        val bytes = pdf(PdfPage(bits, width, height, PdfImage.BITS, w, h, emptyList()))
        Loader.loadPDF(bytes).use { document ->
            val resources = document.getPage(0).resources
            val image = resources.getXObject(resources.xObjectNames.first()) as PDImageXObject
            assertEquals(1, image.bitsPerComponent)
            assertEquals(width, image.width)
            assertEquals(height, image.height)
            val read = image.image
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val value = read.getRGB(x, y) and 0xff
                    val expected = if (x to y in black) 0 else 255
                    assertEquals("pixel $x, $y", expected, value)
                }
            }
        }
    }

    @Test
    fun aBlackAndWhitePageOfTextIsMuchSmallerThanAJpeg() {
        // A page of A4 at 300 dpi with lines of text, black on white.
        val width = 2480
        val height = 3508
        val image = BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY)
        val g = image.createGraphics()
        g.color = Color.WHITE
        g.fillRect(0, 0, width, height)
        g.color = Color.BLACK
        g.font = Font(Font.SERIF, Font.PLAIN, 42)
        val words = "The quick brown fox jumps over the lazy dog, 12,50 EUR due by 31 January. "
        for (y in 300 until height - 300 step 60) g.drawString(words + words, 200, y)
        g.dispose()
        val grey = greyBytes(image)
        val (w, h) = PdfWriter.pageSize(width, height)

        val bits =
            pdf(
                PdfPage(
                    PdfWriter.packBits(grey, width, height),
                    width,
                    height,
                    PdfImage.BITS,
                    w,
                    h,
                    emptyList(),
                )
            )
        val jpeg = greyJpeg(image)
        val asJpeg = pdf(PdfPage(jpeg, width, height, PdfImage.GREY, w, h, emptyList()))
        println(
            "A page of text: ${asJpeg.size / 1024} KB as greyscale JPEG, ${bits.size / 1024} KB as 1-bit"
        )
        assertTrue("${bits.size} vs ${asJpeg.size}", bits.size * 4 < asJpeg.size)
    }

    /** [image] as a greyscale JPEG of quality 0.7. */
    private fun greyJpeg(image: BufferedImage): ByteArray {
        val grey = BufferedImage(image.width, image.height, BufferedImage.TYPE_BYTE_GRAY)
        grey.createGraphics().apply { drawImage(image, 0, 0, null) }.dispose()
        val writer = ImageIO.getImageWritersByFormatName("jpg").next()
        val out = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(out).use { stream ->
            writer.output = stream
            val param = writer.defaultWriteParam
            param.compressionMode = javax.imageio.ImageWriteParam.MODE_EXPLICIT
            param.compressionQuality = 0.7f
            writer.write(null, javax.imageio.IIOImage(grey, null, null), param)
        }
        writer.dispose()
        return out.toByteArray()
    }

    /**
     * A black and white page with the look of a scanner (spec/scanned.md) is still 1-bit: the
     * numbers of the look (toner, paper, grain, the shadow of the edge) keep the paper white and
     * the ink black once it is made black or white again.
     */
    @Test
    fun aScannedBlackAndWhitePageIsStillOneBit() {
        val width = 400
        val height = 566
        // Ink in a box near the middle, paper elsewhere.
        fun ink(x: Int, y: Int) = x in 100 until 300 && y in 200 until 240
        val random = java.util.Random(ScannedLook.seed("page"))
        val short = minOf(width, height)
        val grey = ByteArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var value = ScannedLook.tone(if (ink(x, y)) 0.0 else 1.0)
                // Grain only on paper; three standard deviations at most.
                if (!ink(x, y)) {
                    value += (random.nextGaussian() * ScannedLook.GRAIN).coerceIn(-0.045, 0.045)
                }
                val d = minOf(x + 0.5, y + 0.5, width - x - 0.5, height - y - 0.5)
                value *= ScannedLook.edge(d, short)
                grey[y * width + x] = (value * 255).toInt().coerceIn(0, 255).toByte()
            }
        }
        val bits = PdfWriter.packBits(grey, width, height)
        val (w, h) = PdfWriter.pageSize(width, height)
        Loader.loadPDF(pdf(PdfPage(bits, width, height, PdfImage.BITS, w, h, emptyList()))).use {
            document ->
            val resources = document.getPage(0).resources
            val image = resources.getXObject(resources.xObjectNames.first()) as PDImageXObject
            assertEquals(1, image.bitsPerComponent)
            val read = image.image
            for ((x, y) in listOf(0 to 0, width - 1 to height - 1, 50 to 50, 150 to 220)) {
                val expected = if (ink(x, y)) 0 else 255
                assertEquals("pixel $x, $y", expected, read.getRGB(x, y) and 0xff)
            }
        }
    }

    /** A PDF of a colour page with text and a 1-bit page, protected with [password] (or not). */
    private fun twoPages(password: String?): ByteArray {
        val colour = page(listOf(TextLine("Rechnung für Strom (Jänner)", 0.1f, 0.2f, 0.6f, 0.02f)))
        val width = 11
        val height = 3
        val grey = ByteArray(width * height) { 255.toByte() }
        grey[0] = 0
        grey[2 * width + 10] = 0
        val (w, h) = PdfWriter.pageSize(width, height)
        val bits =
            PdfPage(
                PdfWriter.packBits(grey, width, height),
                width,
                height,
                PdfImage.BITS,
                w,
                h,
                emptyList(),
            )
        val pages = listOf(colour, bits)
        return ByteArrayOutputStream()
            .also {
                PdfWriter.write(
                    pages.size,
                    PdfInfo("2026-12-21 Strom Jänner", "1.0.0", created),
                    it,
                    password,
                    pages::get,
                )
            }
            .toByteArray()
    }

    @Test
    fun aPasswordProtectsThePdf() {
        val bytes = twoPages("Geheim 1")
        val raw = String(bytes, Charsets.ISO_8859_1)
        // Neither the text nor the title can be read without the password.
        assertFalse("Rechnung" in raw)
        assertFalse("Strom" in raw)
        assertTrue("/AESV2" in raw)
        assertThrows(InvalidPasswordException::class.java) { Loader.loadPDF(bytes).close() }
        assertThrows(InvalidPasswordException::class.java) {
            Loader.loadPDF(bytes, "geheim 1").close()
        }

        Loader.loadPDF(bytes, "Geheim 1").use { document ->
            assertTrue(document.isEncrypted)
            assertEquals(4, document.encryption.revision)
            assertEquals(128, document.encryption.length)
            val permissions = document.currentAccessPermission
            assertTrue(permissions.canPrint())
            assertTrue(permissions.canExtractContent())
            assertFalse(permissions.isOwnerPermission)
            assertEquals("2026-12-21 Strom Jänner", document.documentInformation.title)
            assertEquals("Open Scanner 1.0.0", document.documentInformation.producer)
            assertEquals(
                2026,
                document.documentInformation.creationDate.get(java.util.Calendar.YEAR),
            )

            val stripper = PDFTextStripper()
            stripper.startPage = 1
            stripper.endPage = 1
            assertTrue("Rechnung für Strom (Jänner)" in stripper.getText(document))

            fun image(index: Int): PDImageXObject {
                val resources = document.getPage(index).resources
                return resources.getXObject(resources.xObjectNames.first()) as PDImageXObject
            }
            val jpeg = image(0).image
            assertEquals(620, jpeg.width)
            // White paper, and the dark bar of the drawing.
            assertTrue((jpeg.getRGB(5, 5) and 0xff) > 240)
            assertTrue((jpeg.getRGB(200, 95) and 0xff) < 100)
            val bits = image(1)
            assertEquals(1, bits.bitsPerComponent)
            val read = bits.image
            assertEquals(0, read.getRGB(0, 0) and 0xff)
            assertEquals(255, read.getRGB(1, 0) and 0xff)
            assertEquals(0, read.getRGB(10, 2) and 0xff)
        }
    }

    @Test
    fun withoutAPasswordThePdfIsNotEncrypted() {
        val bytes = twoPages(null)
        val raw = String(bytes, Charsets.ISO_8859_1)
        assertFalse("/Encrypt" in raw)
        assertFalse("/ID" in raw)
        Loader.loadPDF(bytes).use { document ->
            assertFalse(document.isEncrypted)
            assertEquals("2026-12-21 Strom Jänner", document.documentInformation.title)
            assertTrue("Rechnung für Strom (Jänner)" in PDFTextStripper().getText(document))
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
