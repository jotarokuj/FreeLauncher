package fr.reeflauncher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

object Nuvio {
    // Nuvio Legacy en premier, puis les autres versions connues
    val PKGS = listOf("space.nuvio.nativelegacy", "com.nuvio.tv", "com.nuvio.app")

    // {type} = movie|series   {tv} = movie|tv   {imdb} = tt...   {tmdb} = identifiant TMDB
    val TEMPLATES = listOf(
        "nuvio://meta?type={type}&id={imdb}",
        "nuvio://detail/{type}/{imdb}",
        "nuvio://detail/{tv}/{imdb}",
        "nuvio://{type}/{imdb}",
        "nuvio://tmdb/{tv}/{tmdb}"
    )

    private fun launchIntent(c: Context, pkg: String): Intent? =
        c.packageManager.getLeanbackLaunchIntentForPackage(pkg) ?: c.packageManager.getLaunchIntentForPackage(pkg)

    /** App choisie dans Personnaliser si elle est installée, sinon la première version connue. */
    fun installed(c: Context): String? {
        val chosen = Config.nuvioPkg(c)
        if (chosen.isNotEmpty() && launchIntent(c, chosen) != null) return chosen
        return PKGS.firstOrNull { launchIntent(c, it) != null }
    }

    private fun fill(tpl: String, type: String, imdb: String, tmdb: String?) = tpl
        .replace("{type}", type)
        .replace("{tv}", if (type == "series") "tv" else "movie")
        .replace("{imdb}", imdb)
        .replace("{tmdb}", tmdb ?: "")

    /** Renvoie null si tout va bien, sinon un message à afficher. */
    fun open(c: Context, type: String, imdb: String, tmdb: String?): String? {
        val pkg = installed(c) ?: return "Nuvio n'est pas installé"
        val mode = Config.nuvioMode(c)
        val app = launchIntent(c, pkg)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (mode == 0) { c.startActivity(app); return null }
        val tpl = TEMPLATES[(mode - 1).coerceIn(0, TEMPLATES.size - 1)]
        if (tpl.contains("{tmdb}") && tmdb.isNullOrEmpty()) return "Ce format exige l'identifiant TMDB (absent ici)"
        val uri = Uri.parse(fill(tpl, type, imdb, tmdb))
        return try {
            c.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            null
        } catch (e: ActivityNotFoundException) {
            c.startActivity(app)
            "Lien non reconnu par Nuvio : choisis un autre format dans Personnaliser"
        }
    }
}
