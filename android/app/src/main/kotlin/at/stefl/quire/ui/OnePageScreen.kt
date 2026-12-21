package at.stefl.quire.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import at.stefl.quire.R
import at.stefl.quire.scan.Look
import at.stefl.quire.scan.Page
import at.stefl.quire.scan.Scanner

/**
 * One page (spec/flow.md, 7): the page large, swiped through the document; Rotate, Corners, Look
 * (its own, over the document's), Retake, Delete in a floating bar.
 */
@Composable
fun OnePageScreen(
    scanner: Scanner,
    pages: List<Page>,
    pageId: String,
    documentLook: Look,
    onBack: () -> Unit,
    onShown: (String) -> Unit,
    onRotate: (Page) -> Unit,
    onCorners: (Page) -> Unit,
    onLook: (Page, Look?) -> Unit,
    onRetake: (Page) -> Unit,
    onDelete: (Page) -> Unit,
) {
    val start = pages.indexOfFirst { it.id == pageId }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = start) { pages.size }
    val current = pages.getOrNull(pager.currentPage)
    LaunchedEffect(current?.id) { current?.let { onShown(it.id) } }
    var lookMenu by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize()
            .background(Color(0xFF1C1C1E))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onBack, dark = true)
            Text(
                stringResource(R.string.page_of, pager.currentPage + 1, pages.size),
                style = Type.headline,
                color = Color.White,
                modifier = Modifier.weight(1f).padding(end = 48.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { pages[it].id }) { index
            ->
            val page = pages[index]
            Box(
                Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                PagePicture(
                    scanner,
                    page,
                    page.lookIn(documentLook),
                    side = 1600,
                    modifier =
                        Modifier.shadow(12.dp, RoundedCornerShape(4.dp))
                            .clip(RoundedCornerShape(4.dp)),
                )
            }
        }
        if (current != null) {
            Row(
                Modifier.padding(16.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.White)
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                Tool(Icons.AutoMirrored.Rounded.RotateRight, stringResource(R.string.rotate)) {
                    onRotate(current)
                }
                Tool(Icons.Rounded.Crop, stringResource(R.string.corners)) { onCorners(current) }
                Box {
                    Tool(Icons.Rounded.Contrast, stringResource(R.string.look)) { lookMenu = true }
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
                    onDelete(current)
                }
            }
        }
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

@Composable
private fun Tool(
    icon: ImageVector,
    label: String,
    tint: Color = Color(0xFF1C1C1E),
    onClick: () -> Unit,
) {
    Column(
        Modifier.clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.size(2.dp))
        Text(label, style = Type.label, color = tint)
    }
}
