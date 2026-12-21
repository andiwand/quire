package at.stefl.quire.scan

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import at.stefl.quire.TextLine
import at.stefl.quire.pdf.PdfInfo
import at.stefl.quire.pdf.PdfPage
import at.stefl.quire.pdf.PdfWriter
import java.io.File
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/**
 * The work on pages: a photo becomes a page (kept in [workDir], the page found), pictures of pages
 * for the screens, the text, and the PDF. The heavy work runs off the main thread.
 */
class Scanner(context: Context, private val workDir: File) {
    private val reader = TextReader(context)

    /** OCR runs on one thread: Tesseract is not thread-safe, and one page at a time is enough. */
    private val textThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    /** The last photos read: the screens of one page ask for the same photo several times. */
    private val sources = LruCache<String, Bitmap>(2)

    /** Pictures of pages for the screens, by page, look and size; 48 MB. */
    private val pictures =
        object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap) = value.byteCount
        }

    /** A page from a photo of the photo picker or a share. */
    suspend fun addPhoto(uri: Uri, context: Context): Page =
        withContext(Dispatchers.Default) { addPhoto(Photos.decode(context, uri)) }

    /** A page from a photo of the camera. */
    suspend fun addPhoto(file: File): Page =
        withContext(Dispatchers.Default) { addPhoto(Photos.decode(file)).also { file.delete() } }

    /** Keeps [photo] in the work folder and finds the page in it. */
    fun addPhoto(photo: Bitmap): Page {
        val id = UUID.randomUUID().toString()
        val file = File(workDir, "$id.jpg")
        Photos.save(photo, file)
        sources.put(file.path, photo)
        val quad = find(photo)
        return Page(id = id, source = file, quad = quad, found = quad != null)
    }

    /** The page in [photo], or null. */
    private fun find(photo: Bitmap): Quad? {
        val rgba = Mat()
        Utils.bitmapToMat(photo, rgba)
        Imgproc.cvtColor(rgba, rgba, Imgproc.COLOR_RGBA2GRAY)
        return PageFinder.find(rgba).also { rgba.release() }
    }

    /** The photo of [page], upright. */
    suspend fun source(page: Page): Bitmap = withContext(Dispatchers.IO) { load(page) }

    private fun load(page: Page): Bitmap =
        sources.get(page.source.path)
            ?: Photos.decode(page.source).also { sources.put(page.source.path, it) }

    /** Finds the page in the photo of [page] again (Adjust corners, Detect again). */
    suspend fun detect(page: Page): Quad? = withContext(Dispatchers.Default) { find(load(page)) }

    /** The look Auto picks for [page] (spec/looks.md); Colour for a photo kept as is. */
    suspend fun autoLook(page: Page): Look {
        if (page.quad == null) return Look.COLOUR
        val source = source(page)
        return withContext(Dispatchers.Default) { PageRenderer.autoLook(source, page) }
    }

    /** The page as it will be in the PDF, at most [side] pixels long. */
    suspend fun picture(page: Page, look: Look, side: Int): Bitmap {
        val key = "${page.id}|${page.quad}|${page.rotation}|$look|$side"
        pictures.get(key)?.let {
            return it
        }
        val source = source(page)
        return withContext(Dispatchers.Default) {
            PageRenderer.bitmap(source, page, look, side).also { pictures.put(key, it) }
        }
    }

    /**
     * How sharp [page] is and its print (spec/quality.md); null for a photo kept as is, which is
     * not marked.
     */
    suspend fun measure(page: Page): PageQuality.Measure? {
        val quad = page.quad ?: return null
        val source = source(page)
        return withContext(Dispatchers.Default) {
            val grey = PageRenderer.greyPage(source, quad)
            PageQuality.measure(grey.pixels, grey.width, grey.height)
        }
    }

    /** The text of [page], read in [languages]. */
    suspend fun readText(page: Page, languages: Set<String>): List<TextLine> {
        val source = source(page)
        return withContext(textThread) {
            val grey = PageRenderer.greyForText(source, page)
            reader.read(grey, languages).also { grey.recycle() }
        }
    }

    /**
     * Writes the PDF of [pages] in [looks], the look of each (Auto already picked); [texts] has the
     * text of each page by [Page.textKey]. One page is made at a time, so a long document does not
     * hold all its pictures.
     */
    fun writePdf(
        pages: List<Page>,
        looks: List<Look>,
        size: FileSize,
        texts: Map<String, List<TextLine>>,
        info: PdfInfo,
        out: OutputStream,
    ) =
        PdfWriter.write(pages.size, info, out) { i ->
            val page = pages[i]
            val image = PageRenderer.image(load(page), page, looks[i], size)
            val (width, height) = PdfWriter.pageSize(image.width, image.height)
            PdfPage(
                image.bytes,
                image.width,
                image.height,
                image.kind,
                width,
                height,
                texts[page.textKey].orEmpty(),
            )
        }

    /** Ends the text reader; the scanner is not used after this. */
    fun close() {
        textThread.executor.execute(reader::close)
        textThread.close()
    }

    /** Removes the photo of a page that is gone from the document. */
    fun delete(page: Page) {
        sources.remove(page.source.path)
        page.source.delete()
    }
}
