package at.stefl.quire.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import at.stefl.quire.BuildConfig
import at.stefl.quire.R
import at.stefl.quire.places.PlaceKind
import at.stefl.quire.scan.FileSize
import at.stefl.quire.scan.Languages
import at.stefl.quire.scan.Look
import at.stefl.quire.store.Settings

/** Settings (spec/flow.md, 10): places, scanning, text, names, about. */
@Composable
fun SettingsScreen(
    settings: Settings,
    onBack: () -> Unit,
    onPhoneFolder: () -> Unit,
    onPlace: (String?) -> Unit,
    onChange: ((Settings) -> Settings) -> Unit,
    onMessage: (Int) -> Unit,
    onLink: (Int) -> Unit,
) {
    Ground {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) { BackButton(onBack) }
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
        ) {
            Text(
                stringResource(R.string.settings),
                style = Type.largeTitle,
                color = colors.ink,
                modifier = Modifier.padding(top = 4.dp),
            )

            SectionLabel(stringResource(R.string.places))
            QuireCard {
                CardRow(
                    stringResource(R.string.place_phone),
                    subtitle =
                        lastUsed(
                            settings.phoneFolderName ?: stringResource(R.string.phone_folder_none),
                            settings.lastPlace == Settings.PHONE,
                        ),
                    icon = { IconWell(Icons.Rounded.Smartphone) },
                    onClick = onPhoneFolder,
                )
                for (place in settings.places) {
                    RowDivider(indent = 66.dp)
                    CardRow(
                        place.name,
                        subtitle =
                            lastUsed(
                                place.folder.ifEmpty { place.address },
                                settings.lastPlace == place.id,
                            ),
                        icon = {
                            IconWell(
                                if (place.kind == PlaceKind.WEBDAV) Icons.Rounded.Dns
                                else Icons.Rounded.Cloud
                            )
                        },
                        onClick = { onPlace(place.id) },
                    )
                }
                RowDivider(indent = 66.dp)
                CardRow(
                    stringResource(R.string.add_place),
                    icon = { IconWell(Icons.Rounded.Add) },
                    onClick = { onPlace(null) },
                    chevron = false,
                    titleColor = colors.tealText,
                )
            }

            SectionLabel(stringResource(R.string.saving))
            QuireCard {
                SwitchRow(
                    stringResource(R.string.save_without_asking),
                    settings.saveWithoutAsking,
                    { on -> onChange { it.copy(saveWithoutAsking = on) } },
                    subtitle = stringResource(R.string.save_without_asking_more),
                )
            }

            SectionLabel(stringResource(R.string.scanning))
            QuireCard {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        stringResource(R.string.look_new_scans),
                        style = Type.bodyStrong,
                        color = colors.ink,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                    Segmented(
                        Look.entries,
                        settings.look,
                        { lookName(it) },
                        { look -> onChange { it.copy(look = look) } },
                    )
                }
                RowDivider()
                Column(Modifier.padding(16.dp)) {
                    Text(
                        stringResource(R.string.file_size),
                        style = Type.bodyStrong,
                        color = colors.ink,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                    Segmented(
                        FileSize.entries,
                        settings.fileSize,
                        { fileSizeName(it) },
                        { size -> onChange { it.copy(fileSize = size) } },
                    )
                }
                RowDivider()
                SwitchRow(
                    stringResource(R.string.auto_shot),
                    settings.autoShot,
                    { on -> onChange { it.copy(autoShot = on) } },
                )
            }

            SectionLabel(stringResource(R.string.text))
            QuireCard {
                val display = LocalConfiguration.current.locales[0]
                Languages.ALL.forEachIndexed { i, code ->
                    if (i > 0) RowDivider()
                    LanguageRow(Languages.name(code, display), code, settings, onChange, onMessage)
                }
            }

            SectionLabel(stringResource(R.string.names))
            QuireCard {
                SwitchRow(
                    stringResource(R.string.name_from_text),
                    settings.nameFromText,
                    { on -> onChange { it.copy(nameFromText = on) } },
                    subtitle = stringResource(R.string.name_from_text_more),
                )
            }

            SectionLabel(stringResource(R.string.about))
            QuireCard {
                CardRow(stringResource(R.string.version), chevron = false) {
                    Text(BuildConfig.VERSION_NAME, style = Type.body, color = colors.secondary)
                }
                RowDivider()
                CardRow(stringResource(R.string.help), onClick = { onLink(R.string.url_help) })
                RowDivider()
                CardRow(
                    stringResource(R.string.privacy),
                    onClick = { onLink(R.string.url_privacy) },
                )
                RowDivider()
                CardRow(
                    stringResource(R.string.source_code),
                    onClick = { onLink(R.string.url_source) },
                )
                RowDivider()
                CardRow(
                    stringResource(R.string.licence),
                    onClick = { onLink(R.string.url_licence) },
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun lastUsed(text: String, last: Boolean): String =
    if (last) stringResource(R.string.last_used, text) else text

/** A language to read; the last one cannot be turned off, and the app says why. */
@Composable
private fun LanguageRow(
    title: String,
    code: String,
    settings: Settings,
    onChange: ((Settings) -> Settings) -> Unit,
    onMessage: (Int) -> Unit,
) {
    val on = code in settings.languages
    SwitchRow(
        title,
        on,
        { checked ->
            if (!checked && settings.languages == setOf(code)) {
                onMessage(R.string.one_language)
                return@SwitchRow
            }
            onChange {
                val languages = if (checked) it.languages + code else it.languages - code
                if (languages.isEmpty()) it else it.copy(languages = languages)
            }
        },
    )
}
