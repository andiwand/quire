package at.stefl.quire.store

import at.stefl.quire.places.Place
import at.stefl.quire.places.PlaceKind
import at.stefl.quire.scan.FileSize
import at.stefl.quire.scan.Languages
import at.stefl.quire.scan.Look
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** Where a document was saved, in the list "Recently saved" (spec/places.md). */
data class Recent(
    val id: String,
    /** The file name with `.pdf`. */
    val name: String,
    val pages: Int,
    /** [PHONE] or the id of a WebDAV place. */
    val placeId: String,
    val placeName: String,
    val state: State,
    /** Epoch milliseconds. */
    val savedAt: Long,
    /** The document on the phone (a content URI); null for WebDAV. */
    val uri: String? = null,
    /** Why the upload stopped ([State.FAILED]); null otherwise. */
    val problem: Problem? = null,
) {
    enum class State {
        DONE,
        WAITING,
        /** The upload stopped: not retried by itself ([problem] says why). */
        FAILED,
    }

    /** Why an upload stopped. */
    enum class Problem {
        /** The server did not accept the user or the password. */
        AUTH,
        /** The folder is gone and could not be made again. */
        FOLDER,
        /** The server has no room for the file. */
        FULL,
        /** The server did not take the file, again and again. */
        REFUSED,
    }
}

/** The settings and the small lists of the app, kept in DataStore as one JSON document. */
data class Settings(
    val welcomed: Boolean = false,
    /** The look of new scans: Auto unless the user chose another (a stored choice stays). */
    val look: Look = Look.AUTO,
    /** The size of the PDF: the long side and the JPEG quality of a page (spec/pdf.md). */
    val fileSize: FileSize = FileSize.STANDARD,
    val autoShot: Boolean = true,
    /** Look scanned in Name & save (spec/scanned.md): the PDF looks as if from a scanner. */
    val lookScanned: Boolean = false,
    /** Save without asking (spec/fast.md): Pages saves at once to the last place. */
    val saveWithoutAsking: Boolean = false,
    /**
     * The languages of the text: at first the language of the phone if the app has it, and English
     * (spec/flow.md); a stored choice stays.
     */
    val languages: Set<String> = Languages.initial(Locale.getDefault()),
    val nameFromText: Boolean = true,
    val places: List<Place> = emptyList(),
    /** The folder on the phone (a tree URI of the Storage Access Framework) and its name. */
    val phoneFolder: String? = null,
    val phoneFolderName: String? = null,
    /** [PHONE] or the id of a WebDAV place. */
    val lastPlace: String? = null,
    val recent: List<Recent> = emptyList(),
) {
    fun place(id: String): Place? = places.firstOrNull { it.id == id }

    fun toJson(): String =
        JSONObject()
            .put("welcomed", welcomed)
            .put("look", look.name)
            .put("fileSize", fileSize.name)
            .put("autoShot", autoShot)
            .put("lookScanned", lookScanned)
            .put("saveWithoutAsking", saveWithoutAsking)
            .put("languages", JSONArray(languages.toList()))
            .put("nameFromText", nameFromText)
            .put("places", JSONArray(places.map(::placeJson)))
            .put("phoneFolder", phoneFolder)
            .put("phoneFolderName", phoneFolderName)
            .put("lastPlace", lastPlace)
            .put("recent", JSONArray(recent.map(::recentJson)))
            .toString()

    companion object {
        /** The id of the place "This phone". */
        const val PHONE = "phone"

        /** At most 20 entries in "Recently saved". */
        const val MAX_RECENT = 20

        fun fromJson(json: String): Settings {
            val o = JSONObject(json)
            val defaults = Settings()
            return Settings(
                welcomed = o.optBoolean("welcomed"),
                look = Look.entries.firstOrNull { it.name == o.optString("look") } ?: defaults.look,
                fileSize =
                    FileSize.entries.firstOrNull { it.name == o.optString("fileSize") }
                        ?: defaults.fileSize,
                autoShot = o.optBoolean("autoShot", defaults.autoShot),
                lookScanned = o.optBoolean("lookScanned", defaults.lookScanned),
                saveWithoutAsking = o.optBoolean("saveWithoutAsking", defaults.saveWithoutAsking),
                languages =
                    Languages.chosen(
                        o.optJSONArray("languages")?.let { a ->
                            List(a.length()) { a.getString(it) }
                        },
                        Locale.getDefault(),
                    ),
                nameFromText = o.optBoolean("nameFromText", defaults.nameFromText),
                places = o.optJSONArray("places").objects().map(::place),
                phoneFolder = o.optStringOrNull("phoneFolder"),
                phoneFolderName = o.optStringOrNull("phoneFolderName"),
                lastPlace = o.optStringOrNull("lastPlace"),
                recent = o.optJSONArray("recent").objects().map(::recent),
            )
        }

        private fun placeJson(p: Place) =
            JSONObject()
                .put("id", p.id)
                .put("kind", p.kind.name)
                .put("name", p.name)
                .put("address", p.address)
                .put("user", p.user)
                .put("folder", p.folder)
                .put("secret", p.secret)

        private fun place(o: JSONObject) =
            Place(
                id = o.getString("id"),
                kind = PlaceKind.valueOf(o.getString("kind")),
                name = o.getString("name"),
                address = o.getString("address"),
                user = o.getString("user"),
                folder = o.getString("folder"),
                secret = o.getString("secret"),
            )

        private fun recentJson(r: Recent) =
            JSONObject()
                .put("id", r.id)
                .put("name", r.name)
                .put("pages", r.pages)
                .put("placeId", r.placeId)
                .put("placeName", r.placeName)
                .put("state", r.state.name)
                .put("savedAt", r.savedAt)
                .put("uri", r.uri)
                .put("problem", r.problem?.name)

        private fun recent(o: JSONObject) =
            Recent(
                id = o.getString("id"),
                name = o.getString("name"),
                pages = o.getInt("pages"),
                placeId = o.getString("placeId"),
                placeName = o.getString("placeName"),
                state = Recent.State.valueOf(o.getString("state")),
                savedAt = o.getLong("savedAt"),
                uri = o.optStringOrNull("uri"),
                problem =
                    Recent.Problem.entries.firstOrNull { it.name == o.optString("problem") }
                        // Before the problems were kept, a failed upload was a refused password.
                        ?: Recent.Problem.AUTH.takeIf { o.getString("state") == "FAILED" },
            )

        private fun JSONArray?.objects(): List<JSONObject> =
            if (this == null) emptyList() else List(length()) { getJSONObject(it) }

        private fun JSONObject.optStringOrNull(name: String): String? =
            if (isNull(name)) null else optString(name)
    }
}
