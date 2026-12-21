package at.stefl.quire.scan

import android.content.Context
import android.graphics.Bitmap
import at.stefl.quire.TextLine
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

/**
 * OCR on the phone with Tesseract and the tessdata_fast models (eng, deu) of the app's assets. Not
 * thread-safe: the caller runs it on one thread.
 */
class TextReader(private val context: Context) {
    private var api: TessBaseAPI? = null
    private var languages: String? = null

    /** The lines of [page] (a straightened page in grey), with boxes in fractions of the page. */
    fun read(page: Bitmap, languageCodes: Set<String>): List<TextLine> {
        val codes = languageCodes.filter { it in AVAILABLE }.ifEmpty { listOf("eng") }.sorted()
        val api = api(codes.joinToString("+"))
        api.setImage(page)
        // Recognises the page; the lines are read from the iterator below.
        api.getUTF8Text()
        val lines = mutableListOf<TextLine>()
        val iterator = api.resultIterator ?: return lines
        iterator.begin()
        do {
            val text = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)?.trim()
            val box = iterator.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
            if (!text.isNullOrEmpty() && box.width() > 0 && box.height() > 0) {
                lines +=
                    TextLine(
                        text = text,
                        left = box.left / page.width.toFloat(),
                        top = box.top / page.height.toFloat(),
                        width = box.width() / page.width.toFloat(),
                        height = box.height() / page.height.toFloat(),
                    )
            }
        } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE))
        iterator.delete()
        api.clear()
        return lines
    }

    /** Frees Tesseract; on the thread of [read]. */
    fun close() {
        api?.recycle()
        api = null
    }

    private fun api(languages: String): TessBaseAPI {
        api?.let { if (this.languages == languages) return it else it.recycle() }
        val dataPath = installModels()
        val created = TessBaseAPI()
        check(created.init(dataPath.absolutePath, languages)) { "Tesseract did not start" }
        created.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
        api = created
        this.languages = languages
        return created
    }

    /** Tesseract reads its models from files: they are copied from the assets once per version. */
    private fun installModels(): File {
        val root = File(context.noBackupFilesDir, "ocr")
        val dir = File(root, "tessdata")
        dir.mkdirs()
        for (code in AVAILABLE) {
            val target = File(dir, "$code.traineddata")
            val size = context.assets.openFd("tessdata/$code.traineddata").use { it.length }
            if (target.length() == size) continue
            context.assets.open("tessdata/$code.traineddata").use { input ->
                target.outputStream().use { input.copyTo(it) }
            }
        }
        return root
    }

    companion object {
        /** The models in the app: English and German. */
        val AVAILABLE = listOf("eng", "deu")
    }
}
