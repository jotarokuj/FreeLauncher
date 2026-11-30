package fr.reeflauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.JsonReader
import android.util.JsonToken
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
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

    private fun open(url: String): InputStream {
        var u = url
        repeat(6) {
            val con = URL(u).openConnection() as HttpURLConnection
            con.connectTimeout = 15000
            con.readTimeout = 60000
            con.instanceFollowRedirects = false
            con.setRequestProperty("User-Agent", UA)
            val code = con.responseCode
            if (code in 300..399) {
                val loc = con.getHeaderField("Location") ?: throw IOException("Redirection invalide")
                u = URL(URL(u), loc).toString()
                con.disconnect()
            } else return con.inputStream
        }
        throw IOException("Trop de redirections")
    }

    fun bytes(url: String): ByteArray = open(url).use { it.readBytes() }

    fun text(url: String): String = open(url).bufferedReader(Charsets.UTF_8).use { it.readText() }

    fun load(s: Source, progress: (Int) -> Unit = {}): List<Channel> =
        if (s.type == "xtream") xtream(s, progress) else m3u(open(s.url), progress)

    // Lecture en flux : on ne garde jamais le fichier entier en mémoire
    fun m3u(input: InputStream, progress: (Int) -> Unit): List<Channel> {
        val out = ArrayList<Channel>()
        val pool = HashMap<String, String>()
        val gRe = Regex("group-title=\"([^\"]*)\"")
        var name = ""; var group = ""
        BufferedReader(InputStreamReader(input, Charsets.UTF_8), 65536).useLines { lines ->
            for (raw in lines) {
                val l = raw.trim()
                if (l.startsWith("#EXTINF")) {
                    name = l.substringAfterLast(",").trim()
                    group = gRe.find(l)?.groupValues?.get(1)?.trim().orEmpty()
                } else if (l.isNotEmpty() && !l.startsWith("#")) {
                    val g = group.ifEmpty { "Sans groupe" }
                    out += Channel(name.ifEmpty { l }, l, pool.getOrPut(g) { g })
                    name = ""; group = ""
                    if (out.size % 2000 == 0) progress(out.size)
                }
            }
        }
        return out
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun str(r: JsonReader): String =
        if (r.peek() == JsonToken.NULL) { r.nextNull(); "" } else r.nextString()

    private fun xtream(s: Source, progress: (Int) -> Unit): List<Channel> {
        val base = s.url.trimEnd('/')
        val api = "$base/player_api.php?username=${enc(s.user)}&password=${enc(s.pass)}"
        val cats = HashMap<String, String>()
        JsonReader(InputStreamReader(open("$api&action=get_live_categories"), Charsets.UTF_8)).use { r ->
            r.beginArray()
            while (r.hasNext()) {
                var id = ""; var nm = ""
                r.beginObject()
                while (r.hasNext()) {
                    when (r.nextName()) {
                        "category_id" -> id = str(r)
                        "category_name" -> nm = str(r)
                        else -> r.skipValue()
                    }
                }
                r.endObject()
                cats[id] = nm
            }
            r.endArray()
        }
        val out = ArrayList<Channel>()
        JsonReader(InputStreamReader(open("$api&action=get_live_streams"), Charsets.UTF_8)).use { r ->
            r.beginArray()
            while (r.hasNext()) {
                var name = ""; var id = ""; var cat = ""
                r.beginObject()
                while (r.hasNext()) {
                    when (r.nextName()) {
                        "name" -> name = str(r)
                        "stream_id" -> id = str(r)
                        "category_id" -> cat = str(r)
                        else -> r.skipValue()
                    }
                }
                r.endObject()
                out += Channel(name, "$base/live/${s.user}/${s.pass}/$id.ts", cats[cat] ?: "Autres")
                if (out.size % 2000 == 0) progress(out.size)
            }
            r.endArray()
        }
        return out
    }
}

// Cache disque : ouverture instantanée aux lancements suivants
object Cache {
    private fun file(c: Context, s: Source) =
        File(c.filesDir, "ch_" + Integer.toHexString((s.type + s.url + s.user).hashCode()) + ".tsv")

    fun ageMs(c: Context, s: Source): Long {
        val f = file(c, s)
        return if (f.exists()) System.currentTimeMillis() - f.lastModified() else Long.MAX_VALUE
    }

    fun load(c: Context, s: Source): List<Channel>? {
        val f = file(c, s)
        if (!f.exists()) return null
        val pool = HashMap<String, String>()
        val out = ArrayList<Channel>()
        f.bufferedReader(Charsets.UTF_8, 65536).useLines { lines ->
            for (l in lines) {
                val p = l.split('\t', limit = 3)
                if (p.size == 3) out += Channel(p[1], p[2], pool.getOrPut(p[0]) { p[0] })
            }
        }
        return if (out.isEmpty()) null else out
    }

