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

// Catalogue films / séries (Cinemeta, le catalogue public de Stremio/Nuvio) : OK ouvre le titre dans Nuvio
class CatalogActivity : Activity() {
    private class Meta(val id: String, val name: String, val year: String, val rating: String, val tmdb: String)

    private val genres = listOf(
        "" to "Populaires", "Action" to "Action", "Adventure" to "Aventure", "Animation" to "Animation",
        "Comedy" to "Comédie", "Crime" to "Crime", "Documentary" to "Documentaire", "Drama" to "Drame",
        "Family" to "Famille", "Fantasy" to "Fantastique", "History" to "Histoire", "Horror" to "Horreur",
        "Mystery" to "Mystère", "Romance" to "Romance", "Sci-Fi" to "Science-fiction",
        "Thriller" to "Thriller", "War" to "Guerre", "Western" to "Western"
    )

    private lateinit var lv: ListView
    private lateinit var head: TextView
    private lateinit var sub: TextView
    private val metas = ArrayList<Meta>()
    private var type = "movie"
    private var gi = 0
    private var query = ""
    private var skip = 0
    private var hasMore = false
    private var loading = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        type = intent.getStringExtra("type") ?: "movie"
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
                pos - 1 < metas.size -> {
                    val m = metas[pos - 1]
                    Nuvio.open(this, type, m.id, m.tmdb.ifEmpty { null })?.let {
                        Toast.makeText(this, it, Toast.LENGTH_LONG).show()
                    }
                }
                else -> load(false)
            }
        }
        updateHead()
        refreshList()
        load(true)
    }

    private fun updateHead() {
        head.text = (if (type == "movie") "Films" else "Séries") + "  •  via Nuvio"
        sub.text = if (query.isNotEmpty()) "Recherche : $query" else "‹  ${genres[gi].second}  ›"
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
        if (reset) { metas.clear(); skip = 0; hasMore = false; refreshList() }
        Thread {
            try {
                val extras = ArrayList<String>()
                if (query.isNotEmpty()) extras += "search=" + URLEncoder.encode(query, "UTF-8").replace("+", "%20")
                else if (genres[gi].first.isNotEmpty()) extras += "genre=" + genres[gi].first
                if (skip > 0) extras += "skip=$skip"
                val url = "https://v3-cinemeta.strem.io/catalog/$type/top" +
                    (if (extras.isEmpty()) "" else "/" + extras.joinToString("&")) + ".json"
                val arr = JSONObject(Loader.text(url)).optJSONArray("metas") ?: JSONArray()
                val fresh = ArrayList<Meta>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optString("id")
                    if (!id.startsWith("tt")) continue
                    fresh += Meta(id, o.optString("name"),
                        o.optString("releaseInfo").ifEmpty { o.optString("year") },
                        o.optString("imdbRating"), o.optString("moviedb_id"))
                }
                runOnUiThread {
                    metas.addAll(fresh); skip += arr.length(); hasMore = arr.length() >= 20
                    loading = false; refreshList()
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
