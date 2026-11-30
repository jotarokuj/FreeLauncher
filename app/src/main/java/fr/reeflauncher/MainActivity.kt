package fr.reeflauncher

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private class Item(val label: String, val action: () -> Unit)
    private class Cat(val id: String, val title: String, val icon: Int, val fixed: () -> List<Item>)

    private lateinit var cats: List<Cat>
    private var sel = 0
    private var sub = 0
    private var appsCache: List<Item>? = null

    private lateinit var iconRow: FrameLayout
    private lateinit var icons: List<ImageView>
    private lateinit var skyBg: ImageView
    private lateinit var title: TextView
    private lateinit var menu: LinearLayout
    private lateinit var dots: LinearLayout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cats = buildCats()
        setContentView(buildUi())
        applyCustom()
        refresh(false)
    }

    override fun onResume() {
        super.onResume()
        if (::icons.isInitialized) {
            appsCache = null
            applyCustom()
            renderMenu()
        }
    }

    // ---------- Actions ----------
    private fun launchPkg(pkg: String) {
        val i = packageManager.getLeanbackLaunchIntentForPackage(pkg)
            ?: packageManager.getLaunchIntentForPackage(pkg)
        if (i != null) startActivity(i) else toast("Application non installée")
    }

    private fun launch(i: Intent) {
        try { startActivity(i) } catch (e: Exception) { toast("Indisponible sur cet appareil") }
    }

    private fun openWestern(mode: Int) =
        startActivity(Intent(this, WesternActivity::class.java).putExtra("mode", mode))

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun apps(): List<Item> {
        appsCache?.let { return it }
        var list = packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)
        if (list.isEmpty()) {
            list = packageManager.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        }
        val r = list.filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
            .map { ri -> Item(ri.loadLabel(packageManager).toString()) { launchPkg(ri.activityInfo.packageName) } }
        appsCache = r
        return r
    }

    private fun itemsOf(cat: Cat): List<Item> {
        if (cat.id == "apps") return apps()
        val mapped = Config.mapped(this, cat.id).mapNotNull { pkg ->
            try {
                val label = packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
                Item(label) { launchPkg(pkg) }
            } catch (e: Exception) { null }
        }
        val all = cat.fixed() + mapped
        return all.ifEmpty {
            listOf(Item("Aucune app (Réglages ▸ Personnaliser)") {
                startActivity(Intent(this, CustomizeActivity::class.java))
            })
        }
    }

    private fun buildCats() = listOf(
        Cat("web", "Web", R.drawable.ic_web) {
            listOf(Item("Navigateur") { launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com"))) })
        },
        Cat("apps", "Applications", R.drawable.ic_apps) { emptyList() },
        Cat("photos", "Photos", R.drawable.ic_photos) {
            listOf(Item("Galerie") { launch(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)) })
        },
        Cat("tv", "Télévision", R.drawable.ic_tv) {
            listOf(
                Item("Chaînes") { startActivity(Intent(this, TvActivity::class.java)) },
                Item("Mes listes") { startActivity(Intent(this, ListsActivity::class.java)) },
                Item("Entrées HDMI") { launch(Intent("android.media.tv.action.SETTINGS")) }
            )
        },
        Cat("videos", "Vidéos", R.drawable.ic_videos) {
            listOf(
                Item("Films (Nuvio)") { startActivity(Intent(this, CatalogActivity::class.java).putExtra("type", "movie")) },
                Item("Séries (Nuvio)") { startActivity(Intent(this, CatalogActivity::class.java).putExtra("type", "series")) },
                Item("Mes vidéos") { launch(Intent(Intent.ACTION_VIEW).setType("video/*")) }
            )
        },
        Cat("western", "Western", R.drawable.ic_western) {
            listOf(
                Item("Populaires") { openWestern(0) },
                Item("Mieux notés") { openWestern(1) },
                Item("Classiques (avant 1970)") { openWestern(3) },
                Item("Récents (2000+)") { openWestern(2) },
                Item("Rechercher un western") { startActivity(Intent(this, WesternActivity::class.java).putExtra("search", true)) }
            )
        },
        Cat("music", "Musiques", R.drawable.ic_music) { emptyList() },
        Cat("disc", "Disques", R.drawable.ic_disc) {
            listOf(
                Item("Fichiers") { launchPkg("com.android.documentsui") },
                Item("Stockage") { launch(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) }
            )
        },
        Cat("settings", "Réglages", R.drawable.ic_settings) {
            listOf(
                Item("Personnaliser") { startActivity(Intent(this, CustomizeActivity::class.java)) },
                Item("Paramètres") { launch(Intent(Settings.ACTION_SETTINGS)) },
                Item("Réseau") { launch(Intent(Settings.ACTION_WIFI_SETTINGS)) },
                Item("Affichage") { launch(Intent(Settings.ACTION_DISPLAY_SETTINGS)) },
                Item("Audio") { launch(Intent(Settings.ACTION_SOUND_SETTINGS)) }
            )
        }
    )

    // ---------- Personnalisation ----------
    private fun applyCustom() {
        cats.forEachIndexed { i, cat ->
            val f = Config.iconFile(this, cat.id)
            val bmp = if (f.exists()) BitmapFactory.decodeFile(f.path) else null
            if (bmp != null) icons[i].setImageBitmap(Ui.withReflection(bmp)) else icons[i].setImageResource(cat.icon)
        }
        val bg = Config.bgFile(this)
        val bmp = if (bg.exists()) BitmapFactory.decodeFile(bg.path) else null
        if (bmp != null) { skyBg.setImageBitmap(bmp); skyBg.visibility = View.VISIBLE }
        else skyBg.visibility = View.GONE
    }

    // ---------- Interface ----------
    private fun buildUi(): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val sky = FrameLayout(this)
        root.addView(sky, LinearLayout.LayoutParams(-1, 0, 0.62f))
        sky.addView(RaysView(this), FrameLayout.LayoutParams(-1, -1))

        skyBg = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; visibility = View.GONE }
        sky.addView(skyBg, FrameLayout.LayoutParams(-1, -1))

        sky.addView(TextView(this).apply {
            text = "reef"
            textSize = 62f
            setTextColor(Color.WHITE)
            setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC), Typeface.BOLD_ITALIC)
            setShadowLayer(18f, 0f, 4f, 0x66062A5C)
            alpha = 0.92f
        }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(26) })

        // sol brillant
        sky.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x55FFFFFF, 0xE8FFFFFF.toInt(), 0xFFCFE0EE.toInt()))
        }, FrameLayout.LayoutParams(-1, dp(64), Gravity.BOTTOM))

        iconRow = FrameLayout(this)
        sky.addView(iconRow, FrameLayout.LayoutParams(-1, dp(270), Gravity.BOTTOM).apply { bottomMargin = -dp(6) })
        icons = cats.map { c ->
            ImageView(this).apply {
                setImageResource(c.icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
                pivotX = dp(48).toFloat()
                pivotY = dp(90).toFloat()
            }.also {
                iconRow.addView(it, FrameLayout.LayoutParams(dp(96), dp(126), Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM))
            }
        }

        val panel = FrameLayout(this).apply { background = Ui.panelBg() }
        root.addView(panel, LinearLayout.LayoutParams(-1, 0, 0.38f))
        panel.addView(View(this).apply { setBackgroundColor(0x33FFFFFF) }, FrameLayout.LayoutParams(-1, dp(1), Gravity.TOP))

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        panel.addView(col, FrameLayout.LayoutParams(-1, -1))
        title = TextView(this).apply {
            textSize = 34f; setTextColor(Color.WHITE); typeface = Ui.medium; gravity = Gravity.CENTER
            setShadowLayer(8f, 0f, 2f, 0x99000000.toInt())
        }
        col.addView(title, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) })
        menu = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(menu, LinearLayout.LayoutParams(dp(380), -2).apply { topMargin = dp(6) })
        dots = LinearLayout(this).apply { gravity = Gravity.CENTER }
        panel.addView(dots, FrameLayout.LayoutParams(-1, dp(16), Gravity.BOTTOM).apply { bottomMargin = dp(8) })

        panel.addView(DateBlock(this, 28f, 18f),
            FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = dp(48) })
        panel.addView(TimeBlock(this, 46f, 22f),
            FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = dp(48) })

        return root
    }

    private fun refresh(animate: Boolean) {
        val step = dp(120)
        icons.forEachIndexed { i, v ->
            val d = i - sel
            val s = if (d == 0) 2.0f else 0.9f
            val tx = d * step + if (d > 0) dp(50) else if (d < 0) -dp(50) else 0
            val a = if (d == 0) 1f else 0.9f
            if (animate) v.animate().translationX(tx.toFloat()).scaleX(s).scaleY(s).alpha(a)
                .setDuration(240).setInterpolator(DecelerateInterpolator(1.5f)).start()
            else { v.translationX = tx.toFloat(); v.scaleX = s; v.scaleY = s; v.alpha = a }
        }
        title.text = cats[sel].title
        renderMenu()
        if (animate) {
            title.alpha = 0f; title.translationY = dp(6).toFloat()
            title.animate().alpha(1f).translationY(0f).setDuration(220).start()
            menu.alpha = 0f; menu.animate().alpha(1f).setDuration(220).start()
        }
        dots.removeAllViews()
        cats.indices.forEach { i ->
            val on = i == sel
            dots.addView(View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(4).toFloat()
                    setColor(if (on) 0xFFE30613.toInt() else 0xFF59606B.toInt())
                }
            }, LinearLayout.LayoutParams(dp(if (on) 18 else 7), dp(7)).apply { marginStart = dp(4); marginEnd = dp(4) })
        }
    }

    private fun renderMenu() {
        menu.removeAllViews()
        val items = itemsOf(cats[sel])
        if (items.isEmpty()) return
        sub = sub.coerceIn(0, items.size - 1)
        val visible = 4
        val start = (sub - 1).coerceIn(0, maxOf(0, items.size - visible))
        for (i in start until minOf(items.size, start + visible)) {
            val on = i == sub
            menu.addView(TextView(this).apply {
                text = items[i].label
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(dp(14), dp(5), dp(14), dp(5))
                if (on) {
                    textSize = 20f
                    setTextColor(Color.WHITE); setTypeface(Ui.medium, Typeface.BOLD)
                    background = Ui.pill(dp(12).toFloat(), dp(1))
                } else {
                    textSize = 17f
                    setTextColor(0xFFE8EAEE.toInt()); alpha = 0.82f; typeface = Ui.medium
                }
            }, ViewGroup.LayoutParams(-1, -2))
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (sel > 0) { sel--; sub = 0; refresh(true) }
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (sel < cats.size - 1) { sel++; sub = 0; refresh(true) }
            KeyEvent.KEYCODE_DPAD_UP -> if (sub > 0) { sub--; renderMenu() }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (sub < itemsOf(cats[sel]).size - 1) { sub++; renderMenu() }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER ->
                itemsOf(cats[sel]).getOrNull(sub)?.action?.invoke()
            KeyEvent.KEYCODE_BACK -> return true
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        sel = 0; sub = 0; refresh(true)
    }
}
