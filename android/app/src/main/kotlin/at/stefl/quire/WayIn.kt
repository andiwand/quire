package at.stefl.quire

/**
 * The ways into the app besides its icon (spec/fast.md): the app shortcuts and the Quick Settings
 * tile. Each opens MainActivity with its action.
 */
enum class WayIn(val action: String) {
    /** Straight into the camera, as Scan on Home. */
    SCAN("at.stefl.quire.action.SCAN"),
    /** Straight into the photo picker, as Import on Home. */
    IMPORT("at.stefl.quire.action.IMPORT");

    companion object {
        fun of(action: String?): WayIn? = entries.firstOrNull { it.action == action }

        /**
         * The screens after [way]: Home, Pages when a scan is unfinished (the camera adds to it, as
         * Continue scan), and the camera for Scan. Import opens the picker over them.
         */
        fun screens(way: WayIn, unfinished: Boolean): List<Screen> = buildList {
            add(Screen.Home)
            if (unfinished) add(Screen.Pages)
            if (way == SCAN) add(Screen.Camera())
        }
    }
}
