package at.stefl.quire.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** The colours of spec/flow.md that Material 3 has no role for. */
@Immutable
data class QuireColors(
    val ground: Color,
    val card: Color,
    val ink: Color,
    val secondary: Color,
    val line: Color,
    val teal: Color,
    val tealLight: Color,
    /** Teal for text on cards: darker than the button teal in light mode for contrast. */
    val tealText: Color,
    val amber: Color,
    val onAmber: Color,
    val red: Color,
    /** Red for text on a light red ground: darker than [red] in light mode for contrast. */
    val redText: Color,
    val track: Color,
    /** The selected part of a segmented control on [track]. */
    val pill: Color,
    /** Text and icons on [teal]: white in light mode, black on the brighter teal of dark mode. */
    val onTeal: Color,
    /** The snackbar: dark in both modes, as in the design. */
    val snackbar: Color,
)

private val Light =
    QuireColors(
        ground = Color(0xFFF2F2F4),
        card = Color(0xFFFFFFFF),
        ink = Color(0xFF1C1C1E),
        secondary = Color(0xFF8A8A90),
        line = Color(0xFFE5E5EA),
        teal = Color(0xFF0F8C7E),
        tealLight = Color(0xFFD8EFEA),
        tealText = Color(0xFF0B6F64),
        amber = Color(0xFFFFF4DD),
        onAmber = Color(0xFF7A5200),
        red = Color(0xFFE5483B),
        redText = Color(0xFFB42318),
        track = Color(0xFFE6E6EA),
        pill = Color(0xFFFFFFFF),
        onTeal = Color.White,
        snackbar = Color(0xFF1C1C1E),
    )

private val Dark =
    QuireColors(
        ground = Color(0xFF000000),
        card = Color(0xFF1C1C1E),
        ink = Color(0xFFF2F2F4),
        secondary = Color(0xFF8E8E93),
        line = Color(0xFF38383A),
        teal = Color(0xFF2DBFAD),
        tealLight = Color(0xFF12332F),
        tealText = Color(0xFF2DBFAD),
        amber = Color(0xFF2A2210),
        onAmber = Color(0xFFF5C76A),
        red = Color(0xFFFF6B5E),
        redText = Color(0xFFFF8A80),
        track = Color(0xFF2C2C2E),
        pill = Color(0xFF636366),
        onTeal = Color.Black,
        snackbar = Color(0xFF2C2C2E),
    )

val LocalQuireColors = staticCompositionLocalOf { Light }

/** The colours of the app, light or dark. */
val colors: QuireColors
    @Composable get() = LocalQuireColors.current

/** Titles: the system font, heavy (Manrope is not on the phone; spec/flow.md). */
object Type {
    val largeTitle =
        TextStyle(
            fontSize = 34.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.8).sp,
        )
    val title =
        TextStyle(
            fontSize = 22.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.3).sp,
        )
    val headline = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    val body = TextStyle(fontSize = 16.sp, lineHeight = 22.sp)
    val bodyStrong =
        TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    val caption = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
    val label = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
}

/**
 * The theme: grey ground, white cards, one teal (spec/flow.md). [dark] forces the dark colours (the
 * camera and the page editor are always dark).
 */
@Composable
fun QuireTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val c = if (dark) Dark else Light
    val scheme =
        if (dark) {
            darkColorScheme(
                primary = c.teal,
                onPrimary = Color.Black,
                primaryContainer = c.tealLight,
                onPrimaryContainer = c.tealText,
                secondary = c.teal,
                background = c.ground,
                onBackground = c.ink,
                surface = c.card,
                onSurface = c.ink,
                surfaceVariant = c.track,
                onSurfaceVariant = c.secondary,
                surfaceContainerLow = c.card,
                surfaceContainer = c.card,
                surfaceContainerHigh = c.card,
                surfaceContainerHighest = c.track,
                outline = c.line,
                outlineVariant = c.line,
                error = c.red,
            )
        } else {
            lightColorScheme(
                primary = c.teal,
                onPrimary = Color.White,
                primaryContainer = c.tealLight,
                onPrimaryContainer = c.tealText,
                secondary = c.teal,
                background = c.ground,
                onBackground = c.ink,
                surface = c.card,
                onSurface = c.ink,
                surfaceVariant = c.track,
                onSurfaceVariant = c.secondary,
                surfaceContainerLow = c.card,
                surfaceContainer = c.card,
                surfaceContainerHigh = c.card,
                surfaceContainerHighest = c.track,
                outline = c.line,
                outlineVariant = c.line,
                error = c.red,
            )
        }
    CompositionLocalProvider(LocalQuireColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
    }
}
