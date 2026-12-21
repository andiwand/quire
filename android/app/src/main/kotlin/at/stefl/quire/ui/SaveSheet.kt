package at.stefl.quire.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import at.stefl.quire.R
import at.stefl.quire.Target
import at.stefl.quire.places.PlaceKind
import at.stefl.quire.store.Settings

/**
 * Name & save (spec/flow.md, 8): the name (suggested, editable, ".pdf" after it), the places, and
 * Save. While the text is read, the field shows the date-only name.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveSheet(
    sheetState: SheetState,
    settings: Settings,
    suggestedName: String?,
    dateOnlyName: String,
    targets: List<Target>,
    initialTarget: Target,
    pageCount: Int,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, Target) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(suggestedName ?: dateOnlyName) }
    // The suggestion replaces the field until the user types.
    var edited by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(suggestedName) { if (!edited && suggestedName != null) name = suggestedName }
    var target by remember { mutableStateOf(initialTarget) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.ground,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
        ) {
            Text(
                stringResource(R.string.save_pdf),
                style = Type.title,
                color = colors.ink,
                modifier = Modifier.padding(bottom = 14.dp),
            )
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    edited = true
                },
                label = { Text(stringResource(R.string.name)) },
                suffix = { Text(".pdf", color = colors.secondary) },
                supportingText =
                    if (suggestedName == null) {
                        {
                            Text(
                                stringResource(R.string.reading_the_text),
                                color = colors.secondary,
                            )
                        }
                    } else {
                        null
                    },
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                colors =
                    OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.teal,
                        unfocusedBorderColor = colors.teal,
                        focusedLabelColor = colors.tealText,
                        unfocusedContainerColor = colors.card,
                        focusedContainerColor = colors.card,
                        cursorColor = colors.teal,
                    ),
                modifier = Modifier.fillMaxWidth(),
            )
            SectionLabel(stringResource(R.string.save_to))
            QuireCard {
                targets.forEachIndexed { i, option ->
                    if (i > 0) RowDivider(indent = 66.dp)
                    val (title, subtitle, icon) =
                        when (option) {
                            Target.Phone ->
                                Triple(
                                    stringResource(R.string.place_phone),
                                    settings.phoneFolderName
                                        ?: stringResource(R.string.pick_folder),
                                    Icons.Rounded.Smartphone,
                                )
                            is Target.WebDavPlace ->
                                Triple(
                                    option.place.name,
                                    option.place.folder.ifEmpty { option.place.address },
                                    if (option.place.kind == PlaceKind.WEBDAV) Icons.Rounded.Dns
                                    else Icons.Rounded.Cloud,
                                )
                            Target.Share ->
                                Triple(
                                    stringResource(R.string.share),
                                    stringResource(R.string.share_more),
                                    Icons.Rounded.IosShare,
                                )
                        }
                    CardRow(
                        title = title,
                        subtitle = subtitle,
                        icon = { IconWell(icon) },
                        onClick = { target = option },
                        chevron = false,
                    ) {
                        if (target == option)
                            Icon(
                                Icons.Rounded.Check,
                                null,
                                tint = colors.teal,
                                modifier = Modifier.size(22.dp),
                            )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            PrimaryButton(
                pluralStringResource(R.plurals.save_pages, pageCount, pageCount),
                { onSave(name, target) },
                busy = saving,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}
