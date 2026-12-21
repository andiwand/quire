package at.stefl.quire

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import at.stefl.quire.places.Place
import at.stefl.quire.places.PlaceKind
import at.stefl.quire.scan.Look
import at.stefl.quire.scan.Page
import at.stefl.quire.scan.Point
import at.stefl.quire.scan.Quad
import at.stefl.quire.store.Recent
import at.stefl.quire.store.Settings
import java.io.File
import java.time.Clock
import java.time.ZoneOffset
import java.time.ZonedDateTime

/**
 * The demo mode for the store screenshots (spec/screenshots.md). The test `ScreenshotTests` starts
 * [MainActivity] with the intent extra [EXTRA] and the name of a scene. Only the debug build has
 * this file; the release build has a version that never gives a scene.
 */
object ScreenshotMode {
    const val EXTRA = "quire.screenshot"

    private val ZONE: ZoneOffset = ZoneOffset.UTC

    /** 2026-12-21 18:30 in UTC. */
    private val NOW = ZonedDateTime.of(2026, 12, 21, 18, 30, 0, 0, ZONE)
    private val CLOCK: Clock = Clock.fixed(NOW.toInstant(), ZONE)

    private fun at(day: Int, hour: Int) =
        ZonedDateTime.of(2026, 12, day, hour, 0, 0, 0, ZONE).toInstant().toEpochMilli()

    private val NEXTCLOUD =
        Place(
            "nextcloud",
            PlaceKind.NEXTCLOUD,
            "Nextcloud",
            "https://cloud.example.com",
            "alex",
            "Scans",
            "",
        )
    private val NAS =
        Place(
            "nas",
            PlaceKind.WEBDAV,
            "NAS",
            "https://nas.example.net/dav",
            "alex",
            "Documents",
            "",
        )

    private val SETTINGS =
        Settings(
            welcomed = true,
            // The store screenshots show the pages in Colour, as before Auto.
            look = Look.COLOUR,
            places = listOf(NEXTCLOUD, NAS),
            phoneFolderName = "Documents",
            lastPlace = NEXTCLOUD.id,
            recent =
                listOf(
                    Recent(
                        "r1",
                        "2026-12-21 Brightline Energy Invoice.pdf",
                        3,
                        NEXTCLOUD.id,
                        "Nextcloud",
                        Recent.State.WAITING,
                        at(21, 18),
                    ),
                    Recent(
                        "r2",
                        "2026-12-19 Copperleaf Policy Renewal.pdf",
                        2,
                        NAS.id,
                        "NAS",
                        Recent.State.DONE,
                        at(19, 10),
                    ),
                    Recent(
                        "r3",
                        "2026-12-12 Lease Agreement.pdf",
                        8,
                        Settings.PHONE,
                        "This phone",
                        Recent.State.DONE,
                        at(12, 16),
                        uri = "content://demo",
                    ),
                ),
        )

    /**
     * The text of the invoice for the name ("Brightline Energy" with "Invoice" below it), so the
     * sheet of 04-save shows its name.
     */
    private val INVOICE_TEXT =
        listOf(
            TextLine("Brightline Energy", 0.09f, 0.07f, 0.6f, 0.045f),
            TextLine("Invoice", 0.09f, 0.135f, 0.25f, 0.035f),
        )

    /** Writes a drawn picture as the photo of a page. */
    private fun page(
        context: Context,
        id: String,
        bitmap: Bitmap,
        quad: Quad?,
        found: Boolean = true,
    ): Page {
        val file = File(context.cacheDir, "demo/$id.jpg")
        file.parentFile!!.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        bitmap.recycle()
        return Page(id = id, source = file, quad = quad, found = found)
    }

    /** The three documents as flat pages, already straight (no clean-up needed). */
    private fun document(context: Context): ScreenshotScene.Document {
        val pages =
            listOf(
                page(context, "invoice", DemoPages.invoice(), null),
                page(context, "letter", DemoPages.letter(), null),
                page(context, "table", DemoPages.table(), null),
            )
        val texts = pages.associate {
            it.textKey to if (it.id == "invoice") INVOICE_TEXT else emptyList()
        }
        return ScreenshotScene.Document(pages = pages, texts = texts)
    }

