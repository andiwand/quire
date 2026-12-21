package at.stefl.quire.scan

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import at.stefl.quire.pdf.PdfImage
import at.stefl.quire.pdf.PdfWriter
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
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc

/**
 * Makes the picture of a page: the perspective warp of its corners, the look, and the rotation. A
 * page that was found gets the clean-up (the shadows and the background removed); a photo kept as
 * is keeps its colours.
 */
object PageRenderer {
    /** The long side of a page for OCR: 300 dpi for A4, whatever the file size. */
    const val TEXT_SIDE = 2480

    /**
     * The page as a bitmap at most [maxSide] pixels long; [under] is the photo of the page under it
     * ([Page.under]), if it has one.
     */
    fun bitmap(
        source: Bitmap,
        page: Page,
        look: Look,
        maxSide: Int,
        under: Bitmap? = null,
    ): Bitmap {
        val mat = renderPage(source, under, page, resolve(source, under, page, look), maxSide)
        val bitmap = createBitmap(mat.cols(), mat.rows())
        Utils.matToBitmap(mat, bitmap)
        mat.release()
        return bitmap
    }

    /**
     * The page as an image for the PDF, as long and as good as [size] says: Colour a JPEG, Grey a
     * greyscale JPEG, B&W the 1-bit pixels of the threshold ([PdfWriter.packBits]).
     */
    fun image(
        source: Bitmap,
        page: Page,
        chosen: Look,
        size: FileSize,
        under: Bitmap? = null,
    ): Image {
        val look = resolve(source, under, page, chosen)
        val mat = renderPage(source, under, page, look, size.side)
        if (look == Look.BW) {
            val grey = ByteArray(mat.cols() * mat.rows())
            mat.get(0, 0, grey)
            val image =
                Image(
                    PdfWriter.packBits(grey, mat.cols(), mat.rows()),
                    mat.cols(),
                    mat.rows(),
                    PdfImage.BITS,
                )
            mat.release()
            return image
        }
        val grey = mat.channels() == 1
        if (!grey) Imgproc.cvtColor(mat, mat, Imgproc.COLOR_RGBA2BGR)
        val bytes = MatOfByte()
        Imgcodecs.imencode(
            ".jpg",
            mat,
            bytes,
            MatOfInt(Imgcodecs.IMWRITE_JPEG_QUALITY, size.quality),
        )
        val image =
            Image(
                bytes.toArray(),
                mat.cols(),
                mat.rows(),
                if (grey) PdfImage.GREY else PdfImage.COLOUR,
            )
        mat.release()
        bytes.release()
        return image
    }

    /**
     * The look Auto picks for [page] (spec/looks.md, Auto), from the small copy of the straightened
     * page that [PaperLight] looks at; a photo kept as is is Colour.
     */
    fun autoLook(source: Bitmap, page: Page): Look {
        val quad = page.quad ?: return Look.COLOUR
        val rgba = Mat()
        Utils.bitmapToMat(source, rgba)
        val warped = warp(rgba, quad, PaperLight.SIDE * 2)
        rgba.release()
        val (rgb, width, height) = small(warped)
        warped.release()
        return AutoLook.of(rgb, width, height)
    }

    /**
     * [look], or for Auto the look it picks (a caller that knows it passes it instead); for a page
     * with a part under it, from the looks of both parts.
     */
    private fun resolve(source: Bitmap, under: Bitmap?, page: Page, look: Look): Look {
        if (look != Look.AUTO) return look
        val second = page.under
        if (second == null || under == null) return autoLook(source, page)
        return Sheet.look(listOf(autoLook(source, page), autoLook(under, second)))
    }

    /** The page, or the sheet of a page with a part under it ([sheet]). */
    private fun renderPage(
        source: Bitmap,
        under: Bitmap?,
        page: Page,
        look: Look,
        maxSide: Int,
    ): Mat {
        val second = page.under
        return if (second != null && under != null) {
            sheet(source, page.copy(under = null), under, second, look, maxSide)
        } else {
            render(source, page, look, maxSide)
        }
    }

