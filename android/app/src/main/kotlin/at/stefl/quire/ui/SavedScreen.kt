package at.stefl.quire.ui

import android.text.format.Formatter
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import at.stefl.quire.R
import at.stefl.quire.SavedResult

/**
 * Saved (spec/flow.md, 9): the check pops, where the file went (or that it waits), the file; Scan
 * another, Done. [uploaded] turns "Waiting" into "Saved" when the upload is done.
 */
@Composable
fun SavedScreen(
    result: SavedResult,
    uploaded: Boolean,
    /** The first try of the upload was refused: the place did not accept the password. */
    refused: Boolean,
    onChangePassword: () -> Unit,
    onOpen: () -> Unit,
    onScanAnother: () -> Unit,
    onDone: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { haptics.performHapticFeedback(HapticFeedbackType.Confirm) }
    val waiting = result.waiting && !uploaded
    Ground {
        // It scrolls when the screen is low (landscape, a large font); else the check sits in the
        // middle and the buttons at the bottom.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Column(
                Modifier.verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(horizontal = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Spacer(Modifier.height(12.dp))
                SavedContent(result, waiting, refused, onChangePassword, onOpen)
                Column {
                    Spacer(Modifier.height(28.dp))
                    PrimaryButton(
                        stringResource(R.string.scan_another),
                        onScanAnother,
                        icon = Icons.Rounded.CropFree,
                    )
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton(stringResource(R.string.done), onDone)
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

/** The check, where the file went, and the file. */
@Composable
private fun SavedContent(
    result: SavedResult,
    waiting: Boolean,
    refused: Boolean,
    onChangePassword: () -> Unit,
    onOpen: () -> Unit,
) {
    val context = LocalContext.current
    val pop = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) {
        pop.animateTo(
            1f,
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
        )
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.scale(pop.value)
                .size(104.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(if (waiting) colors.amber else colors.teal),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Check,
                null,
                tint = if (waiting) colors.onAmber else colors.onTeal,
                modifier = Modifier.size(56.dp),
            )
        }
        Text(
            stringResource(if (result.where == null) R.string.shared else R.string.saved),
            style = Type.largeTitle,
            color = colors.ink,
            modifier = Modifier.padding(top = 26.dp),
        )
        val line =
            when {
                result.where == null -> stringResource(R.string.shared_more)
                refused -> stringResource(R.string.place_refused, result.placeName)
                waiting -> stringResource(R.string.waiting_for, result.placeName)
                else -> stringResource(R.string.saved_to, result.where)
            }
        Text(
            line,
            style = Type.body,
            color = if (waiting) colors.onAmber else colors.secondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (refused) {
            TextButton(onClick = onChangePassword, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(
                    stringResource(R.string.change_password),
                    style = Type.bodyStrong,
                    color = colors.tealText,
                )
            }
        } else if (waiting) {
            Text(
                stringResource(R.string.waiting_more),
                style = Type.caption,
                color = colors.secondary,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(28.dp))
        QuireCard {
            CardRow(
                title = result.name,
                subtitle =
                    listOfNotNull(
                            pluralStringResource(R.plurals.pages, result.pages, result.pages),
                            Formatter.formatShortFileSize(context, result.bytes),
                            // Only when some text was read.
                            if (result.searchable) stringResource(R.string.searchable) else null,
                        )
                        .joinToString(" · "),
                icon = { PaperIcon() },
                onClick = if (result.uri != null) onOpen else null,
            )
        }
    }
}
