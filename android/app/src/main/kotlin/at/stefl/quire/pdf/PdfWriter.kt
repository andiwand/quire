package at.stefl.quire.pdf

import at.stefl.quire.TextLine
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.text.Normalizer
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

/**
 * One page of the PDF: an image of [imageWidth] × [imageHeight] pixels drawn over the whole page of
 * [width] × [height] points, and the [lines] of text over it, invisible. [image] is a JPEG, or for
 * [PdfImage.BITS] the rows of 1-bit pixels ([PdfWriter.packBits]).
 */
class PdfPage(
    val image: ByteArray,
    val imageWidth: Int,
    val imageHeight: Int,
    val kind: PdfImage,
    val width: Float,
    val height: Float,
    val lines: List<TextLine>,
)

/** How the image of a page is stored. */
enum class PdfImage {
    /** A colour JPEG. */
    COLOUR,
    /** A greyscale JPEG. */
    GREY,
    /** Black and white, one bit a pixel, compressed with Flate: small for a page of text. */
    BITS,
}

/** The metadata of the PDF (spec/pdf.md). */
class PdfInfo(val title: String, val version: String, val created: ZonedDateTime)

/**
 * A small writer of PDF 1.7 for scans (spec/pdf.md): each page is a JPEG (`DCTDecode`) or a 1-bit
 * image (`FlateDecode`) with an invisible text layer (render mode 3) in Helvetica with
 * WinAnsiEncoding, so the text can be searched and copied. Characters WinAnsi does not have are
 * left out of the text layer only.
 */
object PdfWriter {
    /** The long side of a page in points (A4). */
    const val LONG_SIDE = 842f

    /** The page size for an image of [width] × [height] pixels: the long side is [LONG_SIDE]. */
    fun pageSize(width: Int, height: Int): Pair<Float, Float> {
        val scale = LONG_SIDE / maxOf(width, height)
        return width * scale to height * scale
    }

