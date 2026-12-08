package com.plantlens

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class Entry(
    val uri: String, val title: String, val sci: String, val chip: String, val hazard: String?,
    val time: Long, val lat: Double?, val lng: Double?,
    val pet: String? = null, val origin: Origin = Origin.UNKNOWN, val live: Boolean = false, val raw: String? = null,
)

/** Every saved find, newest first, in a small file private to the app. Main thread only. */
class Journal(context: Context) {
    private val file = File(context.filesDir, "journal.json")
    val entries = ArrayList<Entry>()

    init {
        if (file.exists()) {
            try {
                val a = JSONArray(file.readText())
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    entries.add(Entry(
                        o.getString("uri"), o.getString("title"), o.optString("sci"), o.optString("chip"),
                        if (o.has("hazard")) o.getString("hazard") else null, o.getLong("time"),
                        if (o.has("lat")) o.getDouble("lat") else null,
                        if (o.has("lng")) o.getDouble("lng") else null,
                        pet = if (o.has("pet")) o.getString("pet") else null,
                        origin = Origin.entries.firstOrNull { it.name == o.optString("origin") } ?: Origin.UNKNOWN,
                        live = o.optBoolean("live"),
                        raw = if (o.has("raw")) o.getString("raw") else null,
                    ))
                }
            } catch (e: Exception) {
                // Keep the damaged file for recovery instead of overwriting it with an empty list.
                file.renameTo(File(file.path + ".damaged-" + System.currentTimeMillis()))
                entries.clear()
            }
        }
    }

    fun add(e: Entry) { entries.add(0, e); write() }

    fun remove(uri: String) { entries.removeAll { it.uri == uri }; write() }

    private fun write() {
        val a = JSONArray()
        for (e in entries) {
            val o = JSONObject().put("uri", e.uri).put("title", e.title).put("sci", e.sci)
                .put("chip", e.chip).put("time", e.time)
            e.hazard?.let { o.put("hazard", it) }
            e.lat?.let { o.put("lat", it) }
            e.lng?.let { o.put("lng", it) }
            e.pet?.let { o.put("pet", it) }
            if (e.origin != Origin.UNKNOWN) o.put("origin", e.origin.name)
            if (e.live) o.put("live", true)
            e.raw?.let { o.put("raw", it) }
            a.put(o)
        }
        val next = File(file.path + ".new")
        next.writeText(a.toString())
        next.renameTo(file)
    }
}
