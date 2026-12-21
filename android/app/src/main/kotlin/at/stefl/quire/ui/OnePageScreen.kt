package at.stefl.quire.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.stefl.quire.R
import at.stefl.quire.scan.Look
import at.stefl.quire.scan.Page
import at.stefl.quire.scan.PageQuality
import at.stefl.quire.scan.Scanner

/**
 * One page (spec/flow.md, 7): the page large, swiped through the document; Rotate, Corners (Split
 * on a page with a part under it), Look (its own, over the document's), Retake, Delete and More
 * (Put the next page under this one, Split in two; spec/pages.md) in a floating bar.
 */
@Composable
fun OnePageScreen(
    scanner: Scanner,
    pages: List<Page>,
    pageId: String,
    documentLook: Look,
    /** The look of a page as it is made (Auto picked); null while Auto looks at it. */
    lookOf: (Page) -> Look?,
    /** The mark of the page at an index (spec/quality.md). */
    mark: (Int) -> PageQuality.Mark?,
    onBack: () -> Unit,
    onShown: (String) -> Unit,
    onRotate: (Page) -> Unit,
    onCorners: (Page) -> Unit,
    /** Put the next page under this one (spec/pages.md). */
    onPutNextUnder: (Page) -> Unit,
    /** Split of a page with a part under it: back into two pages. */
    onSplitParts: (Page) -> Unit,
    /** Split in two (a spread of a book). */
    onSplitInTwo: (Page) -> Unit,
    onLook: (Page, Look?) -> Unit,
    onRetake: (Page) -> Unit,
    onDelete: (Page) -> Unit,
    /** Deleting the only page discards the scan; asked first. */
    onDiscard: () -> Unit,
) {
    val start = pages.indexOfFirst { it.id == pageId }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = start) { pages.size }
    val current = pages.getOrNull(pager.currentPage)
    LaunchedEffect(current?.id) { current?.let { onShown(it.id) } }
    var lookMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    // Split in two needs the size of the photo: found off the main thread.
    val canSplit by
        produceState(false, current) {
            value = current != null && runCatching { scanner.canSplit(current) }.getOrDefault(false)
        }
    val currentIndex = pager.currentPage
    val canPutUnder =
        current != null &&
            current.under == null &&
            pages.getOrNull(currentIndex + 1)?.let { it.under == null } == true
    var askDiscard by rememberSaveable { mutableStateOf(false) }

    Ground(color = Color(0xFF1C1C1E), maxWidth = Dp.Infinity) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onBack, dark = true)
            Column(
                Modifier.weight(1f).padding(end = 48.dp).semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(R.string.page_of, pager.currentPage + 1, pages.size),
                    style = Type.headline,
                    color = Color.White,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                // What Auto picked for this page ("Auto · B&W").
                val chosen = current?.lookIn(documentLook)
                val picked = current?.let(lookOf)
                if (current?.found == true && chosen == Look.AUTO && picked != null) {
                    Text(
                        lookLabel(Look.AUTO, picked),
                        style = Type.caption,
                        color = Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                    )
                }
            }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { pages[it].id }) { index
            ->
            val page = pages[index]
            // Each page has its own zoom: a pinch or a double tap, to read the text.
            val zoom = remember(page.id) { Zoom() }
            Box(
                Modifier.fillMaxSize()
                    .clipToBounds()
                    .zoomable(zoom)
                    .padding(horizontal = 28.dp, vertical = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                PagePicture(
                    scanner,
                    page,
                    lookOf(page),
                    side = 1600,
                    modifier =
                        Modifier.graphicsLayer {
                                scaleX = zoom.scale
                                scaleY = zoom.scale
                                translationX = zoom.offset.x
                                translationY = zoom.offset.y
                            }
                            .shadow(12.dp, RoundedCornerShape(4.dp))
                            .clip(RoundedCornerShape(4.dp)),
                )
            }
        }
        val currentMark = current?.let { mark(pager.currentPage) }
        if (current != null && currentMark != null) {
            MarkLine(
                markText(currentMark),
                stringResource(
                    if (currentMark == PageQuality.Mark.Blurry) R.string.retake else R.string.delete
                ),
                Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
                    .widthIn(max = MAX_WIDTH)
                    .fillMaxWidth()
                    .align(Alignment.CenterHorizontally),
            ) {
                when {
                    currentMark == PageQuality.Mark.Blurry -> onRetake(current)
                    pages.size == 1 -> askDiscard = true
                    else -> onDelete(current)
                }
            }
        }
        if (current != null) {
            Row(
                Modifier.padding(16.dp)
                    .widthIn(max = MAX_WIDTH)
                    .fillMaxWidth()
                    .align(Alignment.CenterHorizontally)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.White)
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            ) {
                Tool(Icons.AutoMirrored.Rounded.RotateRight, stringResource(R.string.rotate)) {
                    onRotate(current)
                }
                // A page with a part under it has no corners of its own: Split instead.
                if (current.under != null) {
                    Tool(Icons.AutoMirrored.Rounded.CallSplit, stringResource(R.string.split)) {
                        onSplitParts(current)
                    }
                } else {
                    Tool(Icons.Rounded.Crop, stringResource(R.string.corners)) {
                        onCorners(current)
                    }
                }
                Box(Modifier.weight(1f)) {
                    ToolContent(
                        Icons.Rounded.Contrast,
                        stringResource(R.string.look),
                        Color(0xFF1C1C1E),
                        Modifier.fillMaxWidth(),
                    ) {
                        lookMenu = true
                    }
                    DropdownMenu(lookMenu, onDismissRequest = { lookMenu = false }) {
                        LookItem(stringResource(R.string.look_of_document), current.look == null) {
                            onLook(current, null)
                            lookMenu = false
                        }
                        for (look in Look.entries) {
                            LookItem(lookName(look), current.look == look) {
                                onLook(current, look)
                                lookMenu = false
                            }
                        }
                    }
                }
                Tool(Icons.Rounded.PhotoCamera, stringResource(R.string.retake)) {
                    onRetake(current)
                }
                Tool(
                    Icons.Rounded.DeleteOutline,
                    stringResource(R.string.delete),
                    Color(0xFFE5483B),
                ) {
                    if (pages.size == 1) askDiscard = true else onDelete(current)
                }
                // The rarer actions in a menu, so the bar stays readable with large text.
                Box(Modifier.weight(1f)) {
                    ToolContent(
                        Icons.Rounded.MoreHoriz,
                        stringResource(R.string.more),
                        Color(0xFF1C1C1E),
                        Modifier.fillMaxWidth(),
                    ) {
                        moreMenu = true
                    }
                    DropdownMenu(moreMenu, onDismissRequest = { moreMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.put_next_under)) },
                            onClick = {
                                moreMenu = false
                                onPutNextUnder(current)
                            },
                            enabled = canPutUnder,
                            leadingIcon = { Icon(Icons.Rounded.VerticalSplit, null) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.split_in_two)) },
                            onClick = {
                                moreMenu = false
                                onSplitInTwo(current)
                            },
                            enabled = canSplit,
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, null) },
                        )
                    }
                }
            }
        }
    }

    if (askDiscard) {
        AlertDialog(
            onDismissRequest = { askDiscard = false },
            title = { Text(stringResource(R.string.discard_title)) },
            text = { Text(stringResource(R.string.discard_last_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        askDiscard = false
                        onDiscard()
                    }
                ) {
                    Text(stringResource(R.string.discard), color = colors.red)
                }
            },
            dismissButton = {
                TextButton(onClick = { askDiscard = false }) {
                    Text(stringResource(R.string.keep), color = colors.tealText)
                }
            },
            containerColor = colors.card,
        )
    }
}

