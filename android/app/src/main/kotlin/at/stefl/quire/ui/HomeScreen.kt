package at.stefl.quire.ui

import android.text.format.DateUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.stefl.quire.R
import at.stefl.quire.store.Recent
import at.stefl.quire.store.Settings
import java.text.DateFormat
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
    /** Now, in epoch milliseconds: the dates of "Recently saved" are said from here. */
    now: Long,
    /** The pages of a document being made (0: none). */
    draftPages: Int,
    onContinue: () -> Unit,
    onScan: () -> Unit,
    /** Import: the photo picker. */
    onImport: () -> Unit,
    /** Import: Files, PDFs and pictures (spec/scanned.md). */
    onImportFiles: () -> Unit,
    onSettings: () -> Unit,
    onRetry: () -> Unit,
    onFix: (Recent) -> Unit,
    onOpen: (Recent) -> Unit,
) {
    Box(
        Modifier.fillMaxSize()
            .background(colors.ground)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // A low screen (a phone in landscape): the dock stands at the side.
            val side = maxWidth > maxHeight && maxHeight < 480.dp
            val list: @Composable (Modifier) -> Unit = { modifier ->
                Column(
                    modifier
                        .widthIn(max = MAX_WIDTH)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp)
                ) {
                    HomeList(settings, now, draftPages, onContinue, onRetry, onFix, onOpen, time)
                }
            }
            if (side) {
                Row(Modifier.fillMaxSize()) {
                    Box(
                        Modifier.weight(1f).fillMaxHeight(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        list(Modifier.fillMaxHeight())
                    }
                    Dock(onScan, onImport, onImportFiles, onSettings, vertical = true)
                }
            } else {
                Column(
                    Modifier.fillMaxHeight().align(Alignment.TopCenter),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    list(Modifier.weight(1f))
                    Box(Modifier.widthIn(max = MAX_WIDTH)) {
                        Dock(onScan, onImport, onImportFiles, onSettings, vertical = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeList(
    settings: Settings,
    now: Long,
    draftPages: Int,
    onContinue: () -> Unit,
    onRetry: () -> Unit,
    onFix: (Recent) -> Unit,
    onOpen: (Recent) -> Unit,
    time: LocalTime,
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
    if (draftPages > 0) {
        // The document being made is never hidden behind Home.
        QuireCard(Modifier.padding(top = 14.dp)) {
            CardRow(
                stringResource(R.string.continue_scan),
                subtitle = pluralStringResource(R.plurals.pages, draftPages, draftPages),
                icon = { IconWell(Icons.Rounded.CropFree) },
                onClick = onContinue,
                titleColor = colors.tealText,
            )
        }
    }
    WaitingBanner(settings, onRetry = onRetry, onFix = onFix)
    if (settings.recent.isEmpty()) {
        Box(
            Modifier.fillMaxWidth().padding(vertical = 96.dp),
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
                        listOf(
                                pluralStringResource(R.plurals.pages, entry.pages, entry.pages),
                                entry.placeName,
                                DateUtils.formatSameDayTime(
                                        entry.savedAt,
                                        now,
                                        DateFormat.MEDIUM,
                                        DateFormat.SHORT,
                                    )
                                    .toString(),
                            )
                            .joinToString(" · "),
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

/**
 * The amber banner when uploads wait, or why one stopped (a refused password, a folder that could
 * not be made, a full server): a tap opens the place, or tries again.
 */
@Composable
private fun WaitingBanner(settings: Settings, onRetry: () -> Unit, onFix: (Recent) -> Unit) {
    val failed = settings.recent.firstOrNull { it.state == Recent.State.FAILED }
    val waiting = settings.recent.filter { it.state != Recent.State.DONE }
    if (waiting.isEmpty()) return
    val title: String
    val subtitle: String
    val onClick: () -> Unit
    if (failed != null) {
        val (problem, fix) =
            when (failed.problem) {
                null,
                Recent.Problem.AUTH -> R.string.place_refused to R.string.place_refused_fix
                Recent.Problem.FOLDER -> R.string.place_no_folder to R.string.place_folder_fix
                Recent.Problem.FULL -> R.string.place_full to R.string.tap_to_try_again
                Recent.Problem.REFUSED -> R.string.place_refused_scan to R.string.tap_to_try_again
            }
        title = stringResource(problem, failed.placeName)
        subtitle = stringResource(fix)
        onClick = { onFix(failed) }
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

/**
 * Import, the big Scan button, Settings: in a row at the bottom, or [vertical] at the side. Import
 * offers Photos and Files.
 */
@Composable
private fun Dock(
    onScan: () -> Unit,
    onImport: () -> Unit,
    onImportFiles: () -> Unit,
    onSettings: () -> Unit,
    vertical: Boolean,
) {
    if (vertical) {
        Column(
            Modifier.fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ImportButton(onImport, onImportFiles)
            ScanButton(onScan)
            DockButton(Icons.Rounded.Tune, stringResource(R.string.settings), onSettings)
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, bottom = 14.dp, top = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        ImportButton(onImport, onImportFiles, Modifier.padding(bottom = 22.dp))
        ScanButton(onScan)
        DockButton(
            Icons.Rounded.Tune,
            stringResource(R.string.settings),
            onSettings,
            Modifier.padding(bottom = 22.dp),
        )
    }
}

/** The Import button of the dock: a menu of Photos and Files. */
@Composable
private fun ImportButton(onPhotos: () -> Unit, onFiles: () -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        DockButton(
            Icons.Rounded.PhotoLibrary,
            stringResource(R.string.import_photos),
            { open = true },
        )
        ImportMenu(open, { open = false }, onPhotos, onFiles)
    }
}

/** The menu of Import: Photos (the photo picker) or Files (PDFs and pictures). */
@Composable
fun ImportMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onPhotos: () -> Unit,
    onFiles: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        shape = RoundedCornerShape(14.dp),
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.photos), style = Type.body, color = colors.ink) },
            leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, null, tint = colors.ink) },
            onClick = {
                onDismiss()
                onPhotos()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.files), style = Type.body, color = colors.ink) },
            leadingIcon = { Icon(Icons.Rounded.Folder, null, tint = colors.ink) },
            onClick = {
                onDismiss()
                onFiles()
            },
        )
    }
}

/** The big teal Scan button with its word below. */
@Composable
private fun ScanButton(onScan: () -> Unit) {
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
                tint = colors.onTeal,
                modifier = Modifier.size(36.dp),
            )
        }
        Text(
            scan,
            style = Type.bodyStrong,
            color = colors.ink,
            maxLines = 1,
            modifier = Modifier.padding(top = 8.dp).clearAndSetSemantics {},
        )
    }
}

@Composable
private fun DockButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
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
        Text(
            label,
            style = Type.label,
            color = colors.ink,
            maxLines = 1,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
