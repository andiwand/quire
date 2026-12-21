package at.stefl.quire

import android.content.Context
import at.stefl.quire.scan.Page
import at.stefl.quire.store.Settings
import java.time.Clock

/**
 * A state of the app for a store screenshot (spec/screenshots.md). The debug build makes them
 * (`ScreenshotMode` in src/debug/); in a scene the app uses no camera, no network and keeps
 * nothing.
 */
class ScreenshotScene(
    val name: String,
    val clock: Clock,
    val settings: Settings,
    val screens: List<Screen>,
    /** The pages and the text of the scene, drawn in code. */
    val document: (Context) -> Document = { Document() },
    val saveSheet: Boolean = false,
    /** What the Saved screen shows. */
    val saved: SavedResult? = null,
) {
    class Document(
        val pages: List<Page> = emptyList(),
        val imports: List<Page> = emptyList(),
        val texts: Map<String, List<TextLine>> = emptyMap(),
    )
}
