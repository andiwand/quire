package at.stefl.quire.scan

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point as CvPoint
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc

/**
 * Makes the picture of a page: the perspective warp of its corners, the look, and the rotation. A
 * page that was found gets the clean-up (the shadows and the background removed); a photo kept as
 * is keeps its colours.
 */
object PageRenderer {
    /** The long side of a page in the PDF: 300 dpi for A4 (spec/pdf.md). */
    const val PDF_SIDE = 2480

    /** JPEG quality 0.7 (spec/pdf.md). */
    private const val JPEG_QUALITY = 70

    /** The page as a bitmap at most [maxSide] pixels long. */
    fun bitmap(source: Bitmap, page: Page, look: Look, maxSide: Int): Bitmap {
        val mat = render(source, page, look, maxSide)
        val bitmap = createBitmap(mat.cols(), mat.rows())
        Utils.matToBitmap(mat, bitmap)
        mat.release()
        return bitmap
    }

    /** The page as a JPEG for the PDF; B&W and Grey are greyscale JPEGs. */
    fun jpeg(source: Bitmap, page: Page, look: Look): Jpeg {
        val mat = render(source, page, look, PDF_SIDE)
        val grey = mat.channels() == 1
        if (!grey) Imgproc.cvtColor(mat, mat, Imgproc.COLOR_RGBA2BGR)
        val bytes = MatOfByte()
        Imgcodecs.imencode(
            ".jpg",
            mat,
            bytes,
            MatOfInt(Imgcodecs.IMWRITE_JPEG_QUALITY, JPEG_QUALITY),
        )
        val jpeg = Jpeg(bytes.toArray(), mat.cols(), mat.rows(), grey)
        mat.release()
        bytes.release()
        return jpeg
    }

    /** The straightened page in grey, for OCR. */
    fun greyForText(source: Bitmap, page: Page): Bitmap = bitmap(source, page, Look.GREY, PDF_SIDE)

    class Jpeg(val bytes: ByteArray, val width: Int, val height: Int, val grey: Boolean)

    /** RGBA for Colour, one channel for Grey and B&W. */
    private fun render(source: Bitmap, page: Page, look: Look, maxSide: Int): Mat {
        val rgba = Mat()
        Utils.bitmapToMat(source, rgba)
        val warped = warp(rgba, page.quad ?: Quad.WHOLE, maxSide)
        rgba.release()
        val looked = applyLook(warped, look, cleanUp = page.quad != null)
        if (looked !== warped) warped.release()
        when (page.rotation and 3) {
            1 -> Core.rotate(looked, looked, Core.ROTATE_90_CLOCKWISE)
            2 -> Core.rotate(looked, looked, Core.ROTATE_180)
            3 -> Core.rotate(looked, looked, Core.ROTATE_90_COUNTERCLOCKWISE)
        }
        return looked
    }

    /** The page straightened: its size from the lengths of its sides, at most [maxSide] long. */
    private fun warp(src: Mat, quad: Quad, maxSide: Int): Mat {
        val w = src.cols().toDouble()
        val h = src.rows().toDouble()
        val p = quad.points.map { CvPoint(it.x * w, it.y * h) }
        val width =
            max(hypot(p[1].x - p[0].x, p[1].y - p[0].y), hypot(p[2].x - p[3].x, p[2].y - p[3].y))
        val height =
            max(hypot(p[3].x - p[0].x, p[3].y - p[0].y), hypot(p[2].x - p[1].x, p[2].y - p[1].y))
        val scale = minOf(1.0, maxSide / max(width, height))
        val outW = (width * scale).roundToInt().coerceAtLeast(1)
        val outH = (height * scale).roundToInt().coerceAtLeast(1)
        val out = Mat()
        if (quad == Quad.WHOLE) {
            Imgproc.resize(
                src,
                out,
                Size(outW.toDouble(), outH.toDouble()),
                0.0,
                0.0,
                Imgproc.INTER_AREA,
            )
            return out
        }
        val from = MatOfPoint2f(*p.toTypedArray())
        val to =
            MatOfPoint2f(
                CvPoint(0.0, 0.0),
                CvPoint(outW.toDouble(), 0.0),
                CvPoint(outW.toDouble(), outH.toDouble()),
                CvPoint(0.0, outH.toDouble()),
            )
        val transform = Imgproc.getPerspectiveTransform(from, to)
        Imgproc.warpPerspective(
            src,
            out,
            transform,
            Size(outW.toDouble(), outH.toDouble()),
            Imgproc.INTER_AREA,
            Core.BORDER_REPLICATE,
        )
        transform.release()
        return out
    }

    /**
     * The looks. Colour: the paper made white and the light evened ([whiten]). Grey: the same in
     * grey. B&W: an adaptive threshold of the grey. Without [cleanUp] (a photo kept as is), Colour
     * is the photo and Grey its grey.
     */
    private fun applyLook(rgba: Mat, look: Look, cleanUp: Boolean): Mat {
        val colour = if (cleanUp) whiten(rgba) else rgba
        if (look == Look.COLOUR) return colour
        val grey = Mat()
        Imgproc.cvtColor(colour, grey, Imgproc.COLOR_RGBA2GRAY)
        if (colour !== rgba) colour.release()
        if (look == Look.GREY) return grey
        val block = (max(grey.cols(), grey.rows()) / 40) or 1
        val bw = Mat()
        Imgproc.adaptiveThreshold(
            grey,
            bw,
            255.0,
            Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
            Imgproc.THRESH_BINARY,
            max(block, 15),
            12.0,
        )
        grey.release()
        return bw
    }

    /**
     * The paper made the same white everywhere (spec/looks.md): each channel divided by the light
     * on the paper ([PaperLight]), then the levels: the darkest ink black, the paper white.
     */
    private fun whiten(rgba: Mat): Mat {
        val light = light(rgba)
        val grid = Mat(light.rows, light.columns, CvType.CV_32FC3)
        grid.put(0, 0, light.paper)
        val paper = Mat()
        Imgproc.resize(grid, paper, rgba.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
        grid.release()
        val papers = mutableListOf<Mat>()
        Core.split(paper, papers)
        paper.release()
        val channels = mutableListOf<Mat>()
        Core.split(rgba, channels)
        val scale = 1.0 / (PaperLight.WHITE - light.black)
        val value = Mat()
        for (i in 0 until 3) {
            channels[i].convertTo(value, CvType.CV_32F, 1 / 255.0)
            Core.divide(value, papers[i], value)
            value.convertTo(channels[i], CvType.CV_8U, 255 * scale, -255 * light.black * scale)
        }
        value.release()
        papers.forEach { it.release() }
        val out = Mat()
        Core.merge(channels, out)
        channels.forEach { it.release() }
        return out
    }

    /** The light on the paper, from a small copy of the page. */
    private fun light(rgba: Mat): PaperLight {
        val scale = minOf(1.0, PaperLight.SIDE.toDouble() / max(rgba.cols(), rgba.rows()))
        val small = Mat()
        Imgproc.resize(
            rgba,
            small,
            Size(rgba.cols() * scale, rgba.rows() * scale),
            0.0,
            0.0,
            Imgproc.INTER_AREA,
        )
        Imgproc.cvtColor(small, small, Imgproc.COLOR_RGBA2RGB)
        small.convertTo(small, CvType.CV_32FC3, 1 / 255.0)
        val rgb = FloatArray(small.cols() * small.rows() * 3)
        small.get(0, 0, rgb)
        return PaperLight.of(rgb, small.cols(), small.rows()).also { small.release() }
    }
}
