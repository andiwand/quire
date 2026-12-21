package at.stefl.quire.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.stefl.quire.R
import at.stefl.quire.scan.FileSize
import at.stefl.quire.scan.Look
import at.stefl.quire.scan.Page
import at.stefl.quire.scan.Scanner

/** How wide the content of a screen gets: on a tablet or in landscape it stays in the middle. */
val MAX_WIDTH = 600.dp

/**
 * The ground of a screen: its colour to the edges, the content clear of the system bars and the
 * cutout, at most [maxWidth] wide in the middle.
 */
@Composable
fun Ground(
    modifier: Modifier = Modifier,
    color: Color = colors.ground,
    maxWidth: Dp = MAX_WIDTH,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        Modifier.fillMaxSize().background(color).windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier.fillMaxHeight().widthIn(max = maxWidth).fillMaxWidth(),
            horizontalAlignment = horizontalAlignment,
            content = content,
        )
    }
}

/** A white rounded card on the grey ground; no shadow (the design's depth rule). */
@Composable
fun QuireCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.card),
        content = content,
    )
}

/** The small grey label above a card. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = Type.caption,
        color = colors.secondary,
        modifier = modifier.padding(start = 6.dp, top = 22.dp, bottom = 8.dp),
    )
}

/** The primary button: teal, rounded, full width. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        shape = RoundedCornerShape(16.dp),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = colors.teal,
                contentColor = colors.onTeal,
                // Busy keeps its teal; not ready yet is grey.
                disabledContainerColor = if (busy) colors.teal else colors.track,
                disabledContentColor = if (busy) colors.onTeal else colors.secondary,
            ),
        contentPadding = PaddingValues(horizontal = 20.dp),
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(
                Modifier.size(22.dp),
                strokeWidth = 2.5.dp,
                color = colors.onTeal,
            )
        } else {
            if (icon != null) {
                Icon(icon, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = Type.headline)
        }
    }
}

/** The second button: a white card with dark text. */
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors =
            ButtonDefaults.buttonColors(containerColor = colors.card, contentColor = colors.ink),
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        Text(text, style = Type.headline)
    }
}

/** A round white back button, as in the design. */
@Composable
fun BackButton(onClick: () -> Unit, dark: Boolean = false) {
    IconButton(
        onClick = onClick,
        colors =
            IconButtonDefaults.iconButtonColors(
                containerColor = if (dark) Color.White.copy(alpha = 0.14f) else colors.card,
                contentColor = if (dark) Color.White else colors.ink,
            ),
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.ArrowBack,
            stringResource(R.string.back),
            Modifier.size(20.dp),
        )
    }
}

/** A small rounded square with an icon in light teal (the design's icon wells). */
@Composable
fun IconWell(
    icon: ImageVector,
    size: Dp = 36.dp,
    tint: Color = colors.tealText,
    background: Color = colors.tealLight,
) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.55f))
    }
}

/** A row of a card: an optional icon, a title, a line below, and what is at its end. */
@Composable
fun CardRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    chevron: Boolean = onClick != null,
    titleColor: Color = colors.ink,
    titleLines: Int = 2,
    /** Not null: a row to choose (a radio button for TalkBack), [onClick] chooses it. */
    selected: Boolean? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(
                when {
                    onClick == null -> Modifier
                    selected != null ->
                        Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick)
                    else -> Modifier.clickable(onClick = onClick)
                }
            )
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            icon()
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = Type.bodyStrong,
                color = titleColor,
                maxLines = titleLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = Type.caption,
                    color = colors.secondary,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) trailing()
        if (chevron) {
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                null,
                tint = colors.secondary.copy(alpha = 0.6f),
            )
        }
    }
}

/** The line between rows of a card, indented as far as the text. */
@Composable
fun RowDivider(indent: Dp = 16.dp) {
    HorizontalDivider(
        Modifier.padding(start = indent, end = 16.dp),
        color = colors.line,
        thickness = 0.5.dp,
    )
}

