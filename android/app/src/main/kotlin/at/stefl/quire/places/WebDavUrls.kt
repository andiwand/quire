package at.stefl.quire.places

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** What the app makes of an address the user typed (spec/places.md: HTTPS only). */
sealed interface Address {
    /** An HTTPS address, or an HTTP address in a private network that the user allowed. */
    data class Ok(val url: HttpUrl) : Address

    /** HTTP to a host in a private network: allowed, but the app asks first. */
    data class AskForHttp(val url: HttpUrl) : Address

    /** HTTP to a host on the internet. */
    data object HttpRefused : Address

    data object Invalid : Address
}

/** The URLs of a WebDAV place (spec/places.md). */
object WebDavUrls {
    /**
     * Reads the address the user typed. Without a scheme it is HTTPS. [allowHttp] is the answer of
     * the user to [Address.AskForHttp].
     */
    fun address(typed: String, allowHttp: Boolean = false): Address {
        val trimmed = typed.trim()
        if (trimmed.isEmpty()) return Address.Invalid
        val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
        val url = withScheme.toHttpUrlOrNull() ?: return Address.Invalid
        return when {
            url.isHttps -> Address.Ok(url)
            !isPrivateHost(url.host) -> Address.HttpRefused
            allowHttp -> Address.Ok(url)
            else -> Address.AskForHttp(url)
        }
    }

    /**
     * True for a host in a private network: 10/8, 172.16/12, 192.168/16, `.local`, localhost (and
     * the loopback addresses).
     */
    fun isPrivateHost(host: String): Boolean {
        val lower = host.lowercase().trimEnd('.')
        if (lower == "localhost" || lower.endsWith(".local") || lower == "::1") return true
        val parts = lower.split('.').map { it.toIntOrNull() ?: return false }
        if (parts.size != 4 || parts.any { it !in 0..255 }) return false
        val (a, b) = parts
        return a == 10 || a == 127 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
    }

    /**
     * The WebDAV root of [kind] at [address] for [user]: `<address>/remote.php/dav/files/<user>/`
     * for Nextcloud and ownCloud, the address itself for WebDAV. Always ends with a slash.
     */
    fun root(kind: PlaceKind, address: HttpUrl, user: String): HttpUrl {
        val builder = address.newBuilder().query(null).fragment(null)
        // The path of the address without its empty last segment ("https://host/" has one).
        val segments = address.pathSegments.filter { it.isNotEmpty() }
        builder.encodedPath("/")
        segments.forEach { builder.addPathSegment(it) }
        if (kind != PlaceKind.WEBDAV) {
            builder.addPathSegments("remote.php/dav/files").addPathSegment(user)
        }
        return builder.addPathSegment("").build()
    }

    /** The folder below [root]: `<root>/<folder>/`. The folder may have several levels. */
    fun folder(root: HttpUrl, folder: String): HttpUrl {
        val builder = root.newBuilder()
        // Drop the empty last segment of the root, then add the folder and a slash.
        builder.removePathSegment(root.pathSize - 1)
        folderSegments(folder).forEach { builder.addPathSegment(it) }
        return builder.addPathSegment("").build()
    }

    /** The file [name] in [folder] (a URL ending with a slash). */
    fun file(folder: HttpUrl, name: String): HttpUrl =
        folder.newBuilder().setPathSegment(folder.pathSize - 1, name).build()

    /** The levels of a folder path the user typed: "/Scans/2026/" is Scans, 2026. */
    fun folderSegments(folder: String): List<String> =
        folder.split('/').map { it.trim() }.filter { it.isNotEmpty() }
}
