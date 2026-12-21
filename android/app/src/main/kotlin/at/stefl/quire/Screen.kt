package at.stefl.quire

/** The screens of the app (spec/flow.md). The model keeps a stack of them. */
sealed interface Screen {
    data object Welcome : Screen

    data object Home : Screen

    /** The camera; with [retakeId], one shot replaces that page. */
    data class Camera(val retakeId: String? = null) : Screen

    /** The photos picked, while their pages are found. */
    data object Import : Screen

    data class Corners(val pageId: String) : Screen

    data object Pages : Screen

    data class OnePage(val pageId: String) : Screen

    data object Saved : Screen

    data object Settings : Screen

    /** Add a place (null) or change one. */
    data class EditPlace(val placeId: String?) : Screen

    /** The screen as a short text, kept when the system ends the app in the background. */
    val key: String
        get() =
            when (this) {
                Welcome -> "welcome"
                Home -> "home"
                is Camera -> "camera:${retakeId.orEmpty()}"
                Import -> "import"
                is Corners -> "corners:$pageId"
                Pages -> "pages"
                is OnePage -> "page:$pageId"
                Saved -> "saved"
                Settings -> "settings"
                is EditPlace -> "place:${placeId.orEmpty()}"
            }

    companion object {
        /** The screen of a [key], or null. */
        fun of(key: String): Screen? {
            val name = key.substringBefore(':')
            val id = key.substringAfter(':', "")
            return when (name) {
                "welcome" -> Welcome
                "home" -> Home
                "camera" -> Camera(id.ifEmpty { null })
                "import" -> Import
                "corners" -> Corners(id)
                "pages" -> Pages
                "page" -> OnePage(id)
                "saved" -> Saved
                "settings" -> Settings
                "place" -> EditPlace(id.ifEmpty { null })
                else -> null
            }
        }
    }
}
