package fr.freelauncher

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

// Catalogue films / séries / western via TMDB (avec clé API) et résolution IMDb pour Nuvio
class CatalogActivity : Activity() {
    private class Meta(val imdbId: String, val name: String, val year: String, val rating: String, val tmdbId: String)

    // (Nom Cinemeta, ID Genre TMDB, Libellé FR)
    private data class GenreItem(val cinemeta: String, val tmdbMovieId: Int, val tmdbTvId: Int, val label: String)

    private val genres = listOf(
        GenreItem("", 0, 0, "Populaires"),
        GenreItem("Western", 37, 37, "Western"),
        GenreItem("Action", 28, 10759, "Action"),
        GenreItem("Adventure", 12, 10759, "Aventure"),
        GenreItem("Animation", 16, 16, "Animation"),
        GenreItem("Comedy", 35, 35, "Comédie"),
        GenreItem("Crime", 80, 80, "Crime"),
        GenreItem("Documentary", 99, 99, "Documentaire"),
        GenreItem("Drama", 18, 18, "Drame"),
        GenreItem("Family", 10751, 10751, "Famille"),
        GenreItem("Fantasy", 14, 10765, "Fantastique"),
        GenreItem("History", 36, 36, "Histoire"),
        GenreItem("Horror", 27, 9648, "Horreur"),
        GenreItem("Mystery", 9648, 9648, "Mystère"),
        GenreItem("Romance", 10749, 10749, "Romance"),
        GenreItem("Sci-Fi", 878, 10765, "Science-fiction"),
        GenreItem("Thriller", 53, 80, "Thriller"),
        GenreItem("War", 10752, 10768, "Guerre")
    )

    private lateinit var lv: ListView
    private lateinit var head: TextView
    private lateinit var sub: TextView
    private val metas = ArrayList<Meta>()
    private var type = "movie"
    private var customTitle: String? = null
    private var gi = 0
    private var query = ""
    private var page = 1
    private var hasMore = false
    private var loading = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        type = intent.getStringExtra("type") ?: "movie"
        customTitle = intent.getStringExtra("title")
        val initGenre = intent.getStringExtra("genre")
        if (!initGenre.isNullOrEmpty()) {
            val idx = genres.indexOfFirst { it.cinemeta.equals(initGenre, ignoreCase = true) }
            if (idx >= 0) gi = idx
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.panelBg()
            setPadding(dp(60), dp(30), dp(60), dp(20))
        }
        head = TextView(this).apply { textSize = 32f; setTextColor(Color.WHITE); typeface = Ui.medium }
        sub = TextView(this).apply {
            textSize = 18f; setTextColor(0xFFB8BEC8.toInt()); setPadding(0, dp(4), 0, dp(2))
        }
        root.addView(head)
        root.addView(sub)
        root.addView(TextView(this).apply {
            text = "Gauche/droite : genre  •  OK : ouvrir dans Nuvio"
            textSize = 13f; setTextColor(0xFF7C8491.toInt()); setPadding(0, 0, 0, dp(10))
        })
        lv = ListView(this).apply { selector = Ui.pill(dp(10).toFloat(), 1); divider = null }
        root.addView(lv, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        lv.setOnItemClickListener { _, _, pos, _ ->
            when {
                pos == 0 -> askSearch()
                pos - 1 < metas.size -> openMeta(metas[pos - 1])
                else -> load(false)
            }
        }
        updateHead()
        refreshList()
        load(true)
    }

