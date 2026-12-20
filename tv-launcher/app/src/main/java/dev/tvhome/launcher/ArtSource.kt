package dev.tvhome.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** One public-domain painting from the Art Institute of Chicago. */
data class Artwork(
    val id: Int,
    val title: String,
    val artist: String,
    val date: String,
    val imageId: String,
)

/**
 * Fetches public-domain paintings from the Art Institute of Chicago's open API
 * (https://api.artic.edu/docs/, CC0 images) and caches them on the device, so
 * art mode keeps working for a while if the internet drops.
 *
 * Everything here blocks: call it from a background thread.
 */
object ArtSource {

    private const val API = "https://api.artic.edu/api/v1/artworks/search"
    private const val IIIF = "https://www.artic.edu/iiif/2"
    private const val USER_AGENT = "HomeBase-FireTV/0.2 (personal art mode)"
    private const val LIST_FILE = "art-list.json"
    private const val LIST_MAX_AGE_MS = 24L * 60 * 60 * 1000
    private const val PAGES = 3
    private const val PAGE_SIZE = 100
    private const val MAX_CACHED_IMAGES = 60

    /** The playlist: cached for a day, refreshed from the API, stale cache if offline. */
    fun artworks(context: Context): List<Artwork> {
        val file = File(context.filesDir, LIST_FILE)
        val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < LIST_MAX_AGE_MS
        if (fresh) parse(file.readText()).takeIf { it.isNotEmpty() }?.let { return it }

        val fetched = runCatching { fetchList() }.getOrDefault(JSONArray())
        if (fetched.length() > 0) {
            file.writeText(fetched.toString())
            return parse(fetched.toString())
        }
        return if (file.exists()) parse(file.readText()) else emptyList()
    }

    /** Downloads (or reads from cache) a painting, scaled down to roughly fit [maxWidth] x [maxHeight]. */
    fun image(context: Context, art: Artwork, maxWidth: Int, maxHeight: Int): Bitmap? {
        val dir = File(context.cacheDir, "art").apply { mkdirs() }
        val file = File(dir, "${art.imageId}.jpg")
        if (!file.exists() || file.length() == 0L) {
            // 1686px wide is AIC's "large" size; 843 is always available as a fallback.
            val ok = listOf(1686, 843).any { width ->
                runCatching { download("$IIIF/${art.imageId}/full/$width,/0/default.jpg", file) }.getOrDefault(false)
            }
            if (!ok) return null
            trimCache(dir)
        } else {
            file.setLastModified(System.currentTimeMillis())
        }
        return decode(file, maxWidth, maxHeight)
    }

    private fun fetchList(): JSONArray {
        val out = JSONArray()
        for (page in 1..PAGES) {
            val url = Uri.parse(API).buildUpon()
                // Public-domain paintings that the museum flags as highlights.
                .appendQueryParameter("query[bool][must][0][term][is_public_domain]", "true")
                .appendQueryParameter("query[bool][must][1][term][artwork_type_id]", "1")
                .appendQueryParameter("query[bool][must][2][term][is_boosted]", "true")
                .appendQueryParameter("fields", "id,title,artist_title,date_display,image_id,thumbnail")
                .appendQueryParameter("limit", PAGE_SIZE.toString())
                .appendQueryParameter("page", page.toString())
                .build().toString()
            val data = JSONObject(get(url)).optJSONArray("data") ?: break
            for (i in 0 until data.length()) out.put(data.getJSONObject(i))
            if (data.length() < PAGE_SIZE) break
        }
        return out
    }

    private fun parse(json: String): List<Artwork> {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val all = mutableListOf<Artwork>()
        val wide = mutableListOf<Artwork>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val imageId = o.optString("image_id").takeIf { it.isNotBlank() && it != "null" } ?: continue
            val art = Artwork(
                id = o.optInt("id"),
                title = o.optString("title").takeUnless { it == "null" }.orEmpty(),
                artist = o.optString("artist_title").takeUnless { it == "null" }.orEmpty(),
                date = o.optString("date_display").takeUnless { it == "null" }.orEmpty(),
                imageId = imageId,
            )
            all += art
            // A TV is wide: prefer landscape (or square-ish) paintings so they fill the screen.
            val thumb = o.optJSONObject("thumbnail")
            val w = thumb?.optInt("width") ?: 0
            val h = thumb?.optInt("height") ?: 0
            if (w > 0 && h > 0 && w >= h * 0.95) wide += art
        }
        return (if (wide.size >= 20) wide else all).shuffled()
    }

    private fun get(url: String): String {
        val conn = open(url)
        try {
            if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun download(url: String, dest: File): Boolean {
        val conn = open(url)
        try {
            if (conn.responseCode != 200) return false
            val tmp = File(dest.path + ".part")
            conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            return tmp.length() > 0 && tmp.renameTo(dest)
        } finally {
            conn.disconnect()
        }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", USER_AGENT)
        setRequestProperty("AIC-User-Agent", USER_AGENT)
    }

    private fun decode(file: File, maxWidth: Int, maxHeight: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) {
            file.delete()
            return null
        }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxWidth && bounds.outHeight / (sample * 2) >= maxHeight) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun trimCache(dir: File) {
        val files = dir.listFiles { f -> f.name.endsWith(".jpg") }?.sortedByDescending { it.lastModified() } ?: return
        files.drop(MAX_CACHED_IMAGES).forEach { it.delete() }
    }
}
