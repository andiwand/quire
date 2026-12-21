package at.stefl.quire.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.stefl.quire.R
import at.stefl.quire.scan.Look
import at.stefl.quire.scan.Page
import at.stefl.quire.scan.Scanner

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
                contentColor = if (colors.ground == Color.Black) Color.Black else Color.White,
            ),
        contentPadding = PaddingValues(horizontal = 20.dp),
        modifier = modifier.fillMaxWidth().height(56.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(
                Modifier.size(22.dp),
                strokeWidth = 2.5.dp,
                color = Color.White,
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
        modifier = modifier.fillMaxWidth().height(56.dp),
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
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = Type.caption,
                    color = colors.secondary,
                    maxLines = 2,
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

/** A row with a switch. */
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
        modifier = Modifier.clickable(role = Role.Switch) { onChange(!checked) },
        chevron = false,
    ) {
        Switch(
            checked = checked,
            onCheckedChange = onChange,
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
    val pill = if (dark) Color.White.copy(alpha = 0.28f) else colors.card
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(track).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (option in options) {
            val isSelected = option == selected
            Box(
                Modifier.weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) pill else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(option) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(option),
                    style =
                        if (isSelected) Type.label.copy(fontSize = 14.sp)
                        else Type.caption.copy(fontSize = 14.sp),
                    color = if (dark) Color.White else colors.ink,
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
            Look.COLOUR -> R.string.look_colour
            Look.GREY -> R.string.look_grey
            Look.BW -> R.string.look_bw
        }
    )

/** A page as it will be in the PDF, drawn when it is ready. */
@Composable
fun PagePicture(
    scanner: Scanner,
    page: Page,
    look: Look,
    side: Int,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
) {
    val bitmap by
        produceState<Bitmap?>(null, page.id, page.quad, page.rotation, look, side) {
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

/** A round count badge. */
@Composable
fun Badge(count: Int, modifier: Modifier = Modifier) {
    Box(
        modifier.size(22.dp).clip(CircleShape).background(colors.teal),
        contentAlignment = Alignment.Center,
    ) {
        Text("$count", style = Type.label, color = Color.White)
    }
}
