package at.stefl.quire.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import at.stefl.quire.scan.Page
import at.stefl.quire.scan.Quad
import at.stefl.quire.scan.Scanner
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The photo of [page] fitted into the box, and [content] drawn over it with the fitted rectangle.
 */
@Composable
fun PhotoQuad(
    scanner: Scanner,
    page: Page,
    modifier: Modifier = Modifier,
    content: @Composable (image: ImageBitmap, fit: Rect) -> Unit,
) {
    val bitmap by
        produceState<Bitmap?>(null, page.id) {
            value = runCatching { scanner.source(page) }.getOrNull()
        }
    BoxWithConstraints(modifier) {
        val current = bitmap ?: return@BoxWithConstraints
        val image = current.asImageBitmap()
        val density = LocalDensity.current
        val width = with(density) { maxWidth.toPx() }
        val height = with(density) { maxHeight.toPx() }
        val scale = min(width / image.width, height / image.height)
        val w = image.width * scale
        val h = image.height * scale
        val fit =
            Rect(Offset((width - w) / 2, (height - h) / 2), androidx.compose.ui.geometry.Size(w, h))
        Canvas(Modifier.fillMaxSize()) {
            drawImage(
                image,
                dstOffset = IntOffset(fit.left.roundToInt(), fit.top.roundToInt()),
                dstSize = IntSize(fit.width.roundToInt(), fit.height.roundToInt()),
            )
        }
        content(image, fit)
    }
}

/** The corners of [quad] in the fitted photo [fit]. */
fun Quad.inside(fit: Rect): List<Offset> = points.map {
    Offset(fit.left + it.x * fit.width, fit.top + it.y * fit.height)
}

/** The page outline: a soft fill and a teal line. */
fun DrawScope.drawQuad(points: List<Offset>, color: Color, width: Float, fill: Float = 0.18f) {
    val path =
        Path().apply {
            moveTo(points[0].x, points[0].y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
            close()
        }
    if (fill > 0f) drawPath(path, color.copy(alpha = fill))
    drawPath(path, color, style = Stroke(width, join = StrokeJoin.Round))
}
