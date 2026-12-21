package at.stefl.quire.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import at.stefl.quire.PlaceCheck
import at.stefl.quire.R
import at.stefl.quire.places.Address
import at.stefl.quire.places.Place
import at.stefl.quire.places.PlaceKind
import at.stefl.quire.places.WebDavUrls
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The fields of a place, checked and kept by [onCheck]. */
class PlaceForm(
    val kind: PlaceKind,
    val name: String,
    val address: String,
    val user: String,
    val password: String,
    val folder: String,
)

/**
 * Add a place (spec/flow.md, 11): the kind, the address, the user, the app password, the folder;
 * Check and add. A place that exists can be changed or deleted here.
 */
@Composable
fun EditPlaceScreen(
    place: Place?,
    waiting: Int,
    onCancel: () -> Unit,
    onCheck: suspend (PlaceForm, Boolean) -> PlaceCheck,
    onDelete: (shareWaiting: Boolean) -> Unit,
) {
    var kind by rememberSaveable { mutableStateOf(place?.kind ?: PlaceKind.NEXTCLOUD) }
    var name by rememberSaveable { mutableStateOf(place?.name ?: "") }
    var address by rememberSaveable { mutableStateOf(place?.address ?: "") }
    var user by rememberSaveable { mutableStateOf(place?.user ?: "") }
    // Not saveable: a password is not written into the saved state of the screen.
    var password by remember { mutableStateOf("") }
    var folder by rememberSaveable { mutableStateOf(place?.folder ?: "Scans") }
    // Not saved: a check does not outlive the screen.
    var checking by remember { mutableStateOf<Job?>(null) }
    var error by rememberSaveable { mutableStateOf<PlaceCheck?>(null) }
    var askHttp by rememberSaveable { mutableStateOf(false) }
    var askDelete by rememberSaveable { mutableStateOf(false) }
    var askLeave by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Something typed that Cancel would throw away.
    val changed =
        kind != (place?.kind ?: PlaceKind.NEXTCLOUD) ||
            name != (place?.name ?: "") ||
            address != (place?.address ?: "") ||
            user != (place?.user ?: "") ||
            password.isNotEmpty() ||
            folder != (place?.folder ?: "Scans")

    fun check(allowHttp: Boolean) {
        error = null
        checking = scope.launch {
            val result = onCheck(PlaceForm(kind, name, address, user, password, folder), allowHttp)
            checking = null
            when (result) {
                PlaceCheck.OK -> onCancel()
                PlaceCheck.ASK_HTTP -> askHttp = true
                else -> error = result
            }
        }
    }

    /** Cancel: stops a check that runs; else leaves, after asking if something was typed. */
    fun cancel() {
        val job = checking
        when {
            job != null -> {
                job.cancel()
                checking = null
            }
            changed -> askLeave = true
            else -> onCancel()
        }
    }
    BackHandler(onBack = ::cancel)

    /** A field changed: the error of the last check is about the old text. */
    fun edited() {
        error = null
    }

    Ground(Modifier.imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextAction(stringResource(R.string.cancel), colors.tealText, ::cancel)
            Spacer(Modifier.weight(1f))
            Text(
                stringResource(if (place == null) R.string.new_place else R.string.edit_place),
                style = Type.headline,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(80.dp))
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)
        ) {
            Spacer(Modifier.height(10.dp))
            Segmented(
                PlaceKind.entries,
                kind,
                { it.label },
                {
                    kind = it
                    edited()
                },
            )
            Spacer(Modifier.height(16.dp))
            QuireCard {
                Field(
                    stringResource(R.string.address),
                    address,
                    {
                        address = it
                        edited()
                    },
                    "cloud.example.com",
                    KeyboardType.Uri,
                )
                RowDivider()
                Field(
                    stringResource(R.string.user),
                    user,
                    {
                        user = it
                        edited()
                    },
                    "",
                    KeyboardType.Email,
                )
                RowDivider()
                Field(
                    stringResource(R.string.app_password),
                    password,
                    {
                        password = it
                        edited()
                    },
                    if (place != null) stringResource(R.string.password_unchanged) else "",
                    KeyboardType.Password,
                    secret = true,
                )
                RowDivider()
                Field(
                    stringResource(R.string.folder),
                    folder,
                    {
                        folder = it
                        edited()
                    },
                    "Scans",
                    KeyboardType.Uri,
                )
                RowDivider()
                Field(
                    stringResource(R.string.place_name),
                    name,
                    {
                        name = it
                        edited()
                    },
                    // An empty name is the host of the address (spec/places.md): shown as such.
                    hostOf(address) ?: stringResource(R.string.name_from_host),
                    KeyboardType.Text,
                )
            }
            Text(
                stringResource(
                    when (kind) {
                        PlaceKind.NEXTCLOUD -> R.string.hint_nextcloud
                        PlaceKind.OWNCLOUD -> R.string.hint_owncloud
                        PlaceKind.WEBDAV -> R.string.hint_webdav
                    }
                ),
                style = Type.caption,
                color = colors.secondary,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            )
            error?.let { ErrorBox(it) }
            if (place != null) {
                Spacer(Modifier.height(18.dp))
                QuireCard {
                    CardRow(
                        stringResource(R.string.delete_place),
                        onClick = { askDelete = true },
                        chevron = false,
                        titleColor = colors.red,
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
        }
        PrimaryButton(
            stringResource(if (place == null) R.string.check_and_add else R.string.check_and_save),
            { check(allowHttp = false) },
            Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            enabled =
                address.isNotBlank() &&
                    user.isNotBlank() &&
                    (password.isNotEmpty() || place != null),
            busy = checking != null,
        )
        if (checking != null) {
            Text(
                stringResource(R.string.checking_cancel),
                style = Type.caption,
                color = colors.secondary,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 8.dp),
            )
        }
    }

    if (askLeave) {
        AlertDialog(
            onDismissRequest = { askLeave = false },
            title = {
                Text(
                    stringResource(
                        if (place == null) R.string.discard_place_title
                        else R.string.discard_changes_title
                    )
                )
            },
            text = { Text(stringResource(R.string.discard_place_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        askLeave = false
                        onCancel()
                    }
                ) {
                    Text(stringResource(R.string.discard), color = colors.red)
                }
            },
            dismissButton = {
                TextButton(onClick = { askLeave = false }) {
                    Text(stringResource(R.string.keep_editing), color = colors.tealText)
                }
            },
            containerColor = colors.card,
        )
    }

    if (askHttp) {
        AlertDialog(
            onDismissRequest = { askHttp = false },
            title = { Text(stringResource(R.string.http_title)) },
            text = { Text(stringResource(R.string.http_text, address.trim())) },
            confirmButton = {
                TextButton(
                    onClick = {
                        askHttp = false
                        check(allowHttp = true)
                    }
                ) {
                    Text(stringResource(R.string.use_http), color = colors.tealText)
                }
            },
            dismissButton = {
                TextButton(onClick = { askHttp = false }) {
                    Text(stringResource(R.string.cancel), color = colors.tealText)
                }
            },
            containerColor = colors.card,
        )
    }
    if (askDelete && place != null) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text(stringResource(R.string.delete_place_title, place.name)) },
            text = {
                Text(
                    if (waiting > 0)
                        pluralStringResource(R.plurals.delete_place_waiting, waiting, waiting)
                    else stringResource(R.string.delete_place_text)
                )
            },
            confirmButton = {
                if (waiting > 0) {
                    TextButton(onClick = { onDelete(true) }) {
                        Text(stringResource(R.string.share_and_delete), color = colors.tealText)
                    }
                }
                TextButton(onClick = { onDelete(false) }) {
                    Text(stringResource(R.string.delete_anyway), color = colors.red)
                }
            },
            dismissButton = {
                TextButton(onClick = { askDelete = false }) {
                    Text(stringResource(R.string.cancel), color = colors.tealText)
                }
            },
            containerColor = colors.card,
        )
    }
}

