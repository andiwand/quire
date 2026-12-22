package at.stefl.quire.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import at.stefl.quire.R
import at.stefl.quire.Target
import at.stefl.quire.places.PlaceKind
import at.stefl.quire.store.Settings
import kotlinx.coroutines.launch

/**
 * Name & save (spec/flow.md, 8): the name (suggested, editable, ".pdf" after it), the places, Look
 * scanned, Protect with a password and Save. While the text is read, the field shows the date-only
 * name.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveSheet(
    sheetState: SheetState,
    settings: Settings,
    suggestedName: String?,
    /** The name typed (null: the suggestion); kept by the model while the sheet is closed. */
    typedName: String?,
    onName: (String) -> Unit,
    dateOnlyName: String,
    targets: List<Target>,
    initialTarget: Target,
    pageCount: Int,
    saving: Boolean,
    /** Look scanned (spec/scanned.md), kept in [settings]. */
    onLookScanned: (Boolean) -> Unit,
    /** Protect with a password (spec/pdf.md): kept by the model for this document only. */
    protect: Boolean,
    onProtect: (Boolean) -> Unit,
    password: String,
    onPassword: (String) -> Unit,
    passwordAgain: String,
    onPasswordAgain: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, Target) -> Unit,
) {
    val scope = rememberCoroutineScope()
    // The suggestion fills the field until the user types.
    val name = typedName ?: suggestedName ?: dateOnlyName
    // The place by its key, so it outlives a rotation.
    var targetKey by rememberSaveable { mutableStateOf(initialTarget.key) }
    val target = targets.firstOrNull { it.key == targetKey } ?: initialTarget
    val passwordsDiffer = passwordAgain.isNotEmpty() && password != passwordAgain
    val passwordReady = !protect || (password.isNotEmpty() && password == passwordAgain)
    val fieldColors =
        OutlinedTextFieldDefaults.colors(
            focusedBorderColor = colors.teal,
            unfocusedBorderColor = colors.teal,
            focusedLabelColor = colors.tealText,
            unfocusedContainerColor = colors.card,
            focusedContainerColor = colors.card,
            cursorColor = colors.teal,
            errorBorderColor = colors.red,
            errorLabelColor = colors.redText,
            errorContainerColor = colors.card,
            errorCursorColor = colors.red,
        )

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
                // A name is one line.
                onValueChange = { onName(it.replace('\n', ' ')) },
                singleLine = true,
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
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            SectionLabel(stringResource(R.string.save_to))
            QuireCard(Modifier.selectableGroup()) {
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
                        onClick = { targetKey = option.key },
                        chevron = false,
                        selected = target == option,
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
            Spacer(Modifier.height(14.dp))
            QuireCard {
                SwitchRow(
                    stringResource(R.string.look_scanned),
                    settings.lookScanned,
                    onLookScanned,
                    subtitle = stringResource(R.string.look_scanned_more),
                )
                RowDivider()
                SwitchRow(
                    stringResource(R.string.protect_password),
                    protect,
                    onProtect,
                    subtitle = stringResource(R.string.protect_password_more),
                )
            }
            if (protect) {
                Spacer(Modifier.height(14.dp))
                PasswordField(
                    password,
                    onPassword,
                    stringResource(R.string.pdf_password),
                    fieldColors,
                    ImeAction.Next,
                )
                Spacer(Modifier.height(10.dp))
                PasswordField(
                    passwordAgain,
                    onPasswordAgain,
                    stringResource(R.string.pdf_password_again),
                    fieldColors,
                    ImeAction.Done,
                    error =
                        if (passwordsDiffer) stringResource(R.string.passwords_differ) else null,
                )
            }
            Spacer(Modifier.height(18.dp))
            PrimaryButton(
                pluralStringResource(R.plurals.save_pages, pageCount, pageCount),
                { onSave(name, target) },
                enabled = passwordReady,
                busy = saving,
            )
            Spacer(Modifier.height(10.dp))
            // The sheet slides away first, as when it is swiped down.
            SecondaryButton(
                stringResource(R.string.cancel),
                {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
                },
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * A password of the PDF: hidden, not suggested or corrected by the keyboard. [error] is said under
 * it (and to TalkBack).
 */
@Composable
private fun PasswordField(
    value: String,
    onValue: (String) -> Unit,
    label: String,
    fieldColors: TextFieldColors,
    imeAction: ImeAction,
    error: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        singleLine = true,
        label = { Text(label) },
        isError = error != null,
        supportingText = error?.let { { Text(it, color = colors.redText) } },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions =
            KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                imeAction = imeAction,
            ),
        shape = RoundedCornerShape(16.dp),
        colors = fieldColors,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** A place of the sheet as a short text, to keep the choice. */
private val Target.key: String
    get() =
        when (this) {
            Target.Phone -> "phone"
            Target.Share -> "share"
            is Target.WebDavPlace -> "place:${place.id}"
        }
