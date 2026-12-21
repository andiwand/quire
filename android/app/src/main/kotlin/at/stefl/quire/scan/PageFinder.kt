package at.stefl.quire.scan

import kotlin.math.max
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point as CvPoint
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * Finds a page in a picture: edges (Canny) and bright areas (Otsu), their outlines, and the largest
 * convex four-cornered outline that covers enough of the picture.
 */
object PageFinder {
    /** The long side the picture is scaled to first: enough for edges, quick on a phone. */
    private const val WORK_SIDE = 480.0

    /** A page covers at least this part of the picture. */
    private const val MIN_AREA = 0.12

    /** Finds the page in [grey], a one-channel picture of any size. */
    fun find(grey: Mat): Quad? {
        val scale = WORK_SIDE / max(grey.cols(), grey.rows())
        val small = Mat()
        Imgproc.resize(grey, small, Size(), scale, scale, Imgproc.INTER_AREA)
        Imgproc.GaussianBlur(small, small, Size(5.0, 5.0), 0.0)
        try {
            return best(listOf(edges(small), bright(small)), small.cols(), small.rows())
        } finally {
            small.release()
        }
    }

    /** Edges with thresholds from the median brightness, thickened so that gaps close. */
    private fun edges(blurred: Mat): Mat {
        val median = median(blurred)
        val out = Mat()
        Imgproc.Canny(blurred, out, max(10.0, 0.66 * median), max(30.0, 1.33 * median))
        Imgproc.dilate(out, out, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0)))
        return out
    }

    /** The bright areas: a white page on a darker table. */
    private fun bright(blurred: Mat): Mat {
        val out = Mat()
        Imgproc.threshold(blurred, out, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
        Imgproc.morphologyEx(
            out,
            out,
            Imgproc.MORPH_OPEN,
            Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0)),
        )
        return out
    }

    private fun best(masks: List<Mat>, width: Int, height: Int): Quad? {
        val minArea = MIN_AREA * width * height
        var bestArea = 0.0
        var bestPoints: List<CvPoint>? = null
        for (mask in masks) {
            val contours = mutableListOf<MatOfPoint>()
            Imgproc.findContours(
                mask,
                contours,
                Mat(),
                Imgproc.RETR_LIST,
                Imgproc.CHAIN_APPROX_SIMPLE,
            )
            mask.release()
            for (contour in contours) {
                if (Imgproc.contourArea(contour) < minArea) continue
                val quad =
                    quadOf(contour)?.takeUnless { alongTheBorder(it, width, height) } ?: continue
                val area = Imgproc.contourArea(MatOfPoint(*quad.toTypedArray()))
                if (area > bestArea) {
                    bestArea = area
                    bestPoints = quad
                }
            }
            contours.forEach { it.release() }
        }
        return bestPoints?.let { points ->
            // The outline lies on the outer side of the thickened edges: each corner moves in a
            // little, so no table shows at the border of the page.
            val cx = points.sumOf { it.x } / points.size
            val cy = points.sumOf { it.y } / points.size
            Quad.of(
                points.map {
                    val x = it.x + (cx - it.x) * INSET
                    val y = it.y + (cy - it.y) * INSET
                    Point((x / width).toFloat(), (y / height).toFloat())
                }
            )
        }
    }

    /** How far the corners move towards the centre. */
    private const val INSET = 0.012

    /**
     * True if a side of [quad] lies on the border of the picture: that is a part of the picture cut
     * off by the frame (the sky of a landscape), not a page.
     */
    private fun alongTheBorder(quad: List<CvPoint>, width: Int, height: Int): Boolean {
        val margin = 0.015 * max(width, height)
        fun onBorder(a: CvPoint, b: CvPoint) =
            (a.x < margin && b.x < margin) ||
                (a.y < margin && b.y < margin) ||
                (a.x > width - margin && b.x > width - margin) ||
                (a.y > height - margin && b.y > height - margin)
        return quad.indices.any { onBorder(quad[it], quad[(it + 1) % quad.size]) }
    }

    /** The four corners of the convex hull of [contour], if it is (nearly) a quadrilateral. */
    private fun quadOf(contour: MatOfPoint): List<CvPoint>? {
        val hullIndices = MatOfInt()
        Imgproc.convexHull(contour, hullIndices)
        val all = contour.toArray()
        val hull = MatOfPoint2f(*hullIndices.toArray().map { all[it] }.toTypedArray())
        val approx = MatOfPoint2f()
        Imgproc.approxPolyDP(hull, approx, 0.02 * Imgproc.arcLength(hull, true), true)
        val points = approx.toArray()
        if (points.size != 4) return null
        if (!Imgproc.isContourConvex(MatOfPoint(*points))) return null
        return points.toList()
    }

    private fun median(grey: Mat): Double {
        val hist = Mat()
        Imgproc.calcHist(
            listOf(grey),
            MatOfInt(0),
            Mat(),
            hist,
            MatOfInt(256),
            org.opencv.core.MatOfFloat(0f, 256f),
        )
        val half = grey.total() / 2.0
        var sum = 0.0
        for (i in 0 until 256) {
            sum += hist.get(i, 0)[0]
            if (sum >= half) return i.toDouble().also { hist.release() }
        }
        hist.release()
        return 128.0
    }
}
