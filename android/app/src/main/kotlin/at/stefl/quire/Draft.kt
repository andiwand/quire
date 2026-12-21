package at.stefl.quire

import at.stefl.quire.scan.Look
import at.stefl.quire.scan.Page
import at.stefl.quire.scan.Point
import at.stefl.quire.scan.Quad
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * The document being made, kept next to its photos, so it is still there after the app was closed.
 * The text is read again.
 */
object Draft {
    const val FILE = "draft.json"

    private fun file(workDir: File) = File(workDir, FILE)

    fun save(workDir: File, pages: List<Page>, look: Look) {
        val target = file(workDir)
        if (pages.isEmpty()) {
            target.delete()
            return
        }
        val json =
            JSONObject()
                .put("look", look.name)
                .put(
                    "pages",
                    JSONArray(
                        pages.map { page ->
                            JSONObject()
                                .put("id", page.id)
                                .put("source", page.source.name)
                                .put(
                                    "quad",
                                    page.quad?.let { quad ->
                                        JSONArray(quad.points.flatMap { listOf(it.x, it.y) })
                                    },
                                )
                                .put("found", page.found)
                                .put("rotation", page.rotation)
                                .put("look", page.look?.name)
                        }
                    ),
                )
        val temporary = File(workDir, "draft.json.new")
        temporary.writeText(json.toString())
        temporary.renameTo(target)
    }

    /** The pages and the look, or null; pages whose photo is gone are left out. */
    fun load(workDir: File): Pair<List<Page>, Look>? {
        val target = file(workDir)
        if (!target.exists()) return null
        return try {
            val json = JSONObject(target.readText())
            val array = json.getJSONArray("pages")
            val pages =
                List(array.length()) { array.getJSONObject(it) }
                    .map { o ->
                        Page(
                            id = o.getString("id"),
                            source = File(workDir, o.getString("source")),
                            quad =
                                o.optJSONArray("quad")?.let { q ->
                                    val p =
                                        List(4) {
                                            Point(
                                                q.getDouble(it * 2).toFloat(),
                                                q.getDouble(it * 2 + 1).toFloat(),
                                            )
                                        }
                                    Quad(p[0], p[1], p[2], p[3])
                                },
                            found = o.getBoolean("found"),
                            rotation = o.getInt("rotation"),
                            look =
                                if (o.isNull("look")) null else Look.valueOf(o.getString("look")),
                        )
                    }
                    .filter { it.source.exists() }
            pages to Look.valueOf(json.getString("look"))
        } catch (e: org.json.JSONException) {
            null
        }
    }
}