    /**
     * Two parts on one A4 page in white (spec/pages.md), [side] pixels high: [first] in the upper
     * half, [second] in the lower, each where [Sheet.place] puts it. B&W is the threshold of the
     * whole sheet in grey, so the parts are scaled before it.
     */
    private fun sheet(
        firstSource: Bitmap,
        first: Page,
        secondSource: Bitmap,
        second: Page,
        look: Look,
        side: Int,
    ): Mat {
        val partLook = if (look == Look.BW) Look.GREY else look
        val (width, height) = Sheet.size(side)
        val grey = partLook == Look.GREY
        val out =
            Mat(height, width, if (grey) CvType.CV_8UC1 else CvType.CV_8UC4, Scalar.all(255.0))
        // No part is drawn larger than the width of the sheet without its margins.
        val partSide =
            (side * (Sheet.WIDTH_MM - 2 * Sheet.MARGIN_MM) / Sheet.HEIGHT_MM).roundToInt()
        listOf(firstSource to first, secondSource to second).forEachIndexed { half, (bitmap, part)
            ->
            val mat = render(bitmap, part, partLook, partSide)
            val box = Sheet.place(mat.cols(), mat.rows(), half, side)
            val scaled = Mat()
            Imgproc.resize(
                mat,
                scaled,
                Size(box.width.toDouble(), box.height.toDouble()),
                0.0,
                0.0,
                if (box.width < mat.cols()) Imgproc.INTER_AREA else Imgproc.INTER_LINEAR,
            )
            mat.release()
            val target = out.submat(Rect(box.left, box.top, box.width, box.height))
            scaled.copyTo(target)
            target.release()
            scaled.release()
        }
        if (look != Look.BW) return out
        return threshold(out).also { out.release() }
    }

    /** The straightened page in grey, for OCR. */
    fun greyForText(source: Bitmap, page: Page): Bitmap = bitmap(source, page, Look.GREY, TEXT_SIDE)

    /**
     * The straightened page in grey (0..255) for its look (spec/quality.md), from [grey], a
     * one-channel picture: area-averaged to at most [side] pixels on the long side.
     */
    fun greyPage(grey: Mat, quad: Quad, side: Int = PageQuality.SIDE): GreyPage {
        val warped = warp(grey, quad, side * 2)
        val long = max(warped.cols(), warped.rows())
        if (long > side) {
            val scale = side.toDouble() / long
            Imgproc.resize(
                warped,
                warped,
                Size(
                    (warped.cols() * scale).roundToInt().coerceAtLeast(1).toDouble(),
                    (warped.rows() * scale).roundToInt().coerceAtLeast(1).toDouble(),
                ),
                0.0,
                0.0,
                Imgproc.INTER_AREA,
            )
        }
        val floats = Mat()
        warped.convertTo(floats, CvType.CV_32F)
        val pixels = FloatArray(floats.cols() * floats.rows())
        floats.get(0, 0, pixels)
        return GreyPage(pixels, floats.cols(), floats.rows()).also {
            warped.release()
            floats.release()
        }
    }

    /** The straightened page of [source] in grey, for its look (spec/quality.md). */
    fun greyPage(source: Bitmap, quad: Quad): GreyPage {
        val grey = Mat()
        Utils.bitmapToMat(source, grey)
        Imgproc.cvtColor(grey, grey, Imgproc.COLOR_RGBA2GRAY)
        return greyPage(grey, quad).also { grey.release() }
    }

    /** A page in grey: one float (0..255) per pixel, row by row. */
    class GreyPage(val pixels: FloatArray, val width: Int, val height: Int)

    /** An image of a page for the PDF: [bytes] as [kind] says. */
    class Image(val bytes: ByteArray, val width: Int, val height: Int, val kind: PdfImage)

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
        if (look == Look.COLOUR || look == Look.AUTO) return colour
        val grey = Mat()
        Imgproc.cvtColor(colour, grey, Imgproc.COLOR_RGBA2GRAY)
        if (colour !== rgba) colour.release()
        if (look == Look.GREY) return grey
        return threshold(grey).also { grey.release() }
    }

    /** B&W: an adaptive threshold of [grey]. */
    private fun threshold(grey: Mat): Mat {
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
        val (rgb, width, height) = small(rgba)
        return PaperLight.of(rgb, width, height)
    }

    /** The small copy of a page that is looked at: at most [PaperLight.SIDE] long, rgb 0..1. */
    private fun small(rgba: Mat): Triple<FloatArray, Int, Int> {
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
        return Triple(rgb, small.cols(), small.rows()).also { small.release() }
    }
}
