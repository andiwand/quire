package at.stefl.quire.places

/** The kinds of WebDAV place (spec/places.md): presets that fill in the WebDAV path. */
enum class PlaceKind(val label: String) {
    NEXTCLOUD("Nextcloud"),
    OWNCLOUD("ownCloud"),
    WEBDAV("WebDAV"),
}

/**
 * A WebDAV folder to save to. The password is not here: it is kept encrypted ([secret], see
 * Secrets).
 */
data class Place(
    val id: String,
    val kind: PlaceKind,
    val name: String,
    val address: String,
    val user: String,
    val folder: String,
    val secret: String,
) {
    /** "Nextcloud › Scans", as the app says where a file went. */
    val where: String
        get() = if (folder.isBlank()) name else "$name › ${folder.trim('/')}"
}