    /**
     * Writes a PDF of [count] pages to [out]. [page] makes each page when it is written, so only
     * one page is in memory at a time. With a [password], the PDF is encrypted with AES
     * (spec/pdf.md): the password opens it; printing and copying are allowed once open.
     */
    fun write(
        count: Int,
        info: PdfInfo,
        out: OutputStream,
        password: String? = null,
        page: (Int) -> PdfPage,
    ) {
        val security = password?.let { PdfSecurity(it) }
        val pdf = Objects(out, security)
        // The numbers of the objects are fixed up front: 1 catalog, 2 pages, 3 font, 4 info, then
        // three per page (the page, its content, its image).
        val pageIds = List(count) { 5 + it * 3 }
        pdf.add(1, "<< /Type /Catalog /Pages 2 0 R >>")
        pdf.add(
            2,
            "<< /Type /Pages /Kids [${pageIds.joinToString(" ") { "$it 0 R" }}] " +
                "/Count $count >>",
        )
        pdf.add(
            3,
            "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>",
        )
        val date = "D:" + info.created.format(PDF_DATE) + offset(info.created)
        // The strings of the metadata are encrypted with the key of their object.
        val dateString =
            if (security == null) "($date)"
            else hex(security.encrypt(4, date.toByteArray(Charsets.ISO_8859_1)))
        fun text(s: String): String {
            val bytes = TEXT_BOM + s.toByteArray(Charsets.UTF_16BE)
            return hex(security?.encrypt(4, bytes) ?: bytes)
        }
        pdf.add(
            4,
            "<< /Title ${text(info.title)} /Creator ${text("Open Scanner")} " +
                "/Producer ${text("Open Scanner ${info.version}")} /CreationDate $dateString " +
                "/ModDate $dateString >>",
        )
        for ((i, id) in pageIds.withIndex()) {
            val page = page(i)
            pdf.add(
                id,
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${num(page.width)} ${num(page.height)}] " +
                    "/Resources << /Font << /F1 3 0 R >> /XObject << /Im1 ${id + 2} 0 R >> >> " +
                    "/Contents ${id + 1} 0 R >>",
            )
            pdf.addStream(id + 1, "/Filter /FlateDecode", deflate(content(page)))
            val image =
                "/Type /XObject /Subtype /Image /Width ${page.imageWidth} " +
                    "/Height ${page.imageHeight} "
            when (page.kind) {
                PdfImage.COLOUR ->
                    pdf.addStream(
                        id + 2,
                        image + "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode",
                        page.image,
                    )
                PdfImage.GREY ->
                    pdf.addStream(
                        id + 2,
                        image + "/ColorSpace /DeviceGray /BitsPerComponent 8 /Filter /DCTDecode",
                        page.image,
                    )
                PdfImage.BITS ->
                    pdf.addStream(
                        id + 2,
                        image + "/ColorSpace /DeviceGray /BitsPerComponent 1 /Filter /FlateDecode",
                        deflate(page.image),
                    )
            }
        }
        if (security != null) pdf.addEncrypt(5 + count * 3, security.dictionary)
        pdf.finish(root = 1, info = 4)
    }

    /** The content stream of a page: the image over the page, then the invisible text. */
    private fun content(page: PdfPage): ByteArray {
        val out = ByteArrayOutputStream()
        fun line(s: String) = out.write((s + "\n").toByteArray(Charsets.ISO_8859_1))
        line("q ${num(page.width)} 0 0 ${num(page.height)} 0 0 cm /Im1 Do Q")
        line("BT 3 Tr")
        for (textLine in page.lines) {
            val bytes = winAnsi(textLine.text.trim())
            if (bytes.isEmpty()) continue
            val boxWidth = textLine.width * page.width
            val boxHeight = textLine.height * page.height
            // The box of a line reaches from the ascender to the descender of Helvetica.
            val size = boxHeight / (ASCENT + DESCENT)
            val natural = bytes.sumOf { widthOf(it.toInt() and 0xff) } * size / 1000f
            if (natural <= 0f || size <= 0f) continue
            val baseline = page.height * (1 - textLine.top - textLine.height) + DESCENT * size
            line(
                "/F1 ${num(size)} Tf ${num(boxWidth / natural * 100)} Tz " +
                    "1 0 0 1 ${num(textLine.left * page.width)} ${num(baseline)} Tm"
            )
            out.write(literal(bytes))
            line(" Tj")
        }
        line("ET")
        return out.toByteArray()
    }

    /**
     * The rows of a black and white image of [width] × [height] pixels ([grey], one byte a pixel)
     * as 1-bit pixels: 1 is white (a byte of 128 or more), 0 black; eight pixels a byte, the first
     * in the highest bit, and each row padded to a whole byte.
     */
    fun packBits(grey: ByteArray, width: Int, height: Int): ByteArray {
        val stride = (width + 7) / 8
        val out = ByteArray(stride * height)
        for (y in 0 until height) {
            val row = y * width
            val to = y * stride
            for (x in 0 until width) {
                if (grey[row + x].toInt() and 0xff >= 128) {
                    val i = to + (x shr 3)
                    out[i] = (out[i].toInt() or (0x80 ushr (x and 7))).toByte()
                }
            }
        }
        return out
    }

    /** The text in WinAnsiEncoding; characters it does not have are dropped. */
    internal fun winAnsi(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        for (c in text) {
            val code =
                when {
                    c.code in 0x20..0x7e || c.code in 0xa0..0xff -> c.code
                    else -> WIN_ANSI_EXTRA[c] ?: continue
                }
            out.write(code)
        }
        return out.toByteArray()
    }

    /** A PDF string of [bytes]: (…) with backslash and parentheses escaped, high bytes as octal. */
    private fun literal(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write('('.code)
        for (b in bytes) {
            val c = b.toInt() and 0xff
            when {
                c == '\\'.code || c == '('.code || c == ')'.code -> {
                    out.write('\\'.code)
                    out.write(c)
                }
                c < 0x20 || c > 0x7e ->
                    out.write("\\%03o".format(c).toByteArray(Charsets.ISO_8859_1))
                else -> out.write(c)
            }
        }
        out.write(')'.code)
        return out.toByteArray()
    }

    /** The byte order mark of a text string (UTF-16BE). */
    private val TEXT_BOM = byteArrayOf(0xfe.toByte(), 0xff.toByte())

    /** A PDF string of [bytes] as hex. */
    internal fun hex(bytes: ByteArray): String =
        "<" + bytes.joinToString("") { "%02X".format(it) } + ">"

    /**
     * The width of a WinAnsi character in Helvetica (1/1000 em). Accented letters take the width of
     * their letter; that is close enough for selecting text in a line that is scaled to its box.
     */
    private fun widthOf(code: Int): Int {
        if (code in 0x20..0x7e) return HELVETICA[code - 0x20]
        val c = String(byteArrayOf(code.toByte()), Charsets.ISO_8859_1)
        val base = Normalizer.normalize(c, Normalizer.Form.NFD)[0]
        return when {
            code == 0xdf -> 611 // sharp s
            base.code in 0x20..0x7e -> HELVETICA[base.code - 0x20]
            else -> 556
        }
    }

    private fun deflate(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        DeflaterOutputStream(out, Deflater(Deflater.BEST_COMPRESSION)).use { it.write(bytes) }
        return out.toByteArray()
    }

    private fun num(value: Float): String =
        "%.2f".format(java.util.Locale.ROOT, value).trimEnd('0').trimEnd('.')

    private fun offset(time: ZonedDateTime): String {
        val seconds = time.offset.totalSeconds
        if (seconds == 0) return "Z"
        val sign = if (seconds < 0) "-" else "+"
        val minutes = kotlin.math.abs(seconds) / 60
        return "%s%02d'%02d'".format(sign, minutes / 60, minutes % 60)
    }

    private const val ASCENT = 0.718f
    private const val DESCENT = 0.207f

    private val PDF_DATE = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")

    /** The characters of WinAnsiEncoding in 0x80..0x9f. */
    private val WIN_ANSI_EXTRA =
        mapOf(
            '€' to 0x80,
            '‚' to 0x82,
            '„' to 0x84,
            '…' to 0x85,
            '‘' to 0x91,
            '’' to 0x92,
            '“' to 0x93,
            '”' to 0x94,
            '•' to 0x95,
            '–' to 0x96,
            '—' to 0x97,
            '™' to 0x99,
        )

    /** The widths of Helvetica for 0x20..0x7e (its AFM). */
    private val HELVETICA =
        intArrayOf(
            278,
            278,
            355,
            556,
            556,
            889,
            667,
            191,
            333,
            333,
            389,
            584,
            278,
            333,
            278,
            278,
            556,
            556,
            556,
            556,
            556,
            556,
            556,
            556,
            556,
            556,
            278,
            278,
            584,
            584,
            584,
            556,
            1015,
            667,
            667,
            722,
            722,
            667,
            611,
            778,
            722,
            278,
            500,
            667,
            556,
            833,
            722,
            778,
            667,
            778,
            722,
            667,
            611,
            722,
            667,
            944,
            667,
            667,
            611,
            278,
            278,
            278,
            469,
            556,
            333,
            556,
            556,
            500,
            556,
            556,
            278,
            556,
            556,
            222,
            222,
            500,
            222,
            833,
            556,
            556,
            556,
            556,
            333,
            500,
            278,
            556,
            500,
            722,
            500,
            500,
            500,
            334,
            260,
            334,
            584,
        )

    /**
     * The header: the version, then a comment of high bytes, which tells tools the file is binary.
     */
    private val HEADER =
        "%PDF-1.7\n".toByteArray(Charsets.ISO_8859_1) +
            byteArrayOf(0x25, 0xe2.toByte(), 0xe3.toByte(), 0xcf.toByte(), 0xd3.toByte(), 0x0a)

    /**
     * The objects of the file, written as they are added (in the order of their numbers), then the
     * cross-reference table.
     */
    private class Objects(target: OutputStream, private val security: PdfSecurity?) {
        private val out = CountingStream(target).apply { write(HEADER) }
        private val offsets = mutableListOf<Int>()
        private var encrypt: Int? = null

        /** Adds the encryption dictionary; it is the last object and is not encrypted itself. */
        fun addEncrypt(id: Int, dictionary: String) {
            add(id, dictionary)
            encrypt = id
        }

        fun add(id: Int, dictionary: String) {
            begin(id)
            out.write(dictionary.toByteArray(Charsets.ISO_8859_1))
            end()
        }

        fun addStream(id: Int, entries: String, plain: ByteArray) {
            val data = security?.encrypt(id, plain) ?: plain
            begin(id)
            out.write(
                "<< $entries /Length ${data.size} >>\nstream\n".toByteArray(Charsets.ISO_8859_1)
            )
            out.write(data)
            out.write("\nendstream".toByteArray(Charsets.ISO_8859_1))
            end()
        }

        private fun begin(id: Int) {
            check(id == offsets.size + 1) { "object $id out of order" }
            offsets += out.count
            out.write("$id 0 obj\n".toByteArray(Charsets.ISO_8859_1))
        }

        private fun end() = out.write("\nendobj\n".toByteArray(Charsets.ISO_8859_1))

        fun finish(root: Int, info: Int) {
            val encryption =
                if (security == null) ""
                else " /Encrypt $encrypt 0 R /ID [${hex(security.id)} ${hex(security.id)}]"
            val size = offsets.size + 1
            val xref = out.count
            val table = StringBuilder("xref\n0 $size\n0000000000 65535 f \n")
            for (offset in offsets) table.append("%010d 00000 n \n".format(offset))
            table.append(
                "trailer\n<< /Size $size /Root $root 0 R /Info $info 0 R$encryption >>\n" +
                    "startxref\n$xref\n%EOF\n"
            )
            out.write(table.toString().toByteArray(Charsets.ISO_8859_1))
            out.flush()
        }
    }

    private class CountingStream(private val target: OutputStream) : OutputStream() {
        var count = 0
            private set

        override fun write(b: Int) {
            target.write(b)
            count++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            target.write(b, off, len)
            count += len
        }

        override fun flush() = target.flush()
    }
}
