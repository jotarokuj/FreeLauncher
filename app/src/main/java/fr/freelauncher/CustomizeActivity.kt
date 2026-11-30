package fr.freelauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.io.File

class CustomizeActivity : Activity() {
    private var pendingTarget: String? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun dlg() = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.panelBg()
            setPadding(dp(60), dp(30), dp(60), dp(20))
        }
        root.addView(TextView(this).apply {
            text = "Personnaliser"; textSize = 32f; setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(12))
        })
        val items = listOf(
            "Applications par catégorie",
            "Icône d'une catégorie",
            "Fond d'écran",
            "Filtrage et tri des chaînes",
            "Application Nuvio (choix du fork et format)",
            "Clé API TMDB",
            "Tout réinitialiser"
        )
        val lv = ListView(this).apply {
            selector = Ui.pill(dp(10).toFloat(), 1); divider = null
            adapter = object : ArrayAdapter<String>(this@CustomizeActivity, android.R.layout.simple_list_item_1, items) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val v = super.getView(position, convertView, parent) as TextView
                    v.setTextColor(Color.WHITE); v.textSize = 20f
                    v.setPadding(dp(16), dp(14), dp(16), dp(14))
                    return v
                }
            }
        }
        root.addView(lv, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        lv.setOnItemClickListener { _, _, pos, _ ->
            when (pos) {
                0 -> pickCategory("Quelle catégorie ?", false) { mapApps(it) }
                1 -> pickCategory("Icône de quelle catégorie ?", true) { id ->
                    imageDialog(id, "Icône : " + Config.CATS.first { it.first == id }.second)
                }
                2 -> imageDialog("bg", "Fond d'écran")
                3 -> tvFilterAndSortMenu()
                4 -> nuvioSettingsMenu()
                5 -> tmdbDialog()
                6 -> dlg().setTitle("Tout réinitialiser ?")
                    .setPositiveButton("Oui") { _, _ -> Config.resetAll(this); toast("Réinitialisé") }
                    .setNegativeButton("Non", null).show()
            }
        }
    }

    private fun pickCategory(title: String, withApps: Boolean, onPick: (String) -> Unit) {
        val cats = Config.CATS.filter { withApps || it.first != "apps" }
        dlg().setTitle(title)
            .setItems(cats.map { it.second }.toTypedArray()) { _, i -> onPick(cats[i].first) }
            .setNegativeButton("Annuler", null).show()
    }

    // ---------- Applis par catégorie ----------
    private fun mapApps(cat: String) {
        val pm = packageManager
        val seen = HashSet<String>()
        val cand = (pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0) +
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0))
            .filter { it.activityInfo.packageName != packageName && seen.add(it.activityInfo.packageName) }
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .sortedBy { it.second.lowercase() }
        val before = Config.mapped(this, cat)
        val checked = BooleanArray(cand.size) { before.contains(cand[it].first) }
        val name = Config.CATS.first { it.first == cat }.second
        dlg().setTitle("Applications : $name")
            .setMultiChoiceItems(cand.map { it.second }.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("OK") { _, _ ->
                val known = cand.map { it.first }.toSet()
                val keep = before.filter { it !in known }
                Config.setMapped(this, cat, keep + cand.indices.filter { checked[it] }.map { cand[it].first })
                toast("Enregistré")
            }.setNegativeButton("Annuler", null).show()
    }

    // ---------- Images (icônes / fond) ----------
    private fun dest(target: String): File =
        if (target == "bg") Config.bgFile(this) else Config.iconFile(this, target)

    private fun imageDialog(target: String, label: String) {
        dlg().setTitle(label)
            .setItems(arrayOf("Choisir un fichier", "Depuis une URL", "Réinitialiser")) { _, w ->
                when (w) {
                    0 -> pickFile(target)
                    1 -> urlDialog(target)
                    2 -> { dest(target).delete(); toast("Réinitialisé") }
                }
            }.setNegativeButton("Annuler", null).show()
    }

    private fun pickFile(target: String) {
        pendingTarget = target
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 1)
        } catch (e: Exception) {
            try {
                startActivityForResult(Intent(Intent.ACTION_GET_CONTENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 1)
            } catch (e2: Exception) {
                toast("Pas de sélecteur de fichiers ici : utilise l'URL")
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        val target = pendingTarget ?: return
        if (resultCode != RESULT_OK) return
        Thread {
            try {
                val b = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (b != null) store(target, b) else fail()
            } catch (e: Exception) { fail() }
        }.start()
    }

    private fun urlDialog(target: String) {
        val et = EditText(this).apply {
            hint = "https://…/image.png"; setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        dlg().setTitle("URL de l'image")
            .setView(LinearLayout(this).apply { setPadding(dp(24), dp(8), dp(24), 0); addView(et, -1, -2) })
            .setPositiveButton("Télécharger") { _, _ ->
                val u = et.text.toString().trim()
                if (u.isNotEmpty()) Thread {
                    try { store(target, Loader.bytes(u)) } catch (e: Exception) { fail() }
                }.start()
            }.setNegativeButton("Annuler", null).show()
    }

    private fun store(target: String, bytes: ByteArray) {
        val ok = Config.saveImage(bytes, dest(target), if (target == "bg") 1920 else 256, target != "bg")
        runOnUiThread { toast(if (ok) "Image appliquée" else "Image invalide (PNG, JPG ou WebP)") }
    }

    private fun fail() = runOnUiThread { toast("Impossible de charger l'image") }

    // ---------- Filtrage et tri des chaînes ----------
    private fun tvFilterAndSortMenu() {
        val curFilter = when (Config.tvFilterMode(this)) {
            1 -> "Mes chaînes numérotées uniquement"
            2 -> "Groupes sélectionnés uniquement"
            3 -> "Masquer Adultes / VOD"
            else -> "Tout afficher"
        }
        val curKw = Config.tvKeywordFilter(this)
        val options = arrayOf(
            "Mode d'affichage ($curFilter)",
            "Choisir les groupes visibles",
            "Filtre par mot-clé (${if (curKw.isEmpty()) "aucun" else curKw})",
            "Ordre de tri des chaînes",
            "Effacer les numéros de chaînes"
        )
        dlg().setTitle("Filtrage et tri des chaînes")
            .setItems(options) { _, w ->
                when (w) {
                    0 -> tvFilterModeDialog()
                    1 -> selectGroupsDialog()
                    2 -> keywordFilterDialog()
                    3 -> sortDialog()
                    4 -> {
                        val s = Store.all(this).getOrNull(Store.active(this))
                        if (s != null) { Config.saveNums(this, Config.srcKey(s), HashMap()); toast("Numéros effacés") }
                    }
                }
            }.setNegativeButton("Fermer", null).show()
    }

    private fun tvFilterModeDialog() {
        val labels = arrayOf(
            "Tout afficher (par défaut)",
            "Mes chaînes numérotées uniquement (★)",
            "Uniquement les groupes autorisés",
            "Masquer Adultes (XXX) et VOD"
        )
        dlg().setTitle("Que faut-il afficher dans les chaînes ?")
            .setSingleChoiceItems(labels, Config.tvFilterMode(this)) { d, i ->
                Config.setTvFilterMode(this, i)
                toast("Filtre appliqué")
                d.dismiss()
            }.setNegativeButton("Annuler", null).show()
    }

    private fun selectGroupsDialog() {
        val s = Store.all(this).getOrNull(Store.active(this))
        if (s == null) { toast("Aucune liste active"); return }
        val cached = Cache.load(this, s)
        if (cached.isNullOrEmpty()) {
            toast("Ouvre d'abord Télévision ▸ Chaînes pour charger les groupes")
            return
        }
        val allGroups = cached.map { it.group }.distinct().sorted()
        val key = Config.srcKey(s)
        val before = Config.allowedGroups(this, key)
        val checked = BooleanArray(allGroups.size) { before.isEmpty() || before.contains(allGroups[it]) }

        dlg().setTitle("Groupes visibles (${allGroups.size})")
            .setMultiChoiceItems(allGroups.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("Enregistrer") { _, _ ->
                val selected = allGroups.indices.filter { checked[it] }.map { allGroups[it] }.toSet()
                Config.setAllowedGroups(this, key, selected)
                Config.setTvFilterMode(this, 2)
                toast("${selected.size} groupe(s) affiché(s)")
            }
            .setNeutralButton("Tout cocher") { _, _ ->
                Config.setAllowedGroups(this, key, emptySet())
                Config.setTvFilterMode(this, 0)
                toast("Tous les groupes réactivés")
            }
            .setNegativeButton("Annuler", null).show()
    }

    private fun keywordFilterDialog() {
        val et = EditText(this).apply {
            hint = "Ex: FR, Canal, Sport… (vide = désactiver)"
            setSingleLine()
            setText(Config.tvKeywordFilter(this))
            setText(Config.tvKeywordFilter(this@CustomizeActivity))
        dlg().setTitle("Filtrer les chaînes par mot-clé")
            .setView(LinearLayout(this).apply { setPadding(dp(24), dp(8), dp(24), 0); addView(et, -1, -2) })
            .setPositiveButton("Appliquer") { _, _ ->
                Config.setTvKeywordFilter(this, et.text.toString())
                toast("Filtre mot-clé enregistré")
            }
            .setNeutralButton("Effacer") { _, _ ->
                Config.setTvKeywordFilter(this, "")
                toast("Filtre effacé")
            }
            .setNegativeButton("Annuler", null).show()
    }

    private fun sortDialog() {
        val labels = arrayOf("Ordre de la liste (par défaut)", "Alphabétique (A → Z)", "Par numéro (mes numéros d'abord)")
        dlg().setTitle("Tri des chaînes")
            .setSingleChoiceItems(labels, Config.sortMode(this)) { d, i ->
                Config.setSortMode(this, i); toast("Tri enregistré"); d.dismiss()
            }.setNegativeButton("Fermer", null).show()
    }

    // ---------- Choix du fork Nuvio & Lien ----------
    private fun nuvioSettingsMenu() {
        val curPkg = Config.nuvioPackage(this).ifEmpty { "Auto" }
        dlg().setTitle("Configuration Nuvio")
            .setItems(arrayOf(
                "Choisir l'application / fork Nuvio ($curPkg)",
                "Format du lien profond Nuvio",
                "Tester l'ouverture (Matrix)"
            )) { _, w ->
                when (w) {
                    0 -> pickNuvioAppDialog()
                    1 -> nuvioFormatDialog()
                    2 -> Nuvio.open(this, "movie", "tt0133093", "603")?.let { toast(it) }
                }
            }.setNegativeButton("Fermer", null).show()
    }

    private fun pickNuvioAppDialog() {
        val pm = packageManager
        val seen = HashSet<String>()
        val allApps = (pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0) +
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0))
            .filter { it.activityInfo.packageName != packageName && seen.add(it.activityInfo.packageName) }
            .map { it.activityInfo.packageName to "${it.loadLabel(pm)} (${it.activityInfo.packageName})" }
            .sortedWith(compareByDescending<Pair<String, String>> {
                it.first.lowercase().contains("nuvio") || it.second.lowercase().contains("nuvio")
            }.thenBy { it.second.lowercase() })

        if (allApps.isEmpty()) {
            toast("Aucune application trouvée")
            return
        }

        val labels = arrayOf("Détection automatique") + allApps.map { it.second }.toTypedArray()
        val pkgs = listOf("") + allApps.map { it.first }
        val currentIdx = pkgs.indexOf(Config.nuvioPackage(this)).coerceAtLeast(0)

        dlg().setTitle("Quelle application Nuvio utiliser ?")
            .setSingleChoiceItems(labels, currentIdx) { d, i ->
                Config.setNuvioPackage(this, pkgs[i])
                toast(if (i == 0) "Détection auto activée" else "Sélectionné : ${allApps[i - 1].first}")
                d.dismiss()
            }.setNegativeButton("Annuler", null).show()
    }

    private fun nuvioFormatDialog() {
        val labels = arrayOf("Ouvrir seulement l'app Nuvio") + Nuvio.TEMPLATES
        var choice = Config.nuvioMode(this).coerceIn(0, labels.size - 1)
        dlg().setTitle("Format du lien Nuvio")
            .setSingleChoiceItems(labels, choice) { _, i -> choice = i }
            .setPositiveButton("Enregistrer") { _, _ -> Config.setNuvioMode(this, choice); toast("Enregistré") }
            .setNeutralButton("Tester (Matrix)") { _, _ ->
                Config.setNuvioMode(this, choice)
                Nuvio.open(this, "movie", "tt0133093", "603")?.let { toast(it) }
            }
            .setNegativeButton("Annuler", null).show()
    }

    // ---------- Clé API TMDB ----------
    private fun tmdbDialog() {
        val et = EditText(this).apply {
            hint = "Clé API TMDB v3"
            setSingleLine()
            setText(Config.tmdbKey(this@CustomizeActivity))
        }
        dlg().setTitle("Clé API TMDB")
            .setView(LinearLayout(this).apply { setPadding(dp(24), dp(8), dp(24), 0); addView(et, -1, -2) })
            .setPositiveButton("Enregistrer") { _, _ ->
                Config.setTmdbKey(this, et.text.toString())
                toast("Clé TMDB enregistrée")
            }
            .setNeutralButton("Par défaut") { _, _ ->
                Config.setTmdbKey(this, Config.TMDB_API_KEY)
                toast("Clé restaurée")
            }
            .setNegativeButton("Annuler", null).show()
    }
}
