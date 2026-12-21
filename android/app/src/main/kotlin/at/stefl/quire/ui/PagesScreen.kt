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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import at.stefl.quire.R
import at.stefl.quire.scan.Look
import at.stefl.quire.scan.Page
import at.stefl.quire.scan.Scanner

/**
 * Pages (spec/flow.md, 6): the document being made. A grid of pages in 2 columns (a long press
 * drags one to a new place), the look for all, Scan more, From photos, Save.
 */
@Composable
fun PagesScreen(
    scanner: Scanner,
    pages: List<Page>,
    look: Look,
    textRead: Boolean,
    onLook: (Look) -> Unit,
    onOpen: (Page) -> Unit,
    onMove: (Int, Int) -> Unit,
    onScanMore: () -> Unit,
    onFromPhotos: () -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    askDiscard: Boolean,
    onAskDiscard: (Boolean) -> Unit,
) {
    val grid = rememberLazyGridState()
    var dragged by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val currentPages by rememberUpdatedState(pages)

    Column(
        Modifier.fillMaxSize().background(colors.ground).statusBarsPadding().navigationBarsPadding()
    ) {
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
        Column(Modifier.padding(horizontal = 18.dp)) {
            Text(
                pluralStringResource(R.plurals.pages, pages.size, pages.size),
                style = Type.largeTitle.copy(fontSize = Type.title.fontSize * 1.25f),
                color = colors.ink,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            Segmented(Look.entries, look, { lookName(it) }, onLook)
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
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
                                    ?.key as? String
                            offset = Offset.Zero
                        },
                        onDragEnd = { dragged = null },
                        onDragCancel = { dragged = null },
                    ) { change, amount ->
                        val id = dragged ?: return@detectDragGesturesAfterLongPress
                        change.consume()
                        offset += amount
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
                                    item.key is String &&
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
            contentPadding = PaddingValues(18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(pages, key = { _, page -> page.id }) { index, page ->
                val isDragged = dragged == page.id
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
                    PagePicture(
                        scanner,
                        page,
                        page.lookIn(look),
                        side = 640,
                        modifier =
                            Modifier.fillMaxSize()
                                .shadow(if (isDragged) 10.dp else 1.dp, RoundedCornerShape(8.dp))
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White)
                                .clickable { onOpen(page) },
                    )
                    Box(
                        Modifier.align(Alignment.BottomStart)
                            .padding(8.dp)
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(0xCC3A3A3C)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("${index + 1}", style = Type.label, color = Color.White)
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
        PrimaryButton(
            stringResource(R.string.save_pdf),
            onSave,
            Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            enabled = pages.isNotEmpty(),
        )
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
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
