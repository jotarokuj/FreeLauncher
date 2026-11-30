package fr.freelauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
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
            "Tri des chaînes et numéros",
            "Lien Nuvio (films et séries)",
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
                3 -> sortDialog()
                4 -> nuvioDialog()
                5 -> dlg().setTitle("Tout réinitialiser ?")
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

    // ---------- Tri / numéros des chaînes ----------
    private fun sortDialog() {
        val labels = arrayOf("Ordre de la liste (par défaut)", "Alphabétique (A → Z)", "Par numéro (mes numéros d'abord)")
        dlg().setTitle("Tri des chaînes")
            .setSingleChoiceItems(labels, Config.sortMode(this)) { d, i ->
                Config.setSortMode(this, i); toast("Tri enregistré"); d.dismiss()
            }
            .setNeutralButton("Effacer les numéros") { _, _ ->
                val s = Store.all(this).getOrNull(Store.active(this))
                if (s != null) { Config.saveNums(this, Config.srcKey(s), HashMap()); toast("Numéros effacés") }
            }
            .setNegativeButton("Fermer", null).show()
    }

    // ---------- Lien Nuvio ----------
    private fun nuvioDialog() {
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
}
