package fr.reeflauncher

import org.json.JSONObject
import java.net.URLEncoder

// Accès à l'API TMDB (films western)
object Tmdb {
    const val DEFAULT_KEY = "30500e70099ae6608b991b35f0adfeae"
    const val WESTERN_GENRE = 37

    class Movie(val id: String, val title: String, val year: String, val rating: String)
    class Page(val movies: List<Movie>, val totalPages: Int)

    // Modes d'affichage de l'onglet Western (gauche/droite pour changer)
    val MODES = listOf(
        "Populaires", "Mieux notés", "Récents (2000+)", "Classiques (avant 1970)", "Années 70-80", "Années 90"
    )

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun discoverParams(mode: Int): String = when (mode) {
        1 -> "sort_by=vote_average.desc&vote_count.gte=300"
        2 -> "sort_by=popularity.desc&primary_release_date.gte=2000-01-01"
        3 -> "sort_by=vote_count.desc&primary_release_date.lte=1969-12-31"
        4 -> "sort_by=vote_count.desc&primary_release_date.gte=1970-01-01&primary_release_date.lte=1989-12-31"
        5 -> "sort_by=vote_count.desc&primary_release_date.gte=1990-01-01&primary_release_date.lte=1999-12-31"
        else -> "sort_by=popularity.desc"
    }

    private fun parse(o: JSONObject, westernOnly: Boolean): Page {
        val arr = o.optJSONArray("results")
        val out = ArrayList<Movie>()
        if (arr != null) for (i in 0 until arr.length()) {
            val m = arr.getJSONObject(i)
            if (westernOnly) {
                val g = m.optJSONArray("genre_ids")
                var ok = false
                if (g != null) for (j in 0 until g.length()) if (g.getInt(j) == WESTERN_GENRE) ok = true
                if (!ok) continue
            }
            val rating = m.optDouble("vote_average", 0.0)
            out += Movie(
                m.optInt("id").toString(),
                m.optString("title"),
                m.optString("release_date").take(4),
                if (rating > 0) String.format(java.util.Locale.US, "%.1f", rating) else ""
            )
        }
        return Page(out, o.optInt("total_pages", 1))
    }

    fun discover(key: String, mode: Int, page: Int): Page {
        val url = "https://api.themoviedb.org/3/discover/movie?api_key=$key&language=fr-FR" +
            "&with_genres=$WESTERN_GENRE&include_adult=false&page=$page&" + discoverParams(mode)
        return parse(JSONObject(Loader.text(url)), false)
    }

    fun search(key: String, query: String, page: Int): Page {
        val url = "https://api.themoviedb.org/3/search/movie?api_key=$key&language=fr-FR" +
            "&include_adult=false&page=$page&query=" + enc(query)
        return parse(JSONObject(Loader.text(url)), true)
    }

    /** Identifiant IMDb d'un film TMDB (nécessaire pour ouvrir le titre dans Nuvio). */
    fun imdbId(key: String, tmdbId: String): String? {
        val o = JSONObject(Loader.text("https://api.themoviedb.org/3/movie/$tmdbId/external_ids?api_key=$key"))
        return o.optString("imdb_id").takeIf { it.startsWith("tt") }
    }
}
