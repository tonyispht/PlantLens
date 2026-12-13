package com.plantlens

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/*
 * Photos for plants whose pictures are not built in. Only runs when the user taps the button, and
 * sends nothing but the plant's scientific name. Only openly licensed photos are used.
 */
object OnlinePhotos {
    private val OPEN = setOf("cc0", "cc-by", "cc-by-sa", "cc-by-nc", "cc-by-nc-sa")

    /** Picture address and credit, from an iNaturalist taxa answer. */
    fun parse(json: String): List<Pair<String, String>> {
        val results = JSONObject(json).getJSONArray("results")
        if (results.length() == 0) return emptyList()
        val photos = results.getJSONObject(0).optJSONArray("taxon_photos") ?: return emptyList()
        return (0 until photos.length()).map { photos.getJSONObject(it).getJSONObject("photo") }
            .filter { it.optString("license_code") in OPEN && it.optString("medium_url").startsWith("https://") }
            .take(3)
            .map { it.getString("medium_url") to it.optString("attribution") }
    }

    fun find(sci: String): List<Pair<String, String>> {
        // The search answer has no full photo list, so look up the number first.
        val search = JSONObject(get("https://api.inaturalist.org/v1/taxa?rank=species,genus&per_page=5&q=" +
            URLEncoder.encode(sci, "UTF-8")).toString(Charsets.UTF_8)).getJSONArray("results")
        val hit = (0 until search.length()).map { search.getJSONObject(it) }.firstOrNull { it.optString("name") == sci }
            ?: return emptyList()
        return parse(get("https://api.inaturalist.org/v1/taxa/${hit.getInt("id")}").toString(Charsets.UTF_8))
    }

    fun get(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", "PlantLens")
        try {
            if (c.responseCode != 200) throw IOException("answered ${c.responseCode}")
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }
}
