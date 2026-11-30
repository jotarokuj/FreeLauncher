package fr.reeflauncher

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

// Films western (TMDB, genre 37) : OK ouvre le film dans Nuvio
class WesternActivity : Activity() {
    private lateinit var lv: ListView
    private lateinit var head: TextView
    private lateinit var sub: TextView
    private val movies = ArrayList<Tmdb.Movie>()
    private var mode = 0
    private var query = ""
    private var page = 0
    private var totalPages = 1
    private var loading = false
    private var token = 0   // invalide les réponses d'un chargement périmé

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val hasMore get() = page < totalPages

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = intent.getIntExtra("mode", 0).coerceIn(0, Tmdb.MODES.size - 1)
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
            text = "Gauche/droite : catégorie  •  OK : ouvrir dans Nuvio"
            textSize = 13f; setTextColor(0xFF7C8491.toInt()); setPadding(0, 0, 0, dp(10))
        })
        lv = ListView(this).apply { selector = Ui.pill(dp(10).toFloat(), 1); divider = null }
        root.addView(lv, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        lv.setOnItemClickListener { _, _, pos, _ ->
            when {
                pos == 0 -> askSearch()
                pos - 1 < movies.size -> openMovie(movies[pos - 1])
                else -> load(false)
            }
        }
        updateHead()
        refreshList()
        if (intent.getBooleanExtra("search", false)) askSearch() else load(true)
    }

    private fun updateHead() {
        head.text = "Western  •  via Nuvio"
        sub.text = if (query.isNotEmpty()) "Recherche : $query" else "‹  ${Tmdb.MODES[mode]}  ›"
    }

    private fun refreshList() {
        val rows = ArrayList<String>()
        rows += "🔍  Rechercher un western…"
        movies.forEach { m ->
            rows += m.title + (if (m.year.isNotEmpty()) "  (${m.year})" else "") +
                (if (m.rating.isNotEmpty()) "     ★ ${m.rating}" else "")
        }
        if (hasMore) rows += "▼  Plus de résultats"
        else if (loading) rows += "Chargement…"
        else if (movies.isEmpty()) rows += "Aucun résultat"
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
        if (reset) { token++; movies.clear(); page = 0; totalPages = 1; loading = false; refreshList() }
        if (loading) return
        loading = true
        val my = token
        val key = Config.tmdbKey(this)
        val next = page + 1
        val q = query; val m = mode
        Thread {
            try {
                val r = if (q.isNotEmpty()) Tmdb.search(key, q, next) else Tmdb.discover(key, m, next)
                runOnUiThread {
                    if (my != token) return@runOnUiThread
                    movies.addAll(r.movies); page = next; totalPages = r.totalPages
                    loading = false; refreshList()
                    // une recherche filtrée peut renvoyer une page sans western : on continue
                    if (r.movies.isEmpty() && hasMore && q.isNotEmpty()) load(false)
                }
            } catch (t: Throwable) {
                runOnUiThread {
                    if (my != token) return@runOnUiThread
                    loading = false; refreshList()
                    Toast.makeText(this, "Erreur TMDB : " + (t.message ?: t.javaClass.simpleName),
                        Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun openMovie(m: Tmdb.Movie) {
        Toast.makeText(this, m.title, Toast.LENGTH_SHORT).show()
        val key = Config.tmdbKey(this)
        Thread {
            val imdb = try { Tmdb.imdbId(key, m.id) } catch (t: Throwable) { null }
            runOnUiThread {
                if (imdb == null) {
                    Toast.makeText(this, "Identifiant IMDb introuvable pour ce film", Toast.LENGTH_LONG).show()
                } else {
                    Nuvio.open(this, "movie", imdb, m.id)?.let {
                        Toast.makeText(this, it, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }.start()
    }

    private fun askSearch() {
        val et = EditText(this).apply {
            hint = "Titre…"; setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Rechercher un western")
            .setView(LinearLayout(this).apply { setPadding(dp(24), dp(8), dp(24), 0); addView(et, -1, -2) })
            .setPositiveButton("Chercher") { _, _ ->
                query = et.text.toString().trim(); updateHead(); load(true)
            }
            .setNegativeButton("Annuler") { _, _ -> if (movies.isEmpty() && !loading) load(true) }
            .show()
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.action == KeyEvent.ACTION_DOWN &&
            (e.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || e.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            val d = if (e.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
            mode = (mode + d + Tmdb.MODES.size) % Tmdb.MODES.size
            query = ""; updateHead(); load(true)
            return true
        }
        return super.dispatchKeyEvent(e)
    }
}
