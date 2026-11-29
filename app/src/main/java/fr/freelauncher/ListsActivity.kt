package fr.freelauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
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

class ListsActivity : Activity() {
    private lateinit var lv: ListView
    private var lists = mutableListOf<Source>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF15181D.toInt())
            setPadding(dp(60), dp(30), dp(60), dp(20))
        }
        root.addView(TextView(this).apply {
            text = "Mes listes"; textSize = 32f; setTextColor(Color.WHITE)
        })
        root.addView(TextView(this).apply {
            text = "OK : utiliser la liste  •  Appui long : supprimer"
            textSize = 14f; setTextColor(0xFF8A9099.toInt())
            setPadding(0, dp(4), 0, dp(12))
        })
        lv = ListView(this).apply {
            selector = ColorDrawable(0x88E30613.toInt())
            divider = null
            isItemsCanFocus = false
        }
        root.addView(lv, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        lv.setOnItemClickListener { _, _, pos, _ ->
            when (pos) {
                0 -> addM3u()
                1 -> addXtream()
                else -> {
                    Store.setActive(this, pos - 2)
                    startActivity(Intent(this, TvActivity::class.java))
                    finish()
                }
            }
        }
        lv.setOnItemLongClickListener { _, _, pos, _ ->
            if (pos >= 2) confirmDelete(pos - 2)
            true
        }
        refresh()
    }

    private fun refresh() {
        lists = Store.all(this)
        val act = Store.active(this)
        val items = listOf("＋  Ajouter une liste M3U (URL)", "＋  Ajouter un compte Xtream") +
            lists.mapIndexed { i, s ->
                (if (i == act) "●  " else "○  ") + s.name + "   (" + (if (s.type == "xtream") "Xtream" else "M3U") + ")"
            }
        lv.adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(Color.WHITE); v.textSize = 20f
                v.setPadding(dp(16), dp(14), dp(16), dp(14))
                return v
            }
        }
    }

    private fun field(hint: String, pwd: Boolean = false) = EditText(this).apply {
        this.hint = hint
        setSingleLine()
        inputType = InputType.TYPE_CLASS_TEXT or
            (if (pwd) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_VARIATION_URI)
    }

    private fun form(vararg f: EditText): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(24), dp(8), dp(24), 0)
        f.forEach { addView(it) }
    }

    private fun addM3u() {
        val n = field("Nom"); val u = field("URL de la liste (http://...m3u)")
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Liste M3U").setView(form(n, u))
            .setPositiveButton("Ajouter") { _, _ ->
                val url = u.text.toString().trim()
                if (url.isNotEmpty()) add(Source(n.text.toString().trim().ifEmpty { "Ma liste" }, "m3u", url))
            }.setNegativeButton("Annuler", null).show()
    }

    private fun addXtream() {
        val n = field("Nom"); val s = field("Serveur (http://host:port)")
        val u = field("Utilisateur"); val p = field("Mot de passe", true)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Compte Xtream").setView(form(n, s, u, p))
            .setPositiveButton("Ajouter") { _, _ ->
                var server = s.text.toString().trim().trimEnd('/')
                if (server.isNotEmpty() && !server.startsWith("http")) server = "http://$server"
                if (server.isNotEmpty() && u.text.isNotEmpty())
                    add(Source(n.text.toString().trim().ifEmpty { "Mon Xtream" }, "xtream", server,
                        u.text.toString().trim(), p.text.toString().trim()))
            }.setNegativeButton("Annuler", null).show()
    }

    private fun add(s: Source) {
        val l = Store.all(this); l += s
        Store.save(this, l)
        Store.setActive(this, l.size - 1)
        refresh()
        Toast.makeText(this, "Liste ajoutée", Toast.LENGTH_SHORT).show()
    }

    private fun confirmDelete(i: Int) {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Supprimer « ${lists[i].name} » ?")
            .setPositiveButton("Supprimer") { _, _ ->
                val l = Store.all(this); l.removeAt(i)
                Store.save(this, l)
                Store.setActive(this, 0)
                refresh()
            }.setNegativeButton("Annuler", null).show()
    }
}
