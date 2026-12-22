package at.stefl.quire.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import at.stefl.quire.R
import at.stefl.quire.scan.Page
import at.stefl.quire.scan.Point
import at.stefl.quire.scan.Quad
import at.stefl.quire.scan.Scanner
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Adjust corners (spec/flow.md, 5): four round handles on the photo, a loupe while dragging; Whole
 * photo, Detect again; Cancel, Done.
 */
@Composable
fun CornersScreen(
    scanner: Scanner,
    page: Page,
    onCancel: () -> Unit,
    onDone: (Quad?) -> Unit,
    onNoPage: () -> Unit,
) {
    var quad by remember(page.id) { mutableStateOf(page.quad ?: Quad.WHOLE) }
    var whole by remember(page.id) { mutableStateOf(page.quad == null) }
    var dragging by remember { mutableStateOf<Int?>(null) }
    var detecting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val cornersDescription = stringResource(R.string.corners_description)

    Ground(color = Color.Black, maxWidth = Dp.Infinity) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextAction(stringResource(R.string.cancel), Color.White, onCancel)
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.adjust), style = Type.headline, color = Color.White)
            Spacer(Modifier.weight(1f))
            TextAction(stringResource(R.string.done), TEAL_DARK) {
                onDone(if (whole) null else quad)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF151515))) {
            PhotoQuad(scanner, page, Modifier.fillMaxSize().padding(28.dp)) { image, fit ->
                val corners = quad.inside(fit)
                Canvas(
                    Modifier.fillMaxSize()
                        .semantics { contentDescription = cornersDescription }
                        .pointerInput(fit) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    val near =
                                        quad.inside(fit).withIndex().minBy { (_, p) ->
                                            hypot(p.x - start.x, p.y - start.y)
                                        }
                                    dragging =
                                        near.index.takeIf {
                                            hypot(near.value.x - start.x, near.value.y - start.y) <
                                                48.dp.toPx()
                                        }
                                },
                                onDragEnd = { dragging = null },
                                onDragCancel = { dragging = null },
                            ) { change, amount ->
                                val index = dragging ?: return@detectDragGestures
                                change.consume()
                                val current = quad.points[index]
                                val x = (current.x + amount.x / fit.width).coerceIn(0f, 1f)
                                val y = (current.y + amount.y / fit.height).coerceIn(0f, 1f)
                                quad = quad.with(index, Point(x, y))
                                whole = false
                            }
                        }
                ) {
                    drawQuad(corners, EDGE, 2.5.dp.toPx(), fill = 0.12f)
                    corners.forEachIndexed { i, p ->
                        val radius = (if (dragging == i) 13 else 11).dp.toPx()
                        drawCircle(Color.White, radius, p)
                        drawCircle(EDGE, radius, p, style = Stroke(3.dp.toPx()))
                    }
                    dragging?.let { drawLoupe(image, fit, corners[it]) }
                }
                // For TalkBack: each corner is a handle of its own, moved by its actions.
                val names = CORNER_NAMES.map { stringResource(it) }
                val moves = MOVES.map { (text, step) -> stringResource(text) to step }
                val half = with(LocalDensity.current) { HANDLE.toPx() / 2 }
                corners.forEachIndexed { i, p ->
                    Box(
                        Modifier.offset {
                                IntOffset((p.x - half).roundToInt(), (p.y - half).roundToInt())
                            }
                            .size(HANDLE)
                            .semantics {
                                contentDescription = names[i]
                                customActions = moves.map { (text, step) ->
                                    CustomAccessibilityAction(text) {
                                        val point = quad.points[i]
                                        quad =
                                            quad.with(
                                                i,
                                                Point(
                                                    (point.x + step.x).coerceIn(0f, 1f),
                                                    (point.y + step.y).coerceIn(0f, 1f),
                                                ),
                                            )
                                        whole = false
                                        true
                                    }
                                }
                            }
                    )
                }
            }
        }
        Row(
            Modifier.widthIn(max = MAX_WIDTH)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Pill(Icons.Rounded.Crop, stringResource(R.string.whole_photo)) {
                quad = Quad.WHOLE
                whole = true
            }
            // Detect again is also the way back to the corners found at first (spec: Reset).
            Pill(Icons.Rounded.AutoFixHigh, stringResource(R.string.detect_again), detecting) {
                if (detecting) return@Pill
                detecting = true
                scope.launch {
                    val found = runCatching { scanner.detect(page) }.getOrNull()
                    detecting = false
                    if (found == null) {
                        onNoPage()
                    } else {
                        quad = found
                        whole = false
                    }
                }
            }
        }
    }
}

/** The loupe: the photo under the finger, larger, in a circle at the top of the picture. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLoupe(
    image: ImageBitmap,
    fit: Rect,
    at: Offset,
) {
    val radius = 52.dp.toPx()
    val zoom = 2.5f
    // The loupe sits above the finger, or below it near the top.
    val center =
        Offset(
            at.x.coerceIn(radius, size.width - radius),
            if (at.y > radius * 3) at.y - radius * 2f else at.y + radius * 2f,
        )
    val scale = fit.width / image.width
    val srcSide = radius * 2 / zoom / scale
    val srcX = ((at.x - fit.left) / scale - srcSide / 2)
    val srcY = ((at.y - fit.top) / scale - srcSide / 2)
    val circle = Path().apply { addOval(Rect(center, radius)) }
    clipPath(circle) {
        drawRect(
            Color.Black,
            Offset(center.x - radius, center.y - radius),
            Size(radius * 2, radius * 2),
        )
        drawImage(
            image,
            srcOffset =
                IntOffset(
                    srcX.roundToInt().coerceIn(0, image.width - 1),
                    srcY.roundToInt().coerceIn(0, image.height - 1),
                ),
            srcSize =
                IntSize(
                    srcSide.roundToInt().coerceIn(1, image.width),
                    srcSide.roundToInt().coerceIn(1, image.height),
                ),
            dstOffset =
                IntOffset((center.x - radius).roundToInt(), (center.y - radius).roundToInt()),
            dstSize = IntSize((radius * 2).roundToInt(), (radius * 2).roundToInt()),
        )
    }
    drawCircle(Color.White, radius, center, style = Stroke(3.dp.toPx()))
    drawCircle(EDGE, 3.dp.toPx(), center)
}

@Composable
fun TextAction(text: String, color: Color, onClick: () -> Unit) {
    Text(
        text,
        style = Type.headline,
        color = color,
        modifier =
            Modifier.clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Pill(
    icon: ImageVector,
    text: String,
    busy: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        Modifier.weight(1f)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.14f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            CircularProgressIndicator(
                Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = Color.White,
            )
        } else {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text,
            style = Type.label.copy(fontSize = Type.caption.fontSize),
            color = Color.White,
            textAlign = TextAlign.Center,
        )
    }
}

private val EDGE = Color(0xFF3FD1BF)

/** The size of a corner for TalkBack. */
private val HANDLE = 48.dp

/** The corners in the order of [Quad.points]. */
private val CORNER_NAMES =
    listOf(
        R.string.corner_top_left,
        R.string.corner_top_right,
        R.string.corner_bottom_right,
        R.string.corner_bottom_left,
    )

/** The actions of a corner for TalkBack: each moves it by 2 % of the photo. */
private val MOVES =
    listOf(
        R.string.move_up to Point(0f, -0.02f),
        R.string.move_down to Point(0f, 0.02f),
        R.string.move_left to Point(-0.02f, 0f),
        R.string.move_right to Point(0.02f, 0f),
    )
val TEAL_DARK = Color(0xFF2DBFAD)
