package fr.freelauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

private data class VodEntry(val title: String, val url: String, val group: String,
                            val logo: String, val kind: String)

class CatalogActivity : Activity() {
    private val entries = mutableListOf<VodEntry>()
    private var shown = listOf<VodEntry>()
    private lateinit var list: ListView
    private lateinit var info: TextView
    private var filter = "Tout"
    private val bitmaps = ConcurrentHashMap<String, android.graphics.Bitmap>()
    private val pending = ConcurrentHashMap<String, Boolean>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun prefs() = getSharedPreferences("tmdb", MODE_PRIVATE)
    private fun apiKey() = prefs().getString("key", "") ?: ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(36), dp(18), dp(36), dp(18))
            setBackgroundColor(0xFF101820.toInt())
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "Films et séries"; textSize = 30f; setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val keyButton = Button(this).apply { text = "Clé TMDB" }
        header.addView(keyButton)
        root.addView(header)
        val filters = LinearLayout(this).apply { gravity = Gravity.CENTER; orientation = LinearLayout.HORIZONTAL }
        listOf("Tout", "Films", "Séries").forEach { label ->
            filters.addView(Button(this).apply {
                text = label
                setOnClickListener { filter = label; refreshList() }
            })
        }
        root.addView(filters)
        info = TextView(this).apply {
            text = "Chargement de la playlist…"; textSize = 16f; setTextColor(0xFFB8C2CC.toInt())
            setPadding(0, dp(8), 0, dp(8))
        }
        root.addView(info)
        list = ListView(this).apply {
            divider = null
            selector = GradientDrawable().apply { setColor(0x553F9FE8) }
        }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        keyButton.setOnClickListener { keyDialog() }
        list.setOnItemClickListener { _, _, position, _ -> play(shown[position]) }
        loadPlaylist()
    }

    private fun keyDialog() {
        val edit = EditText(this).apply {
            hint = "Clé API TMDB"; setSingleLine(); setText(apiKey())
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Affiches TMDB").setMessage("Colle ta clé API TMDB (v3). Les logos tvg-logo de la playlist restent prioritaires.")
            .setView(LinearLayout(this).apply { setPadding(dp(24), dp(8), dp(24), 0); addView(edit) })
            .setPositiveButton("Enregistrer") { _, _ ->
                prefs().edit().putString("key", edit.text.toString().trim()).apply()
                bitmaps.clear()
                (list.adapter as? VodAdapter)?.notifyDataSetChanged()
            }.setNegativeButton("Annuler", null).show()
    }

    private fun loadPlaylist() {
        val sources = Store.all(this)
        if (sources.isEmpty()) { info.text = "Ajoute d'abord une playlist dans Télévision > Mes listes."; return }
        val source = sources[Store.active(this).coerceIn(0, sources.size - 1)]
        if (source.type != "m3u") {
            info.text = "Le catalogue VOD de cette version utilise une playlist M3U."
            return
        }
        Thread {
            try {
                val connection = URL(source.url).openConnection() as HttpURLConnection
                connection.connectTimeout = 15000; connection.readTimeout = 60000
                connection.setRequestProperty("User-Agent", "FreeLauncher/1.0")
                val result = mutableListOf<VodEntry>()
                var title = ""; var group = ""; var logo = ""
                val groupRe = Regex("group-title=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
                val logoRe = Regex("tvg-logo=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
                connection.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { raw ->
                        val line = raw.trim()
                        if (line.startsWith("#EXTINF", true)) {
                            title = line.substringAfterLast(",").trim()
                            group = groupRe.find(line)?.groupValues?.get(1).orEmpty()
                            logo = logoRe.find(line)?.groupValues?.get(1).orEmpty()
                        } else if (line.isNotEmpty() && !line.startsWith("#")) {
                            val label = "$group $title".lowercase()
                            val kind = when {
                                Regex("serie|series|série|season|saison|episode|épisode|tv show").containsMatchIn(label) -> "Séries"
                                Regex("film|movie|vod|cinema|cinéma").containsMatchIn(label) -> "Films"
                                else -> if (line.matches(Regex(".*\\.(mkv|mp4|avi|mov)(\\?.*)?", RegexOption.IGNORE_CASE))) "Films" else "Autre"
                            }
                            if (kind != "Autre" && title.isNotBlank())
                                result += VodEntry(title, line, group.ifBlank { kind }, logo, kind)
                            title = ""; group = ""; logo = ""
                        }
                    }
                }
                connection.disconnect()
                runOnUiThread {
                    entries.clear(); entries.addAll(result)
                    refreshList()
                }
            } catch (e: Exception) {
                runOnUiThread { info.text = "Impossible de lire la playlist : ${e.message ?: "erreur réseau"}" }
            }
        }.start()
    }

    private fun refreshList() {
        shown = entries.filter { filter == "Tout" || it.kind == filter }
        info.text = "${shown.size} élément(s) • ${entries.count { it.kind == "Films" }} films • ${entries.count { it.kind == "Séries" }} séries"
        list.adapter = VodAdapter()
    }

    private fun play(item: VodEntry) {
        startActivity(Intent(this, VideoPlayerActivity::class.java)
            .putExtra("url", item.url).putExtra("title", item.title))
    }

    private inner class VodAdapter : android.widget.BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val item = shown[position]
            val row = (convertView as? LinearLayout) ?: LinearLayout(this@CatalogActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(8))
                addView(ImageView(this@CatalogActivity).apply {
                    tag = "poster"; scaleType = ImageView.ScaleType.CENTER_CROP
                }, LinearLayout.LayoutParams(dp(76), dp(108)))
                addView(LinearLayout(this@CatalogActivity).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
                    tag = "labels"
                }, LinearLayout.LayoutParams(0, dp(108), 1f).apply { marginStart = dp(18) })
            }
            val poster = row.getChildAt(0) as ImageView
            val labels = row.getChildAt(1) as LinearLayout
            labels.removeAllViews()
            labels.addView(TextView(this@CatalogActivity).apply {
                text = item.title; textSize = 19f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
                maxLines = 2
            })
            labels.addView(TextView(this@CatalogActivity).apply {
                text = "${item.kind} • ${item.group}"; textSize = 13f; setTextColor(0xFF9BA8B5.toInt())
            })
            poster.setImageDrawable(GradientDrawable().apply {
                setColor(0xFF263746.toInt()); cornerRadius = dp(4).toFloat()
            })
            val source = item.logo.ifBlank { tmdbPoster(item) }
            if (source.isNotBlank()) {
                bitmaps[source]?.let { poster.setImageBitmap(it) } ?: loadPoster(source, poster)
            }
            return row
        }
    }

    private fun tmdbPoster(item: VodEntry): String {
        val key = apiKey()
        if (key.isBlank()) return ""
        val type = if (item.kind == "Films") "movie" else "tv"
        val query = try { URLEncoder.encode(item.title, "UTF-8") } catch (_: Exception) { item.title }
        return "TMDB:$type:$query:$key"
    }

    private fun loadPoster(source: String, view: ImageView) {
        if (pending.putIfAbsent(source, true) != null) return
        Thread {
            try {
                val url = if (source.startsWith("TMDB:")) {
                    val p = source.split(":", limit = 4)
                    val apiUrl = "https://api.themoviedb.org/3/search/${p[1]}?api_key=${p[3]}&query=${p[2]}"
                    val con = URL(apiUrl).openConnection() as HttpURLConnection
                    con.connectTimeout = 10000; con.readTimeout = 10000
                    val json = JSONObject(con.inputStream.bufferedReader().use { it.readText() })
                    con.disconnect()
                    val arr = json.optJSONArray("results")
                    val path = arr?.optJSONObject(0)?.optString("poster_path").orEmpty()
                    if (path.isBlank() || path == "null") "" else "https://image.tmdb.org/t/p/w342$path"
                } else source
                if (url.isNotBlank()) {
                    val con = URL(url).openConnection() as HttpURLConnection
                    con.connectTimeout = 10000; con.readTimeout = 15000
                    val bmp = BitmapFactory.decodeStream(con.inputStream)
                    con.disconnect()
                    if (bmp != null) {
                        bitmaps[source] = bmp
                        runOnUiThread { (list.adapter as? BaseAdapter)?.notifyDataSetChanged() }
                    }
                }
            } catch (_: Exception) { }
            finally { pending.remove(source) }
        }.start()
    }
}
