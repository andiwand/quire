package at.stefl.quire.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import at.stefl.quire.R
import at.stefl.quire.scan.Look
import at.stefl.quire.scan.Page
import at.stefl.quire.scan.PageQuality
import at.stefl.quire.scan.Scanner

/**
 * Pages (spec/flow.md, 6): the document being made. A grid of pages in 2 columns, 3 on a tablet (a
 * long press drags one to a new place), the look for all, Scan more, From photos, Save.
 */
@Composable
fun PagesScreen(
    scanner: Scanner,
    pages: List<Page>,
    look: Look,
    /** The look of a page as it is made (Auto picked); null while Auto looks at it. */
    lookOf: (Page) -> Look?,
    textRead: Boolean,
    /** The mark of the page at an index (spec/quality.md). */
    mark: (Int) -> PageQuality.Mark?,
    onLook: (Look) -> Unit,
    onOpen: (Page) -> Unit,
    onMove: (Int, Int) -> Unit,
    onScanMore: () -> Unit,
    onFromPhotos: () -> Unit,
    /**
     * The place Save saves to at once (Save without asking, spec/fast.md); null: Save opens Name &
     * save.
     */
    fastPlace: String?,
    saving: Boolean,
    onSave: () -> Unit,
    /** Change… next to Save without asking: Name & save. */
    onChange: () -> Unit,
    onDiscard: () -> Unit,
    askDiscard: Boolean,
    onAskDiscard: (Boolean) -> Unit,
) {
    val grid = rememberLazyGridState()
    var dragged by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val currentPages by rememberUpdatedState(pages)

    Ground(maxWidth = GRID_WIDTH) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { onAskDiscard(true) },
                colors =
                    IconButtonDefaults.iconButtonColors(
                        containerColor = colors.card,
                        contentColor = colors.ink,
                    ),
            ) {
                Icon(Icons.Rounded.Close, stringResource(R.string.close), Modifier.size(20.dp))
            }
            Spacer(Modifier.weight(1f))
            TextChip(textRead)
        }
        LazyVerticalGrid(
            // 2 columns on a phone, 3 on a tablet or in landscape (spec/flow.md).
            columns = GridCells.Adaptive(minSize = 150.dp),
            state = grid,
            modifier =
                Modifier.weight(1f).pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { start ->
                            dragged =
                                grid.layoutInfo.visibleItemsInfo
                                    .firstOrNull { item ->
                                        start.x.toInt() in
                                            item.offset.x..(item.offset.x + item.size.width) &&
                                            start.y.toInt() in
                                                item.offset.y..(item.offset.y + item.size.height)
                                    }
                                    ?.key
                                    ?.takeIf { key -> currentPages.any { it.id == key } } as? String
                            offset = Offset.Zero
                        },
                        onDragEnd = { dragged = null },
                        onDragCancel = { dragged = null },
                    ) { change, amount ->
                        val id = dragged ?: return@detectDragGesturesAfterLongPress
                        change.consume()
                        offset += amount
                        val ids = currentPages.map { it.id }
                        val items = grid.layoutInfo.visibleItemsInfo
                        val current =
                            items.firstOrNull { it.key == id }
                                ?: return@detectDragGesturesAfterLongPress
                        val center =
                            Offset(
                                current.offset.x + current.size.width / 2f + offset.x,
                                current.offset.y + current.size.height / 2f + offset.y,
                            )
                        val target =
                            items.firstOrNull { item ->
                                item.key != id &&
                                    item.key in ids &&
                                    center.x.toInt() in
                                        item.offset.x..(item.offset.x + item.size.width) &&
                                    center.y.toInt() in
                                        item.offset.y..(item.offset.y + item.size.height)
                            } ?: return@detectDragGesturesAfterLongPress
                        val from = currentPages.indexOfFirst { it.id == id }
                        val to = currentPages.indexOfFirst { it.id == target.key }
                        if (from >= 0 && to >= 0) {
                            onMove(from, to)
                            // The dragged page now has the place of the target.
                            offset +=
                                Offset(
                                    (current.offset.x - target.offset.x).toFloat(),
                                    (current.offset.y - target.offset.y).toFloat(),
                                )
                        }
                    }
                },
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // The title and the looks scroll with the pages: a low screen shows more of them.
            item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(bottom = 4.dp)) {
                    Text(
                        pluralStringResource(R.plurals.pages, pages.size, pages.size),
                        style = Type.largeTitle.copy(fontSize = Type.title.fontSize * 1.25f),
                        color = colors.ink,
                        modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                    )
                    Segmented(Look.entries, look, { lookName(it) }, onLook)
                }
            }
            itemsIndexed(pages, key = { _, page -> page.id }) { index, page ->
                val isDragged = dragged == page.id
                val description = stringResource(R.string.page_number, index + 1)
                val keptAsIs = stringResource(R.string.kept_as_is)
                val earlier = stringResource(R.string.move_earlier)
                val later = stringResource(R.string.move_later)
                val open = stringResource(R.string.open)
                val marked = mark(index)?.let { markText(it) }
                val picked = lookOf(page)
                // What Auto picked, on the pages it picks for (a photo kept as is stays Colour).
                val auto =
                    if (page.found && page.lookIn(look) == Look.AUTO && picked != null) {
                        lookLabel(Look.AUTO, picked)
                    } else {
                        null
                    }
                Box(
                    Modifier.then(if (isDragged) Modifier.zIndex(1f) else Modifier.animateItem())
                        .graphicsLayer {
                            if (isDragged) {
                                translationX = offset.x
                                translationY = offset.y
                                scaleX = 1.04f
                                scaleY = 1.04f
                            }
                        }
                        .aspectRatio(0.72f)
                ) {
                    val semantics = Modifier.semantics {
                        contentDescription =
                            listOfNotNull(
                                    description,
                                    keptAsIs.takeUnless { page.found },
                                    auto,
                                    marked,
                                )
                                .joinToString(", ")
                        // Moving without dragging, for TalkBack and switches.
                        customActions = buildList {
                            if (index > 0) {
                                add(
                                    CustomAccessibilityAction(earlier) {
                                        onMove(index, index - 1)
                                        true
                                    }
                                )
                            }
                            if (index < pages.lastIndex) {
                                add(
                                    CustomAccessibilityAction(later) {
                                        onMove(index, index + 1)
                                        true
                                    }
                                )
                            }
                        }
                    }
                    PagePicture(
                        scanner,
                        page,
                        picked,
                        side = 640,
                        modifier =
                            Modifier.fillMaxSize()
                                .shadow(if (isDragged) 10.dp else 1.dp, RoundedCornerShape(8.dp))
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White)
                                .clickable(onClickLabel = open) { onOpen(page) }
                                .then(semantics),
                    )
                    // A hint, read with the page: it may be blurry or the page before again.
                    if (marked != null) {
                        Box(
                            Modifier.align(Alignment.TopEnd)
                                .padding(8.dp)
                                .size(24.dp)
                                .clip(RoundedCornerShape(50))
                                .background(colors.amber)
                                .border(
                                    1.dp,
                                    colors.onAmber.copy(alpha = 0.25f),
                                    RoundedCornerShape(50),
                                )
                                .clearAndSetSemantics {},
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.PriorityHigh,
                                null,
                                tint = colors.onAmber,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Row(
                        Modifier.align(Alignment.BottomStart).padding(8.dp).clearAndSetSemantics {},
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NumberBadge("${index + 1}", Color(0xCC3A3A3C), Color.White)
                        // A photo with no page found is kept whole, as on Import.
                        val chip = if (page.found) auto else keptAsIs
                        if (chip != null) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                chip,
                                style = Type.label.copy(fontSize = Type.label.fontSize * 0.92f),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier =
                                    Modifier.clip(RoundedCornerShape(50))
                                        .background(Color(0xCC3A3A3C))
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
            item(key = "scan-more") {
                AddTile(Icons.Rounded.PhotoCamera, stringResource(R.string.scan_more), onScanMore)
            }
            item(key = "from-photos") {
                AddTile(
                    Icons.Rounded.PhotoLibrary,
                    stringResource(R.string.from_photos),
                    onFromPhotos,
                )
            }
        }
        if (fastPlace == null) {
            PrimaryButton(
                stringResource(R.string.save_pdf),
                onSave,
                Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                enabled = pages.isNotEmpty(),
            )
        } else {
            Row(
                Modifier.padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PrimaryButton(
                    // The name comes from the text: until it is read, the button says so.
                    if (textRead) stringResource(R.string.save_to_place, fastPlace)
                    else stringResource(R.string.reading_the_text),
                    onSave,
                    Modifier.weight(1f),
                    enabled = pages.isNotEmpty(),
                    busy = saving,
                )
                TextButton(onClick = onChange, enabled = !saving) {
                    Text(
                        stringResource(R.string.change),
                        style = Type.bodyStrong,
                        color = colors.tealText,
                    )
                }
            }
        }
    }

    if (askDiscard) {
        AlertDialog(
            onDismissRequest = { onAskDiscard(false) },
            title = { Text(stringResource(R.string.discard_title)) },
            text = { Text(stringResource(R.string.discard_text)) },
            confirmButton = {
                TextButton(onClick = onDiscard) {
                    Text(stringResource(R.string.discard), color = colors.red)
                }
            },
            dismissButton = {
                TextButton(onClick = { onAskDiscard(false) }) {
                    Text(stringResource(R.string.keep), color = colors.tealText)
                }
            },
            containerColor = colors.card,
        )
    }
}

/** What a mark says (spec/quality.md). */
@Composable
fun markText(mark: PageQuality.Mark): String =
    when (mark) {
        PageQuality.Mark.Blurry -> stringResource(R.string.mark_blurry)
        is PageQuality.Mark.Same -> stringResource(R.string.mark_same, mark.number)
    }

/** "Text read", or a spinner while the text is being read. */
@Composable
private fun TextChip(read: Boolean) {
    Row(
        Modifier.clip(RoundedCornerShape(50))
            .background(colors.tealLight)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (read) {
            Icon(
                Icons.Rounded.TextFields,
                null,
                tint = colors.tealText,
                modifier = Modifier.size(16.dp),
            )
        } else {
            CircularProgressIndicator(
                Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = colors.tealText,
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            stringResource(if (read) R.string.text_read else R.string.reading_text),
            style = Type.label.copy(fontSize = Type.caption.fontSize),
            color = colors.tealText,
        )
    }
}

/** How wide Pages and Import get: 3 columns on a tablet. */
val GRID_WIDTH = 640.dp

@Composable
private fun AddTile(icon: ImageVector, text: String, onClick: () -> Unit) {
    Column(
        Modifier.aspectRatio(0.72f)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.card)
            .border(1.dp, colors.line, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = colors.tealText, modifier = Modifier.size(28.dp))
        Text(
            text,
            style = Type.label.copy(fontSize = Type.caption.fontSize),
            color = colors.tealText,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, start = 6.dp, end = 6.dp),
        )
    }
}
