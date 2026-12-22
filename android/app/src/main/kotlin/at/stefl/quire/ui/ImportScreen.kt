package at.stefl.quire.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import at.stefl.quire.ImportItem
import at.stefl.quire.R
import at.stefl.quire.scan.Scanner

/**
 * The photos and files picked, with the pages found in them or drawn from a PDF (spec/flow.md, 4;
 * spec/scanned.md).
 */
@Composable
fun ImportScreen(
    scanner: Scanner,
    items: List<ImportItem>,
    onBack: () -> Unit,
    onMore: () -> Unit,
    /** More from Files: PDFs and pictures (spec/scanned.md). */
    onMoreFiles: () -> Unit,
    onCorners: (String) -> Unit,
    /** Leaves a photo (or a page of a PDF) out of the import. */
    onRemove: (String) -> Unit,
    onAdd: () -> Unit,
) {
    val ready = items.mapNotNull { it.page }
    val found = ready.count { it.found }
    val busy = ready.size < items.size
    // Leaving with photos asks first (spec/flow.md, Import).
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    fun leave() = if (items.isEmpty()) onBack() else askDiscard = true
    BackHandler(onBack = ::leave)
    Ground(maxWidth = GRID_WIDTH) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(::leave)
            Spacer(Modifier.weight(1f))
            var menu by remember { mutableStateOf(false) }
            Box {
                Row(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(colors.card)
                        .clickable(role = Role.Button, onClick = { menu = true })
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        null,
                        tint = colors.ink,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.more),
                        style = Type.label.copy(fontSize = Type.caption.fontSize),
                        color = colors.ink,
                    )
                }
                ImportMenu(menu, { menu = false }, onMore, onMoreFiles)
            }
        }
        Column(Modifier.padding(horizontal = 18.dp)) {
            Text(
                if (busy) stringResource(R.string.finding_pages)
                else pluralStringResource(R.plurals.pages_found, found, found),
                style = Type.largeTitle.copy(fontSize = Type.title.fontSize * 1.25f),
                color = colors.ink,
            )
            val files = items.map { it.origin }.distinct().size
            Text(
                when {
                    // A PDF is drawn page by page: how far it is.
                    busy && items.any { it.pdf } ->
                        pluralStringResource(
                            R.plurals.import_ready,
                            items.size,
                            ready.size,
                            items.size,
                        )
                    items.any { it.pdf } -> pluralStringResource(R.plurals.from_files, files, files)
                    else -> pluralStringResource(R.plurals.in_photos, items.size, items.size)
                },
                style = Type.caption,
                color = colors.secondary,
            )
        }
        LazyVerticalGrid(
            // 2 columns on a phone, 3 on a tablet or in landscape, as Pages.
            columns = GridCells.Adaptive(minSize = 150.dp),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                ImportTile(scanner, item, index + 1, onCorners, onRemove)
            }
        }
        PrimaryButton(
            pluralStringResource(R.plurals.add_pages, ready.size, ready.size),
            onAdd,
            Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            enabled = !busy && ready.isNotEmpty(),
        )
    }

    if (askDiscard) {
        AlertDialog(
            onDismissRequest = { askDiscard = false },
            title = { Text(stringResource(R.string.discard_photos_title)) },
            text = { Text(stringResource(R.string.discard_photos_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        askDiscard = false
                        onBack()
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
 * A photo of the import, or a page of a PDF ([number] counts them): a tap adjusts the corners, the
 * cross removes it. TalkBack reads it as one button with Remove as an action.
 */
@Composable
private fun ImportTile(
    scanner: Scanner,
    item: ImportItem,
    number: Int,
    onCorners: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    val page = item.page
    val description =
        when {
            item.pdf -> stringResource(R.string.import_pdf_page, number)
            page == null -> stringResource(R.string.import_photo, number)
            page.found -> stringResource(R.string.import_photo_found, number)
            else -> stringResource(R.string.import_photo_kept, number)
        }
    val adjust = stringResource(R.string.adjust)
    val remove = stringResource(R.string.remove)
    Box(
        Modifier.aspectRatio(0.78f).clearAndSetSemantics {
            contentDescription = description
            if (page != null) {
                role = Role.Button
                onClick(adjust) {
                    onCorners(page.id)
                    true
                }
            }
            customActions =
                listOf(
                    CustomAccessibilityAction(remove) {
                        onRemove(item.id)
                        true
                    }
                )
        }
    ) {
        Box(
            Modifier.fillMaxSize()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF2C2A28))
                .then(page?.let { Modifier.clickable { onCorners(it.id) } } ?: Modifier)
        ) {
            if (page == null) {
                CircularProgressIndicator(
                    Modifier.align(Alignment.Center).size(28.dp),
                    color = colors.teal,
                    strokeWidth = 2.5.dp,
                )
            } else {
                PhotoQuad(scanner, page, Modifier.fillMaxSize().padding(6.dp)) { _, fit ->
                    // A page of a PDF is already straight: no corners to show.
                    page.quad
                        ?.takeUnless { item.pdf }
                        ?.let { quad ->
                            Canvas(Modifier.fillMaxSize()) {
                                drawQuad(quad.inside(fit), EDGE, 2.dp.toPx(), fill = 0.25f)
                            }
                        }
                }
                Mark(page.found, item.pdf, Modifier.align(Alignment.BottomStart).padding(8.dp))
            }
        }
        // The cross: a 48 dp target around a small circle.
        Box(
            Modifier.align(Alignment.TopEnd)
                .size(48.dp)
                .clip(RoundedCornerShape(50))
                .clickable(role = Role.Button) { onRemove(item.id) }
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(26.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
    }
}

private val EDGE = Color(0xFF3FD1BF)

/** "Page found", "Kept as is", or "PDF" for a page of a PDF. */
@Composable
private fun Mark(found: Boolean, pdf: Boolean, modifier: Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (found) Color.White else Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (found) {
            Icon(
                if (pdf) Icons.Rounded.Description else Icons.Rounded.Check,
                null,
                tint = Color(0xFF0F8C7E),
                modifier = Modifier.size(13.dp),
            )
            Spacer(Modifier.width(3.dp))
        }
        Text(
            when {
                pdf && found -> stringResource(R.string.pdf)
                found -> stringResource(R.string.page_found)
                else -> stringResource(R.string.kept_as_is)
            },
            style = Type.label.copy(fontSize = Type.label.fontSize * 0.92f),
            color = if (found) Color(0xFF0B6F64) else Color.White,
        )
    }
}