    fun save(c: Context, s: Source, list: List<Channel>) {
        val f = file(c, s)
        val tmp = File(f.path + ".tmp")
        tmp.bufferedWriter(Charsets.UTF_8, 65536).use { w ->
            for (ch in list) {
                w.write(ch.group.replace('\t', ' ')); w.write("\t")
                w.write(ch.name.replace('\t', ' ')); w.write("\t")
                w.write(ch.url); w.write("\n")
            }
        }
        tmp.renameTo(f)
    }
}

object Config {
    val CATS = listOf(
        "web" to "Web", "apps" to "Applications", "photos" to "Photos", "tv" to "Télévision",
        "videos" to "Vidéos", "western" to "Western", "music" to "Musiques", "disc" to "Disques", "settings" to "Réglages"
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

    fun srcKey(s: Source): String = Integer.toHexString((s.type + s.url + s.user).hashCode())

    fun sortMode(c: Context) = prefs(c).getInt("sort", 0)
    fun setSortMode(c: Context, m: Int) = prefs(c).edit().putInt("sort", m).apply()

    fun nuvioMode(c: Context) = prefs(c).getInt("nuvio_mode", 1)
    fun setNuvioMode(c: Context, m: Int) = prefs(c).edit().putInt("nuvio_mode", m).apply()

    // ---- Application Nuvio choisie ("" = automatique) ----
    fun nuvioPkg(c: Context) = prefs(c).getString("nuvio_pkg", "") ?: ""
    fun setNuvioPkg(c: Context, p: String) = prefs(c).edit().putString("nuvio_pkg", p).apply()

    // ---- Clé TMDB (modifiable, sinon clé par défaut) ----
    fun tmdbKey(c: Context) = prefs(c).getString("tmdb_key", null)?.takeIf { it.isNotBlank() } ?: Tmdb.DEFAULT_KEY
    fun setTmdbKey(c: Context, k: String) = prefs(c).edit().putString("tmdb_key", k.trim()).apply()

    // ---- Filtre d'affichage des chaînes (par liste) ----
    class ChFilter(val hidden: Set<String>, val keep: List<String>, val drop: List<String>) {
        val active get() = hidden.isNotEmpty() || keep.isNotEmpty() || drop.isNotEmpty()
        fun passes(ch: Channel): Boolean {
            if (ch.group in hidden) return false
            if (keep.isNotEmpty() || drop.isNotEmpty()) {
                val hay = (ch.group + " " + ch.name).lowercase()
                if (keep.isNotEmpty() && keep.none { hay.contains(it) }) return false
                if (drop.any { hay.contains(it) }) return false
            }
            return true
        }
    }

    fun splitWords(s: String): List<String> =
        s.split(',', ';', '|', '\n').map { it.trim().lowercase() }.filter { it.isNotEmpty() }

    fun filterHidden(c: Context, key: String): Set<String> {
        val arr = JSONArray(prefs(c).getString("fhide_$key", "[]") ?: "[]")
        return (0 until arr.length()).map { arr.getString(it) }.toSet()
    }
    fun setFilterHidden(c: Context, key: String, v: Set<String>) =
        prefs(c).edit().putString("fhide_$key", JSONArray(v.toList()).toString()).apply()

    fun filterKeepText(c: Context, key: String) = prefs(c).getString("fkeep_$key", "") ?: ""
    fun filterDropText(c: Context, key: String) = prefs(c).getString("fdrop_$key", "") ?: ""
    fun setFilterWords(c: Context, key: String, keep: String, drop: String) =
        prefs(c).edit().putString("fkeep_$key", keep.trim()).putString("fdrop_$key", drop.trim()).apply()

    fun filter(c: Context, key: String) =
        ChFilter(filterHidden(c, key), splitWords(filterKeepText(c, key)), splitWords(filterDropText(c, key)))

    fun clearFilter(c: Context, key: String) =
        prefs(c).edit().remove("fhide_$key").remove("fkeep_$key").remove("fdrop_$key").apply()

    fun nums(c: Context, key: String): MutableMap<String, Int> {
        val out = HashMap<String, Int>()
        val o = JSONObject(prefs(c).getString("nums_$key", "{}") ?: "{}")
        val it = o.keys()
        while (it.hasNext()) { val k = it.next(); out[k] = o.optInt(k) }
        return out
    }

    fun saveNums(c: Context, key: String, m: Map<String, Int>) {
        prefs(c).edit().putString("nums_$key", JSONObject(m).toString()).apply()
    }

    fun resetAll(c: Context) {
        prefs(c).edit().clear().apply()
        CATS.forEach { iconFile(c, it.first).delete() }
        bgFile(c).delete()
    }
}
