package at.stefl.quire.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import at.stefl.quire.R

/** The first start: what the app does, and Start scanning (spec/flow.md, 1). */
@Composable
fun WelcomeScreen(onStart: () -> Unit) {
    Column(
        Modifier.fillMaxSize()
            .background(colors.ground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp)
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Spacer(Modifier.height(48.dp))
            AppMark(96)
            Text(
                stringResource(R.string.welcome_title),
                style = Type.largeTitle,
                color = colors.ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 28.dp),
            )
            Text(
                stringResource(R.string.welcome_subtitle),
                style = Type.body,
                color = colors.secondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp, bottom = 28.dp),
            )
            QuireCard {
                CardRow(
                    stringResource(R.string.welcome_find),
                    subtitle = stringResource(R.string.welcome_find_more),
                    icon = { IconWell(Icons.Rounded.CropFree) },
                )
                RowDivider(indent = 66.dp)
                CardRow(
                    stringResource(R.string.welcome_read),
                    subtitle = stringResource(R.string.welcome_read_more),
                    icon = { IconWell(Icons.Rounded.TextFields) },
                )
                RowDivider(indent = 66.dp)
                CardRow(
                    stringResource(R.string.welcome_save),
                    subtitle = stringResource(R.string.welcome_save_more),
                    icon = { IconWell(Icons.Rounded.Folder) },
                )
            }
        }
        PrimaryButton(
            stringResource(R.string.start_scanning),
            onStart,
            Modifier.padding(top = 16.dp),
        )
        Text(
            stringResource(R.string.open_source),
            style = Type.caption,
            color = colors.secondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 12.dp),
        )
    }
}
