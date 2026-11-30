package fr.freelauncher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

object Nuvio {
    // Nuvio Legacy en premier, puis les autres versions/forks connus
    val KNOWN_PKGS = listOf(
        "space.nuvio.nativelegacy",
        "com.nuvio.tv",
        "com.nuvio.app",
        "space.nuvio.app",
        "space.nuvio.tv"
    )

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

    fun installedForks(c: Context): List<Pair<String, String>> {
        val pm = c.packageManager
        val seen = HashSet<String>()
        val results = mutableListOf<Pair<String, String>>()

        // 1. Vérifier les packages connus
        for (pkg in KNOWN_PKGS) {
            if (launchIntent(c, pkg) != null && seen.add(pkg)) {
                val label = try {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                } catch (e: Exception) { pkg }
                results += pkg to "$label ($pkg)"
            }
        }

        // 2. Chercher toutes les apps installées contenant "nuvio" ou répondant au schéma nuvio://
        val allIntents = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0) +
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0) +
            pm.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse("nuvio://meta")), 0)

        for (ri in allIntents) {
            val pkg = ri.activityInfo.packageName
            if (pkg != c.packageName && seen.add(pkg)) {
                val label = ri.loadLabel(pm).toString()
                if (pkg.lowercase().contains("nuvio") || label.lowercase().contains("nuvio")) {
                    results += pkg to "$label ($pkg)"
                }
            }
        }
        return results
    }

    fun selectedPackage(c: Context): String? {
        val chosen = Config.nuvioPackage(c)
        if (chosen.isNotEmpty() && launchIntent(c, chosen) != null) return chosen
        return installedForks(c).firstOrNull()?.first
    }

    private fun fill(tpl: String, type: String, imdb: String, tmdb: String?) = tpl
        .replace("{type}", type)
        .replace("{tv}", if (type == "series") "tv" else "movie")
        .replace("{imdb}", imdb)
        .replace("{tmdb}", tmdb ?: "")

    /** Renvoie null si tout va bien, sinon un message à afficher. */
    fun open(c: Context, type: String, imdb: String, tmdb: String?): String? {
        val pkg = selectedPackage(c) ?: return "Aucune application Nuvio installée (vérifie Réglages ▸ Personnaliser)"
        val mode = Config.nuvioMode(c)
        val app = launchIntent(c, pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return "Impossible de lancer $pkg"
        if (mode == 0) { c.startActivity(app); return null }
        val tpl = TEMPLATES[(mode - 1).coerceIn(0, TEMPLATES.size - 1)]
        if (tpl.contains("{tmdb}") && tmdb.isNullOrEmpty()) return "Ce format exige l'identifiant TMDB (absent ici)"
        val uri = Uri.parse(fill(tpl, type, imdb, tmdb))
        return try {
            c.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            null
        } catch (e: ActivityNotFoundException) {
            c.startActivity(app)
            "Lien non reconnu par cette version de Nuvio : essaye un autre format dans Personnaliser"
        }
    }
}
