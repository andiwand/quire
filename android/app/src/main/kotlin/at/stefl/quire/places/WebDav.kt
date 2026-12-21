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

    /**
     * The server answered but did not take the file: the folder is gone and could not be made again
     * ([folder]), it is full (507), or another answer. Tried again a few times, then given up.
     */
    data class Refused(val folder: Boolean = false, val full: Boolean = false) : UploadResult

    /** No network, a timeout or a 5xx: retried later. */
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
                    in 500..599 -> return UploadResult.Retry
                    else -> return UploadResult.Refused()
                }
            }
            val target = free ?: return UploadResult.Refused()
            val url = WebDavUrls.file(folderUrl, target)
            when (val status = put(url, auth, file)) {
                // The folder is gone (deleted or renamed on the server): it is made again, as the
                // check of the place does, and the file sent once more.
                404,
                409 ->
                    when (makeFolder(root, folder, auth)) {
                        CheckResult.OK -> uploadResult(put(url, auth, file), target)
                        // The network went while the folder was made: tried again, not refused.
                        CheckResult.NO_ANSWER -> UploadResult.Retry
                        CheckResult.AUTH -> UploadResult.Auth
                        else -> UploadResult.Refused(folder = true)
                    }
                else -> uploadResult(status, target)
            }
        } catch (_: IOException) {
            UploadResult.Retry
        }
    }

    private fun uploadResult(status: Int, target: String): UploadResult =
        when (status) {
            200,
            201,
            204 -> UploadResult.Done(target)
            401,
            403 -> UploadResult.Auth
            404,
            409 -> UploadResult.Refused(folder = true)
            507 -> UploadResult.Refused(full = true)
            in 500..599 -> UploadResult.Retry
            else -> UploadResult.Refused()
        }

    /** The status of a PUT of [file] to [url]. */
    private fun put(url: HttpUrl, auth: String, file: File): Int {
        val request =
            Request.Builder()
                .url(url)
                .header("Authorization", auth)
                .put(file.asRequestBody(PDF))
                .build()
        return client.newCall(request).execute().use { it.code }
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
                return CheckResult.NO_ANSWER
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
