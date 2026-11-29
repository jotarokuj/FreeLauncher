package fr.freelauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Channel(val name: String, val url: String, val group: String, val logo: String = "")
data class Source(val name: String, val type: String, val url: String, val user: String = "", val pass: String = "")

object Store {
    private fun prefs(c: Context) = c.getSharedPreferences("lists", Context.MODE_PRIVATE)

    fun all(c: Context): MutableList<Source> {
        val out = mutableListOf<Source>()
        val arr = JSONArray(prefs(c).getString("data", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out += Source(o.getString("name"), o.getString("type"), o.getString("url"),
                o.optString("user"), o.optString("pass"))
        }
        return out
    }

    fun save(c: Context, list: List<Source>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("name", it.name).put("type", it.type)
                .put("url", it.url).put("user", it.user).put("pass", it.pass))
        }
        prefs(c).edit().putString("data", arr.toString()).apply()
    }

    fun active(c: Context) = prefs(c).getInt("active", 0)
    fun setActive(c: Context, i: Int) = prefs(c).edit().putInt("active", i).apply()
}

object Loader {
    private const val UA = "VLC/3.0.18 LibVLC/3.0.18"

    fun bytes(url: String): ByteArray {
        val con = URL(url).openConnection() as HttpURLConnection
        con.connectTimeout = 15000
        con.readTimeout = 30000
        con.instanceFollowRedirects = true
        con.setRequestProperty("User-Agent", UA)
        return con.inputStream.use { it.readBytes() }
    }

    private fun get(url: String): String {
        val con = URL(url).openConnection() as HttpURLConnection
        con.connectTimeout = 15000
        con.readTimeout = 60000
        con.instanceFollowRedirects = true
        con.setRequestProperty("User-Agent", UA)
        return con.inputStream.bufferedReader().use { it.readText() }
    }

    fun load(s: Source): List<Channel> = if (s.type == "xtream") xtream(s) else m3u(get(s.url))

    fun m3u(text: String): List<Channel> {
        val out = ArrayList<Channel>()
        val gRe = Regex("group-title=\"([^\"]*)\"")
        val lRe = Regex("tvg-logo=\"([^\"]*)\"")
        var name = ""; var group = ""; var logo = ""
        for (raw in text.lineSequence()) {
            val l = raw.trim()
            if (l.startsWith("#EXTINF")) {
                name = l.substringAfterLast(",").trim()
                group = gRe.find(l)?.groupValues?.get(1)?.trim().orEmpty()
                logo = lRe.find(l)?.groupValues?.get(1).orEmpty()
            } else if (l.isNotEmpty() && !l.startsWith("#")) {
                out += Channel(name.ifEmpty { l }, l, group.ifEmpty { "Sans groupe" }, logo)
                name = ""; group = ""; logo = ""
            }
        }
        return out
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun xtream(s: Source): List<Channel> {
        val base = s.url.trimEnd('/')
        val api = "$base/player_api.php?username=${enc(s.user)}&password=${enc(s.pass)}"
        val cats = HashMap<String, String>()
        val ca = JSONArray(get("$api&action=get_live_categories"))
        for (i in 0 until ca.length()) {
            val o = ca.getJSONObject(i)
            cats[o.optString("category_id")] = o.optString("category_name")
        }
        val sa = JSONArray(get("$api&action=get_live_streams"))
        val out = ArrayList<Channel>(sa.length())
        for (i in 0 until sa.length()) {
            val o = sa.getJSONObject(i)
            out += Channel(
                o.optString("name"),
                "$base/live/${s.user}/${s.pass}/${o.optString("stream_id")}.ts",
                cats[o.optString("category_id")] ?: "Autres",
                o.optString("stream_icon")
            )
        }
        return out
    }
}

object Config {
    val CATS = listOf(
        "web" to "Web", "apps" to "Applications", "photos" to "Photos", "tv" to "Télévision",
        "videos" to "Vidéos", "music" to "Musiques", "disc" to "Disques", "settings" to "Réglages"
    )

    private val DEFAULTS = mapOf(
        "web" to listOf("io.gh.reisxd.tizentube.cobalt"),
        "videos" to listOf("space.nuvio.nativelegacy", "com.amazon.amazonvideo.livingroom", "com.disney.disneyplus"),
        "music" to listOf("com.spotify.tv.android", "com.google.android.youtube.tvmusic")
    )

    private fun prefs(c: Context) = c.getSharedPreferences("custom", Context.MODE_PRIVATE)

    fun mapped(c: Context, cat: String): List<String> {
        val raw = prefs(c).getString("map_$cat", null) ?: return DEFAULTS[cat] ?: emptyList()
        val arr = JSONArray(raw)
        return (0 until arr.length()).map { arr.getString(it) }
    }

    fun setMapped(c: Context, cat: String, list: List<String>) {
        prefs(c).edit().putString("map_$cat", JSONArray(list).toString()).apply()
    }

    fun iconFile(c: Context, cat: String) = File(c.filesDir, "icon_$cat.png")
    fun bgFile(c: Context) = File(c.filesDir, "bg.jpg")

    fun saveImage(bytes: ByteArray, dest: File, maxDim: Int, png: Boolean): Boolean {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        if (o.outWidth <= 0) return false
        var ss = 1
        while (o.outWidth / (ss * 2) >= maxDim || o.outHeight / (ss * 2) >= maxDim) ss *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = ss }) ?: return false
        dest.outputStream().use {
            bmp.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, it)
        }
        return true
    }

    fun resetAll(c: Context) {
        prefs(c).edit().clear().apply()
        CATS.forEach { iconFile(c, it.first).delete() }
        bgFile(c).delete()
    }
}
