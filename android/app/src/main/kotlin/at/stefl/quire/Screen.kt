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
}
