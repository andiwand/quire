package at.stefl.quire.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import at.stefl.quire.ImportItem
import at.stefl.quire.R
import at.stefl.quire.scan.Scanner

/** The photos picked, with the pages found in them (spec/flow.md, 4). */
@Composable
fun ImportScreen(
    scanner: Scanner,
    items: List<ImportItem>,
    onBack: () -> Unit,
    onMore: () -> Unit,
    onCorners: (String) -> Unit,
    onAdd: () -> Unit,
) {
    val ready = items.mapNotNull { it.page }
    val found = ready.count { it.found }
    val busy = ready.size < items.size
    Column(
        Modifier.fillMaxSize().background(colors.ground).statusBarsPadding().navigationBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onBack)
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.clip(RoundedCornerShape(50))
                    .background(colors.card)
                    .clickable(role = Role.Button, onClick = onMore)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Add, null, tint = colors.ink, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    stringResource(R.string.more),
                    style = Type.label.copy(fontSize = Type.caption.fontSize),
                    color = colors.ink,
                )
            }
        }
        Column(Modifier.padding(horizontal = 18.dp)) {
            Text(
                if (busy) stringResource(R.string.finding_pages)
                else pluralStringResource(R.plurals.pages_found, found, found),
                style = Type.largeTitle.copy(fontSize = Type.title.fontSize * 1.25f),
                color = colors.ink,
            )
            Text(
                pluralStringResource(R.plurals.in_photos, items.size, items.size),
                style = Type.caption,
                color = colors.secondary,
            )
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = { it.id }) { item ->
                Box(
                    Modifier.aspectRatio(0.78f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF2C2A28))
                        .then(
                            item.page?.let { page -> Modifier.clickable { onCorners(page.id) } }
                                ?: Modifier
                        )
                ) {
                    val page = item.page
                    if (page == null) {
                        CircularProgressIndicator(
                            Modifier.align(Alignment.Center).size(28.dp),
                            color = colors.teal,
                            strokeWidth = 2.5.dp,
                        )
                    } else {
                        PhotoQuad(scanner, page, Modifier.fillMaxSize().padding(6.dp)) { _, fit ->
                            page.quad?.let { quad ->
                                Canvas(Modifier.fillMaxSize()) {
                                    drawQuad(quad.inside(fit), EDGE, 2.dp.toPx(), fill = 0.25f)
                                }
                            }
                        }
                        Mark(page.found, Modifier.align(Alignment.BottomStart).padding(8.dp))
                    }
                }
            }
        }
        PrimaryButton(
            pluralStringResource(R.plurals.add_pages, ready.size, ready.size),
            onAdd,
            Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            enabled = !busy && ready.isNotEmpty(),
        )
    }
}

private val EDGE = Color(0xFF3FD1BF)

/** "Page found" or "Kept as is". */
@Composable
private fun Mark(found: Boolean, modifier: Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (found) Color.White else Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (found) {
            Icon(
                Icons.Rounded.Check,
                null,
                tint = Color(0xFF0F8C7E),
                modifier = Modifier.size(13.dp),
            )
            Spacer(Modifier.width(3.dp))
        }
        Text(
            stringResource(if (found) R.string.page_found else R.string.kept_as_is),
            style = Type.label.copy(fontSize = Type.label.fontSize * 0.92f),
            color = if (found) Color(0xFF0B6F64) else Color.White,
        )
    }
}