/**
 * A mark of the page (spec/quality.md): what it may be, in amber as on the white bar, and the help
 * for it (Retake or Delete).
 */
@Composable
private fun MarkLine(text: String, action: String, modifier: Modifier, onAction: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(AMBER)
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.PriorityHigh, null, tint = ON_AMBER, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(8.dp))
        Text(
            text,
            style = Type.caption.copy(fontWeight = FontWeight.SemiBold),
            color = ON_AMBER,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
        )
        TextButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(action, style = Type.bodyStrong, color = ON_AMBER)
        }
    }
}

/** Amber of the light colours (spec/flow.md): the bar below is white in both modes. */
private val AMBER = Color(0xFFFFF4DD)
private val ON_AMBER = Color(0xFF7A5200)

/** The zoom of a page: 1 is the whole page; [offset] moves the zoomed page, in pixels. */
@Stable
private class Zoom {
    var scale by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)

    /**
     * Zooms by [factor] about [centroid] (from the centre of a box of [size]) and moves by [pan];
     * the page never leaves the box.
     */
    fun change(factor: Float, centroid: Offset, pan: Offset, size: Size) {
        val next = (scale * factor).coerceIn(1f, MAX_ZOOM)
        val f = next / scale
        val moved = centroid * (1 - f) + offset * f + pan
        scale = next
        offset = clamp(moved, size)
    }

    /** A double tap: in to 2.5 times at [at], or out again. */
    fun toggle(at: Offset, size: Size) {
        if (scale > 1f) {
            scale = 1f
            offset = Offset.Zero
        } else {
            change(DOUBLE_TAP_ZOOM, at, Offset.Zero, size)
        }
    }

    private fun clamp(offset: Offset, size: Size): Offset {
        val maxX = size.width * (scale - 1) / 2
        val maxY = size.height * (scale - 1) / 2
        return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
    }
}

private const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f

/**
 * Pinch and double tap for [zoom]. One finger on a page that is not zoomed is left to the pager, so
 * a swipe still goes to the next page.
 */
private fun Modifier.zoomable(zoom: Zoom): Modifier =
    pointerInput(zoom) {
            detectTapGestures(
                onDoubleTap = { tap ->
                    val box = Size(size.width.toFloat(), size.height.toFloat())
                    zoom.toggle(tap - box.center, box)
                }
            )
        }
        .pointerInput(zoom) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val event = awaitPointerEvent()
                    if (event.changes.size > 1 || zoom.scale > 1f) {
                        val box = Size(size.width.toFloat(), size.height.toFloat())
                        zoom.change(
                            event.calculateZoom(),
                            event.calculateCentroid() - box.center,
                            event.calculatePan(),
                            box,
                        )
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        }

@Composable
private fun LookItem(text: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text) },
        onClick = onClick,
        trailingIcon = { if (selected) Icon(Icons.Rounded.Check, null, tint = colors.teal) },
    )
}

/** A tool of the bar: an icon and its word, which gets smaller rather than wrap. */
@Composable
private fun RowScope.Tool(
    icon: ImageVector,
    label: String,
    tint: Color = Color(0xFF1C1C1E),
    onClick: () -> Unit,
) {
    ToolContent(icon, label, tint, Modifier.weight(1f), onClick)
}

@Composable
private fun ToolContent(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.size(2.dp))
        BasicText(
            label,
            style = Type.label.copy(color = tint),
            maxLines = 1,
            autoSize =
                TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = Type.label.fontSize),
        )
    }
}
