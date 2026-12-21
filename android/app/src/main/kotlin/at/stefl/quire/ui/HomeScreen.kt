package at.stefl.quire.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.stefl.quire.R
import at.stefl.quire.store.Recent
import at.stefl.quire.store.Settings
import java.time.LocalTime

/** The greeting by the time of day (spec/flow.md). */
fun greeting(time: LocalTime): Int =
    when {
        time.hour < 12 -> R.string.good_morning
        time.hour < 18 -> R.string.good_afternoon
        else -> R.string.good_evening
    }

@Composable
fun HomeScreen(
    settings: Settings,
    time: LocalTime,
    onScan: () -> Unit,
    onImport: () -> Unit,
    onSettings: () -> Unit,
    onRetry: () -> Unit,
    onOpen: (Recent) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(colors.ground)) {
        Column(
            Modifier.weight(1f)
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = 18.dp)
        ) {
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                AppMark(28)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.app_name), style = Type.bodyStrong, color = colors.ink)
            }
            Text(
                stringResource(greeting(time)),
                style = Type.largeTitle,
                color = colors.ink,
                modifier = Modifier.padding(top = 18.dp, bottom = 4.dp),
            )
            WaitingBanner(settings, onRetry = onRetry, onSettings = onSettings)
            if (settings.recent.isEmpty()) {
                Box(
                    Modifier.fillMaxWidth().padding(top = 96.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.nothing_scanned),
                        style = Type.body,
                        color = colors.secondary,
                    )
                }
            } else {
                SectionLabel(stringResource(R.string.recently_saved))
                QuireCard {
                    settings.recent.forEachIndexed { i, entry ->
                        if (i > 0) RowDivider(indent = 68.dp)
                        CardRow(
                            title = entry.name.removeSuffix(".pdf"),
                            subtitle =
                                pluralStringResource(R.plurals.pages, entry.pages, entry.pages) +
                                    " · " +
                                    entry.placeName,
                            icon = { PaperIcon() },
                            onClick = { onOpen(entry) },
                            chevron = false,
                        ) {
                            StateIcon(entry.state)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
        Dock(onScan = onScan, onImport = onImport, onSettings = onSettings)
    }
}

/** The amber banner when uploads wait, or the red word when a server refused the password. */
@Composable
private fun WaitingBanner(settings: Settings, onRetry: () -> Unit, onSettings: () -> Unit) {
    val failed = settings.recent.firstOrNull { it.state == Recent.State.FAILED }
    val waiting = settings.recent.filter { it.state != Recent.State.DONE }
    if (waiting.isEmpty()) return
    val title: String
    val subtitle: String
    val onClick: () -> Unit
    if (failed != null) {
        title = stringResource(R.string.place_refused, failed.placeName)
        subtitle = stringResource(R.string.place_refused_fix)
        onClick = onSettings
    } else {
        val places = waiting.map { it.placeName }.distinct()
        title =
            if (places.size == 1) {
                pluralStringResource(
                    R.plurals.scans_wait_for,
                    waiting.size,
                    waiting.size,
                    places[0],
                )
            } else {
                pluralStringResource(R.plurals.scans_wait, waiting.size, waiting.size)
            }
        subtitle = stringResource(R.string.uploads_by_itself)
        onClick = onRetry
    }
    Row(
        Modifier.padding(top = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.amber)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (failed != null) Icons.Rounded.ErrorOutline else Icons.Rounded.CloudOff,
            null,
            tint = colors.onAmber,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                title,
                style = Type.bodyStrong.copy(fontSize = Type.caption.fontSize * 1.1f),
                color = colors.onAmber,
            )
            Text(subtitle, style = Type.caption, color = colors.onAmber)
        }
    }
}

@Composable
private fun StateIcon(state: Recent.State) {
    val (icon, tint, description) =
        when (state) {
            Recent.State.DONE -> Triple(Icons.Rounded.Check, colors.teal, R.string.state_done)
            Recent.State.WAITING ->
                Triple(Icons.Rounded.CloudUpload, colors.onAmber, R.string.state_waiting)
            Recent.State.FAILED ->
                Triple(Icons.Rounded.ErrorOutline, colors.red, R.string.state_failed)
        }
    Icon(icon, stringResource(description), tint = tint, modifier = Modifier.size(20.dp))
}

/** A small sheet of paper with lines: the picture of a saved document (no copy is kept). */
@Composable
fun PaperIcon() {
    Canvas(Modifier.size(width = 36.dp, height = 44.dp)) {
        drawRoundRect(Color.White, cornerRadius = CornerRadius(4.dp.toPx()))
        drawRoundRect(
            Color(0xFFE5E5EA),
            cornerRadius = CornerRadius(4.dp.toPx()),
            style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()),
        )
        val line = 1.6.dp.toPx()
        drawRect(
            Color(0xFFD9A13B),
            Offset(size.width * 0.18f, size.height * 0.14f),
            Size(size.width * 0.14f, size.height * 0.1f),
        )
        for ((i, w) in listOf(0.5f, 0.64f, 0.56f, 0.64f, 0.4f).withIndex()) {
            drawRect(
                Color(0xFFB8BCC4),
                Offset(size.width * 0.18f, size.height * (0.34f + i * 0.12f)),
                Size(size.width * w, line),
            )
        }
    }
}

/** The app icon, small: the glyph on a teal tile. */
@Composable
fun AppMark(sizeDp: Int) {
    Box(
        Modifier.size(sizeDp.dp)
            .clip(RoundedCornerShape((sizeDp * 0.24f).dp))
            .background(colors.teal),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_glyph),
            null,
            tint = Color.Unspecified,
            modifier = Modifier.size(sizeDp.dp),
        )
    }
}

/** Import, the big Scan button, Settings. */
@Composable
private fun Dock(onScan: () -> Unit, onImport: () -> Unit, onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 28.dp, end = 28.dp, bottom = 14.dp, top = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        DockButton(Icons.Rounded.PhotoLibrary, stringResource(R.string.import_photos), onImport)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val scan = stringResource(R.string.scan)
            Box(
                Modifier.shadow(
                        14.dp,
                        CircleShape,
                        ambientColor = colors.teal,
                        spotColor = colors.teal,
                    )
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(colors.teal)
                    .clickable(role = Role.Button, onClick = onScan)
                    .semantics { contentDescription = scan },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.CropFree,
                    null,
                    tint = if (colors.ground == Color.Black) Color.Black else Color.White,
                    modifier = Modifier.size(36.dp),
                )
            }
            Text(
                scan,
                style = Type.bodyStrong,
                color = colors.ink,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        DockButton(Icons.Rounded.Tune, stringResource(R.string.settings), onSettings)
    }
}

@Composable
private fun DockButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier.padding(bottom = 22.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(colors.card),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = colors.ink, modifier = Modifier.size(24.dp))
        }
        Text(label, style = Type.label, color = colors.ink, modifier = Modifier.padding(top = 6.dp))
    }
}
