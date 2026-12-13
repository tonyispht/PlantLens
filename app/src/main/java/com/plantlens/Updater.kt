package com.plantlens

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/* Looking for and fetching updates. Nothing about you or your plants is ever sent. */

class Update(val version: String, val url: String, val size: Long, val sha256: String?, val notes: String = "")

object Updater {
    const val LATEST = "https://api.github.com/repos/tonyispht/PlantLens/releases/latest"
    private const val ASSET = "PlantLens.apk"

    /** True when [a] is a later version than [b]; "0.3.1" is later than "0.3". */
    fun newer(a: String, b: String): Boolean {
        fun parts(v: String) = v.removePrefix("v").split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    fun parse(json: String): Update? {
        val release = JSONObject(json)
        val assets = release.getJSONArray("assets")
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val url = a.getString("browser_download_url")
            if (a.getString("name") != ASSET || !url.startsWith("https://")) continue
            val digest = a.optString("digest")
            return Update(
                release.getString("tag_name").removePrefix("v"), url, a.getLong("size"),
                if (digest.startsWith("sha256:")) digest.removePrefix("sha256:") else null,
                if (release.isNull("body")) "" else release.optString("body").replace("\r", "").trim().take(600),
            )
        }
        return null
    }

    /** The same shape [parse] reads, to remember a release that is waiting. */
    fun describe(u: Update): String = JSONObject().put("tag_name", "v${u.version}").put("body", u.notes).put("assets",
        org.json.JSONArray().put(JSONObject().put("name", ASSET).put("size", u.size).put("browser_download_url", u.url)
            .put("digest", u.sha256?.let { "sha256:$it" } ?: ""))).toString()

    fun latest(): Update {
        val c = open(LATEST)
        c.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (c.responseCode != 200) throw IOException("GitHub answered ${c.responseCode}")
            return parse(c.inputStream.bufferedReader().use { it.readText() })
                ?: throw IOException("the latest release has no $ASSET")
        } finally {
            c.disconnect()
        }
    }

    /**
     * Fetches the file into [target], carrying on from where an earlier attempt stopped.
     * Returns false if cancelled. A finished file that does not match the release is deleted.
     */
    fun download(update: Update, target: File, cancelled: () -> Boolean, progress: (Int) -> Unit): Boolean {
        target.parentFile?.mkdirs()
        var have = if (target.exists()) target.length() else 0L
        if (have > update.size) { target.delete(); have = 0 }
        if (have < update.size) {
            val c = open(update.url)
            if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
            try {
                val code = c.responseCode
                if (code != 200 && code != 206) throw IOException("download answered $code")
                if (code == 200) have = 0       // the server sent the whole file again
                var shown = -1
                c.inputStream.use { input ->
                    FileOutputStream(target, have > 0).use { out ->
                        val buffer = ByteArray(1 shl 16)
                        while (true) {
                            if (cancelled()) return false
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            have += n
                            val percent = (have * 100 / update.size).toInt().coerceAtMost(100)
                            if (percent != shown) { shown = percent; progress(percent) }
                        }
                    }
                }
            } finally {
                c.disconnect()
            }
        }
        if (target.length() < update.size) throw IOException("the connection dropped; try again to carry on")
        if (target.length() != update.size || (update.sha256 != null && sha256(target) != update.sha256)) {
            target.delete()
            throw IOException("the downloaded file was damaged; try again")
        }
        return true
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "PlantLens")
        setRequestProperty("Accept-Encoding", "identity")
    }
}