    val SCENES: Map<String, ScreenshotScene> =
        listOf(
                ScreenshotScene("01-home", CLOCK, SETTINGS, listOf(Screen.Home)),
                ScreenshotScene(
                    "02-corners",
                    CLOCK,
                    SETTINGS,
                    listOf(Screen.Home, Screen.Pages, Screen.Corners("photo")),
                    document = { context ->
                        ScreenshotScene.Document(
                            pages =
                                listOf(
                                    page(
                                        context,
                                        "photo",
                                        DemoPages.photo(DemoPages.invoice()),
                                        DemoPages.PHOTO_QUAD,
                                    )
                                )
                        )
                    },
                ),
                ScreenshotScene(
                    "03-pages",
                    CLOCK,
                    SETTINGS,
                    listOf(Screen.Home, Screen.Pages),
                    document = ::document,
                ),
                ScreenshotScene(
                    "04-save",
                    CLOCK,
                    SETTINGS,
                    listOf(Screen.Home, Screen.Pages),
                    document = ::document,
                    saveSheet = true,
                ),
                ScreenshotScene(
                    "05-import",
                    CLOCK,
                    SETTINGS,
                    listOf(Screen.Home, Screen.Import),
                    document = { context ->
                        val turned =
                            Quad(
                                Point(0.14f, 0.1f),
                                Point(0.86f, 0.13f),
                                Point(0.84f, 0.9f),
                                Point(0.12f, 0.87f),
                            )
                        val straight =
                            Quad(
                                Point(0.12f, 0.11f),
                                Point(0.88f, 0.1f),
                                Point(0.9f, 0.88f),
                                Point(0.1f, 0.9f),
                            )
                        ScreenshotScene.Document(
                            imports =
                                listOf(
                                    page(
                                        context,
                                        "i1",
                                        DemoPages.photo(DemoPages.invoice()),
                                        DemoPages.PHOTO_QUAD,
                                    ),
                                    page(
                                        context,
                                        "i2",
                                        DemoPages.photo(DemoPages.letter(), turned),
                                        turned,
                                    ),
                                    page(
                                        context,
                                        "i3",
                                        DemoPages.photo(DemoPages.table(), straight),
                                        straight,
                                    ),
                                    page(context, "i4", DemoPages.landscape(), null, found = false),
                                )
                        )
                    },
                ),
            )
            .associateBy { it.name }

    /** More scenes to look at a screen during the development. The store does not show them. */
    private val MORE: Map<String, ScreenshotScene> =
        listOf(
                ScreenshotScene("welcome", CLOCK, Settings(), listOf(Screen.Welcome)),
                ScreenshotScene("empty", CLOCK, Settings(welcomed = true), listOf(Screen.Home)),
                ScreenshotScene("settings", CLOCK, SETTINGS, listOf(Screen.Home, Screen.Settings)),
                ScreenshotScene(
                    "place",
                    CLOCK,
                    SETTINGS,
                    listOf(Screen.Home, Screen.Settings, Screen.EditPlace(null)),
                ),
                ScreenshotScene(
                    "one-page",
                    CLOCK,
                    SETTINGS,
                    listOf(Screen.Home, Screen.Pages, Screen.OnePage("letter")),
                    document = ::document,
                ),
                ScreenshotScene(
                    "saved",
                    CLOCK,
                    SETTINGS,
                    listOf(Screen.Home, Screen.Saved),
                    saved =
                        SavedResult(
                            "2026-12-21 Brightline Energy Invoice.pdf",
                            3,
                            1_240_000,
                            NEXTCLOUD.where,
                            waiting = false,
                            placeName = NEXTCLOUD.name,
                            uri = null,
                        ),
                ),
                ScreenshotScene(
                    "waiting",
                    CLOCK,
                    SETTINGS,
                    listOf(Screen.Home, Screen.Saved),
                    saved =
                        SavedResult(
                            "2026-12-21 Brightline Energy Invoice.pdf",
                            3,
                            1_240_000,
                            NEXTCLOUD.where,
                            waiting = true,
                            placeName = NEXTCLOUD.name,
                            uri = null,
                            entryId = "r1",
                        ),
                ),
            )
            .associateBy { it.name }

    /** The scene that [intent] asks for, or null for the normal app. */
    fun scene(intent: Intent?): ScreenshotScene? =
        intent?.getStringExtra(EXTRA)?.let {
            requireNotNull(SCENES[it] ?: MORE[it]) {
                "no screenshot scene $it: one of ${SCENES.keys + MORE.keys}"
            }
        }
}
