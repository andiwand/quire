package at.stefl.quire.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import java.io.File
import java.io.FileNotFoundException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * PDFs from Files or a share (spec/scanned.md): each page drawn at [SIDE] pixels on the long side
 * on white, at most [MAX_PAGES] pages.
 */
object PdfImport {
    /** The long side of a page drawn from a PDF: 300 dpi for A4. */
    const val SIDE = 2480

    /** At most this many pages are taken from one PDF. */
    const val MAX_PAGES = 100

    /** A PDF with a password: it is not opened. */
    class LockedException : Exception("The PDF is locked.")

    /** The pages of a PDF: [total], of which [taken] are taken. */
    data class Count(val total: Int) {
        val taken: Int
            get() = minOf(total, MAX_PAGES)

        /** True if pages were left out. */
        val cut: Boolean
            get() = total > MAX_PAGES
    }

    /** True if [uri] is a PDF: its type says so, or it starts with "%PDF". */
    fun isPdf(context: Context, uri: Uri): Boolean {
        val type = context.contentResolver.getType(uri)
        if (type == "application/pdf") return true
        if (type != null && type.startsWith("image/")) return false
        val head = ByteArray(5)
        val read =
            context.contentResolver.openInputStream(uri)?.use { it.readNBytesCompat(head) } ?: 0
        return read == 5 && String(head, Charsets.ISO_8859_1) == "%PDF-"
    }

    private fun java.io.InputStream.readNBytesCompat(buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val n = read(buffer, total, buffer.size - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    /**
     * Copies the PDF at [uri] to [file]: the renderer needs a file it can seek in, which a share
     * does not always give.
     */
    fun copy(context: Context, uri: Uri, file: File) {
        file.parentFile?.mkdirs()
        val input =
            context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException("$uri")
        input.use { from -> file.outputStream().use { from.copyTo(it) } }
    }

    /** Opens the PDF [file]; throws [LockedException] if it has a password. */
    fun open(file: File): Document {
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer =
            try {
                PdfRenderer(descriptor)
            } catch (e: SecurityException) {
                descriptor.close()
                throw LockedException()
            } catch (e: Exception) {
                descriptor.close()
                throw e
            }
        return Document(renderer, descriptor)
    }

    /** An open PDF: its pages are drawn one at a time. */
    class Document(
        private val renderer: PdfRenderer,
        private val descriptor: ParcelFileDescriptor,
    ) {
        val count = Count(renderer.pageCount)

        /** The page [index] at [SIDE] pixels on the long side, on white. */
        fun render(index: Int): Bitmap {
            val page = renderer.openPage(index)
            try {
                val scale = SIDE.toFloat() / max(page.width, page.height)
                val width = (page.width * scale).roundToInt().coerceAtLeast(1)
                val height = (page.height * scale).roundToInt().coerceAtLeast(1)
                val bitmap = createBitmap(width, height)
                // A PDF page has no background of its own: white behind it, as paper.
                bitmap.eraseColor(Color.WHITE)
                val matrix =
                    Matrix().apply {
                        setScale(width / page.width.toFloat(), height / page.height.toFloat())
                    }
                page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return bitmap
            } finally {
                page.close()
            }
        }

        fun close() {
            renderer.close()
            descriptor.close()
        }
    }
}
