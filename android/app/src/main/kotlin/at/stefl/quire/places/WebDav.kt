package at.stefl.quire.places

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody

/** The answer of [WebDav.check] (spec/places.md, "Check and add"). */
enum class CheckResult {
    OK,
    /** 401 or 403: "The server did not accept the user or the password." */
    AUTH,
    /** No answer: "No server answers at this address." */
    NO_ANSWER,
    /**
     * A redirect (3xx), not followed: "The server sends this address elsewhere. Check it; it may
     * need https://."
     */
    MOVED,
    /** "This folder does not exist and could not be made." */
    FOLDER,
}

/** The answer of [WebDav.upload]. */
sealed interface UploadResult {
    /** Saved as [name] (maybe with a number, when the name was taken). */
    data class Done(val name: String) : UploadResult

    /** 401 or 403: not retried by itself. */
    data object Auth : UploadResult

    /** No network, a timeout, a 5xx or another answer: retried later. */
    data object Retry : UploadResult
}

/** A WebDAV client with Basic authentication over TLS: just what saving a PDF needs. */
class WebDav(private val client: OkHttpClient = DEFAULT_CLIENT) {
    /** PROPFIND the folder; make the missing levels with MKCOL. */
    fun check(root: HttpUrl, folder: String, user: String, password: String): CheckResult {
        val auth = Credentials.basic(user, password, Charsets.UTF_8)
        val folderUrl = WebDavUrls.folder(root, folder)
        val status =
            try {
                propfind(folderUrl, auth)
            } catch (_: IOException) {
                return CheckResult.NO_ANSWER
            }
        return when (status) {
            207,
            200 -> CheckResult.OK
            401,
            403 -> CheckResult.AUTH
            in 300..399 -> CheckResult.MOVED
            404 -> makeFolder(root, folder, auth)
            else -> CheckResult.FOLDER
        }
    }

    /**
     * Uploads [file] as `<root>/<folder>/<name>.pdf`. If that name is taken, the next free one (`
     * 2`, ` 3`…).
     */
    fun upload(
        root: HttpUrl,
        folder: String,
        user: String,
        password: String,
        name: String,
        file: File,
    ): UploadResult {
        val auth = Credentials.basic(user, password, Charsets.UTF_8)
        val folderUrl = WebDavUrls.folder(root, folder)
        return try {
            var free: String? = null
            for (n in 1..MAX_NUMBER) {
                val candidate = at.stefl.quire.DocumentName.numbered(name, n)
                when (propfind(WebDavUrls.file(folderUrl, candidate), auth)) {
                    404 -> {
                        free = candidate
                        break
                    }
                    401,
                    403 -> return UploadResult.Auth
                    207,
                    200 -> continue
                    else -> return UploadResult.Retry
                }
            }
            val target = free ?: return UploadResult.Retry
            val request =
                Request.Builder()
                    .url(WebDavUrls.file(folderUrl, target))
                    .header("Authorization", auth)
                    .put(file.asRequestBody(PDF))
                    .build()
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    200,
                    201,
                    204 -> UploadResult.Done(target)
                    401,
                    403 -> UploadResult.Auth
                    else -> UploadResult.Retry
                }
            }
        } catch (_: IOException) {
            UploadResult.Retry
        }
    }

    /** Makes each missing level of [folder] below [root], from the top. */
    private fun makeFolder(root: HttpUrl, folder: String, auth: String): CheckResult {
        var path = ""
        for (segment in WebDavUrls.folderSegments(folder)) {
            path = if (path.isEmpty()) segment else "$path/$segment"
            val url = WebDavUrls.folder(root, path)
            try {
                val exists = propfind(url, auth)
                if (exists == 207 || exists == 200) continue
                val request =
                    Request.Builder()
                        .url(url)
                        .header("Authorization", auth)
                        .method("MKCOL", null)
                        .build()
                val made = client.newCall(request).execute().use { it.code }
                if (made != 201) return CheckResult.FOLDER
            } catch (_: IOException) {
                return CheckResult.FOLDER
            }
        }
        return CheckResult.OK
    }

    /** The status of a PROPFIND with Depth 0 on [url]. */
    private fun propfind(url: HttpUrl, auth: String): Int {
        val request =
            Request.Builder()
                .url(url)
                .header("Authorization", auth)
                .header("Depth", "0")
                .method("PROPFIND", PROPFIND_BODY.toRequestBody(XML))
                .build()
        return client.newCall(request).execute().use { it.code }
    }

    private companion object {
        /** No folder has a thousand scans of the same name. */
        const val MAX_NUMBER = 1000

        val PDF = "application/pdf".toMediaType()
        val XML = "application/xml; charset=utf-8".toMediaType()
        const val PROPFIND_BODY =
            """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>"""

        val DEFAULT_CLIENT: OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(120, TimeUnit.SECONDS)
                // A redirect would drop the Authorization header; WebDAV servers answer directly.
                .followRedirects(false)
                .build()
    }
}