@Composable
private fun ErrorBox(error: PlaceCheck) {
    val text =
        when (error) {
            PlaceCheck.AUTH -> R.string.error_auth
            PlaceCheck.NO_ANSWER -> R.string.error_no_answer
            PlaceCheck.MOVED -> R.string.error_moved
            PlaceCheck.FOLDER -> R.string.error_folder
            PlaceCheck.HTTP_REFUSED -> R.string.error_http
            else -> R.string.error_address
        }
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.red.copy(alpha = 0.12f))
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.ErrorOutline,
            null,
            tint = colors.redText,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(text),
            style = Type.caption.copy(fontSize = Type.body.fontSize * 0.9f),
            color = colors.redText,
        )
    }
}

/** The host of a typed address, or null: what an empty name becomes. */
private fun hostOf(address: String): String? =
    when (val a = WebDavUrls.address(address, allowHttp = true)) {
        is Address.Ok -> a.url.host
        is Address.AskForHttp -> a.url.host
        else -> null
    }

/**
 * A row of the form: the label on the left, the field on the right; with a large font the label
 * stands above the field. The label is part of the field, so TalkBack says it with the field and a
 * tap on it types there.
 */
@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    keyboard: KeyboardType,
    secret: Boolean = false,
) {
    val stacked = LocalDensity.current.fontScale > 1.3f
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = Type.body.copy(color = colors.ink),
        cursorBrush = SolidColor(colors.teal),
        visualTransformation =
            if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions =
            KeyboardOptions(
                keyboardType = keyboard,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Next,
            ),
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        decorationBox = { inner ->
            val labelText: @Composable () -> Unit = {
                Text(
                    label,
                    style = Type.bodyStrong.copy(fontSize = Type.body.fontSize * 0.94f),
                    color = colors.ink,
                    modifier = if (stacked) Modifier else Modifier.width(124.dp),
                )
            }
            val field: @Composable (Modifier) -> Unit = { modifier ->
                Box(modifier) {
                    if (value.isEmpty())
                        Text(
                            placeholder,
                            style = Type.body,
                            color = colors.secondary.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    inner()
                }
            }
            if (stacked) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    labelText()
                    field(Modifier.fillMaxWidth().padding(top = 4.dp))
                }
            } else {
                Row(
                    Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    labelText()
                    field(Modifier.weight(1f).padding(vertical = 14.dp))
                }
            }
        },
    )
}