    private fun openMeta(m: Meta) {
        if (m.imdbId.isNotEmpty()) {
            Nuvio.open(this, type, m.imdbId, m.tmdbId.ifEmpty { null })?.let {
                Toast.makeText(this, it, Toast.LENGTH_LONG).show()
            }
            return
        }
        // Résoudre l'ID IMDb via TMDB si manquant
        val key = Config.tmdbKey(this)
        val tmdbMedia = if (type == "series") "tv" else "movie"
        Toast.makeText(this, "Ouverture…", Toast.LENGTH_SHORT).show()
        Thread {
            var resolvedImdb = ""
            try {
                val extUrl = "https://api.themoviedb.org/3/$tmdbMedia/${m.tmdbId}/external_ids?api_key=$key"
                val obj = JSONObject(Loader.text(extUrl))
                resolvedImdb = obj.optString("imdb_id")
            } catch (_: Throwable) {}
            runOnUiThread {
                Nuvio.open(this, type, resolvedImdb, m.tmdbId.ifEmpty { null })?.let {
                    Toast.makeText(this, it, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun updateHead() {
        val baseLabel = customTitle ?: (if (type == "movie") "Films" else "Séries")
        head.text = "$baseLabel  •  via Nuvio"
        sub.text = if (query.isNotEmpty()) "Recherche : $query" else "‹  ${genres[gi].label}  ›"
    }

    private fun refreshList() {
        val rows = ArrayList<String>()
        rows += "🔍  Rechercher…"
        metas.forEach { m ->
            rows += m.name + (if (m.year.isNotEmpty()) "  (${m.year})" else "") +
                (if (m.rating.isNotEmpty()) "     ★ ${m.rating}" else "")
        }
        if (hasMore) rows += "▼  Plus de résultats"
        else if (loading) rows += "Chargement…"
        val pos = lv.firstVisiblePosition
        lv.adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, rows) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(Color.WHITE); v.textSize = 20f; v.maxLines = 1
                v.setPadding(dp(16), dp(12), dp(16), dp(12))
                return v
            }
        }
        if (pos > 0 && pos < rows.size) lv.setSelection(pos)
    }

    private fun load(reset: Boolean) {
        if (loading) return
        loading = true
        if (reset) { metas.clear(); page = 1; hasMore = false; refreshList() }
        Thread {
            try {
                val key = Config.tmdbKey(this)
                val fresh = ArrayList<Meta>()
                var totalPages = 1

                if (key.isNotEmpty()) {
                    val tmdbMedia = if (type == "series") "tv" else "movie"
                    val gItem = genres[gi]
                    val gId = if (type == "series") gItem.tmdbTvId else gItem.tmdbMovieId
                    val url = if (query.isNotEmpty()) {
                        val qEnc = URLEncoder.encode(query, "UTF-8")
                        "https://api.themoviedb.org/3/search/$tmdbMedia?api_key=$key&language=fr-FR&query=$qEnc&page=$page&include_adult=false"
                    } else if (gId > 0) {
                        "https://api.themoviedb.org/3/discover/$tmdbMedia?api_key=$key&language=fr-FR&with_genres=$gId&sort_by=popularity.desc&page=$page&include_adult=false"
                    } else {
                        "https://api.themoviedb.org/3/$tmdbMedia/popular?api_key=$key&language=fr-FR&page=$page"
                    }
                    val rootObj = JSONObject(Loader.text(url))
                    totalPages = rootObj.optInt("total_pages", 1)
                    val arr = rootObj.optJSONArray("results") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val tmdbId = o.optInt("id", 0)
                        if (tmdbId == 0) continue
                        val title = o.optString("title").ifEmpty { o.optString("name") }
                        val rawDate = o.optString("release_date").ifEmpty { o.optString("first_air_date") }
                        val year = if (rawDate.length >= 4) rawDate.substring(0, 4) else ""
                        val vote = o.optDouble("vote_average", 0.0)
                        val rating = if (vote > 0.0) String.format("%.1f", vote) else ""
                        fresh += Meta("", title, year, rating, tmdbId.toString())
                    }
                } else {
                    // Fallback Cinemeta
                    val extras = ArrayList<String>()
                    if (query.isNotEmpty()) extras += "search=" + URLEncoder.encode(query, "UTF-8").replace("+", "%20")
                    else if (genres[gi].cinemeta.isNotEmpty()) extras += "genre=" + genres[gi].cinemeta
                    val skip = (page - 1) * 20
                    if (skip > 0) extras += "skip=$skip"
                    val url = "https://v3-cinemeta.strem.io/catalog/$type/top" +
                        (if (extras.isEmpty()) "" else "/" + extras.joinToString("&")) + ".json"
                    val arr = JSONObject(Loader.text(url)).optJSONArray("metas") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val id = o.optString("id")
                        if (!id.startsWith("tt")) continue
                        fresh += Meta(id, o.optString("name"),
                            o.optString("releaseInfo").ifEmpty { o.optString("year") },
                            o.optString("imdbRating"), o.optString("moviedb_id"))
                    }
                    totalPages = if (arr.length() >= 20) page + 1 else page
                }

                runOnUiThread {
                    metas.addAll(fresh)
                    hasMore = page < totalPages
                    page++
                    loading = false
                    refreshList()
                }
            } catch (t: Throwable) {
                runOnUiThread {
                    loading = false; refreshList()
                    Toast.makeText(this, "Erreur de chargement : " + (t.message ?: t.javaClass.simpleName),
                        Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun askSearch() {
        val et = EditText(this).apply {
            hint = "Titre…"; setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Rechercher")
            .setView(LinearLayout(this).apply { setPadding(dp(24), dp(8), dp(24), 0); addView(et, -1, -2) })
            .setPositiveButton("Chercher") { _, _ ->
                query = et.text.toString().trim(); updateHead(); load(true)
            }.setNegativeButton("Annuler", null).show()
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.action == KeyEvent.ACTION_DOWN &&
            (e.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || e.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            val d = if (e.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
            gi = (gi + d + genres.size) % genres.size
            query = ""; updateHead(); load(true)
            return true
        }
        return super.dispatchKeyEvent(e)
    }
}
