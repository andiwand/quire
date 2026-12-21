package at.stefl.quire.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import kotlin.math.max

/** Reads photos (from the camera or the photo picker) upright and not larger than needed. */
object Photos {
    /** The long side a photo is kept at: enough for a page of 2480 pixels after the warp. */
    const val MAX_SIDE = 3200

    fun decode(context: Context, uri: Uri): Bitmap =
        decode(ImageDecoder.createSource(context.contentResolver, uri))

    fun decode(file: File): Bitmap = decode(ImageDecoder.createSource(file))

    /** ImageDecoder applies the EXIF orientation, so the photo is upright. */
    private fun decode(source: ImageDecoder.Source): Bitmap =
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                // Software memory: OpenCV reads the pixels.
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val long = max(info.size.width, info.size.height)
                if (long > MAX_SIDE) {
                    val scale = MAX_SIDE.toFloat() / long
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt(),
                        (info.size.height * scale).toInt(),
                    )
                }
            }
            .let {
                if (it.config == Bitmap.Config.ARGB_8888) it
                else it.copy(Bitmap.Config.ARGB_8888, false)
            }

    /** Keeps [bitmap] as the source of a page. */
    fun save(bitmap: Bitmap, file: File) {
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    }
}