/** A row with a switch: one stop for TalkBack, the whole row turns it. */
@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    subtitle: String? = null,
) {
    CardRow(
        title = title,
        subtitle = subtitle,
        modifier = Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange),
        chevron = false,
    ) {
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors =
                SwitchDefaults.colors(
                    checkedTrackColor = colors.teal,
                    checkedThumbColor = Color.White,
                    uncheckedTrackColor = colors.track,
                    uncheckedBorderColor = colors.track,
                    uncheckedThumbColor = Color.White,
                ),
        )
    }
}

/** The segmented control of the looks (and the kinds of place): a grey track, a white pill. */
@Composable
fun <T> Segmented(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
) {
    val track = if (dark) Color.White.copy(alpha = 0.12f) else colors.track
    val pill = if (dark) Color.White.copy(alpha = 0.28f) else colors.pill
    // 3 dp of track around 42 dp segments: 48 dp to touch; taller when the text is large.
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(track)
            .padding(3.dp)
            .height(IntrinsicSize.Min)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (option in options) {
            val isSelected = option == selected
            Box(
                Modifier.weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = 42.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) pill else Color.Transparent)
                    .selectable(isSelected, role = Role.Tab) { onSelect(option) }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                // One line: a long word at a large font gets smaller rather than cut.
                BasicText(
                    label(option),
                    style =
                        (if (isSelected) Type.label.copy(fontSize = 14.sp)
                            else Type.caption.copy(fontSize = 14.sp))
                            .copy(
                                color = if (dark) Color.White else colors.ink,
                                textAlign = TextAlign.Center,
                            ),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 14.sp),
                )
            }
        }
    }
}

/** The name of a look, from the string resources. */
@Composable
fun lookName(look: Look): String =
    stringResource(
        when (look) {
            Look.AUTO -> R.string.look_auto
            Look.COLOUR -> R.string.look_colour
            Look.GREY -> R.string.look_grey
            Look.BW -> R.string.look_bw
        }
    )

/**
 * The look of a page as the screens say it: [chosen], and for Auto what it [picked] ("Auto · B&W")
 * once it is known.
 */
@Composable
fun lookLabel(chosen: Look, picked: Look?): String =
    if (chosen == Look.AUTO && picked != null && picked != Look.AUTO) {
        stringResource(R.string.look_auto_chose, lookName(picked))
    } else {
        lookName(chosen)
    }

/** The name of a file size, from the string resources. */
@Composable
fun fileSizeName(size: FileSize): String =
    stringResource(
        when (size) {
            FileSize.SMALL -> R.string.file_size_small
            FileSize.STANDARD -> R.string.file_size_standard
            FileSize.BEST -> R.string.file_size_best
        }
    )

/** A page as it will be in the PDF, drawn when it is ready ([look] null: not known yet). */
@Composable
fun PagePicture(
    scanner: Scanner,
    page: Page,
    look: Look?,
    side: Int,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
) {
    val bitmap by
        produceState<Bitmap?>(null, page.id, page.quad, page.rotation, look, side) {
            if (look == null) return@produceState
            // A page deleted while it is drawn has no photo any more: it stays empty.
            value = runCatching { scanner.picture(page, look, side) }.getOrNull()
        }
    val current = bitmap
    if (current == null) {
        Box(
            modifier.background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = colors.teal)
        }
    } else {
        Image(current.asImageBitmap(), null, modifier, contentScale = contentScale)
    }
}

/** The photo of a page, as it was taken. */
@Composable
fun SourcePicture(
    scanner: Scanner,
    page: Page,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val bitmap by
        produceState<Bitmap?>(null, page.id) {
            value = runCatching { scanner.source(page) }.getOrNull()
        }
    bitmap?.let { Image(it.asImageBitmap(), null, modifier, contentScale = contentScale) }
        ?: Box(modifier.background(Color(0xFF3A3A3C)))
}

/** A round count badge; it grows with the number and the font size. */
@Composable
fun Badge(count: Int, modifier: Modifier = Modifier) {
    NumberBadge("$count", colors.teal, colors.onTeal, modifier)
}

/** A number in a pill: round for one digit, wider for more, taller with a large font. */
@Composable
fun NumberBadge(text: String, background: Color, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.label, color = color, maxLines = 1)
    }
}
