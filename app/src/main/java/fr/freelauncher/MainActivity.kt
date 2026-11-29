package fr.freelauncher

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
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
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
        if (cat.id == "apps") return listOf(
            Item("Films et séries (M3U)") { startActivity(Intent(this, CatalogActivity::class.java)) }
        ) + apps()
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
            listOf(Item("Navigateur") { launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.free.fr"))) })
        },
        Cat("apps", "Applications", R.drawable.ic_apps) { emptyList() },
        Cat("photos", "Photos", R.drawable.ic_photos) {
            listOf(Item("Galerie") { launch(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)) })
        },
        Cat("tv", "Télévision", R.drawable.ic_tv) {
            listOf(
                Item("Chaînes") { startActivity(Intent(this, TvActivity::class.java)) },
                Item("Mes listes") { startActivity(Intent(this, ListsActivity::class.java)) },
                Item("Numéros des chaînes") { startActivity(Intent(this, CustomizeActivity::class.java).putExtra("open_numbers", true)) },
                Item("Entrées HDMI") { launch(Intent("android.media.tv.action.SETTINGS")) }
            )
        },
        Cat("videos", "Vidéos", R.drawable.ic_videos) {
            listOf(Item("Mes vidéos") { launch(Intent(Intent.ACTION_VIEW).setType("video/*")) })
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
            if (bmp != null) icons[i].setImageBitmap(bmp) else icons[i].setImageResource(cat.icon)
        }
        val bg = Config.bgFile(this)
        val bmp = if (bg.exists()) BitmapFactory.decodeFile(bg.path) else null
        if (bmp != null) { skyBg.setImageBitmap(bmp); skyBg.visibility = View.VISIBLE }
        else skyBg.visibility = View.GONE
    }

    // ---------- Interface ----------
    private fun grad(vararg c: Int) = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, c)

    private fun buildUi(): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val sky = FrameLayout(this).apply {
            background = grad(0xFF0A3A6B.toInt(), 0xFF2D8FDB.toInt(), 0xFF9AD3FA.toInt())
        }
        root.addView(sky, LinearLayout.LayoutParams(-1, 0, 0.62f))

        skyBg = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; visibility = View.GONE }
        sky.addView(skyBg, FrameLayout.LayoutParams(-1, -1))

        sky.addView(TextView(this).apply {
            text = "free"
            textSize = 64f
            setTextColor(Color.WHITE)
            setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC), Typeface.BOLD_ITALIC)
            alpha = 0.9f
        }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(30) })

        sky.addView(View(this).apply { background = grad(0xFFFFFFFF.toInt(), 0xFFB8D6EC.toInt()) },
            FrameLayout.LayoutParams(-1, dp(46), Gravity.BOTTOM))

        iconRow = FrameLayout(this)
        sky.addView(iconRow, FrameLayout.LayoutParams(-1, dp(190), Gravity.BOTTOM).apply { bottomMargin = dp(14) })
        icons = cats.map { c ->
            ImageView(this).apply {
                setImageResource(c.icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(8), dp(8), dp(8), dp(8))
                pivotX = dp(48).toFloat()
                pivotY = dp(96).toFloat()
            }.also {
                iconRow.addView(it, FrameLayout.LayoutParams(dp(96), dp(96), Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM))
            }
        }

        val panel = FrameLayout(this).apply { setBackgroundColor(0xFF15181D.toInt()) }
        root.addView(panel, LinearLayout.LayoutParams(-1, 0, 0.38f))

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        panel.addView(col, FrameLayout.LayoutParams(-1, -1))
        title = TextView(this).apply {
            textSize = 34f; setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
        }
        col.addView(title, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) })
        menu = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(menu, LinearLayout.LayoutParams(dp(340), -2).apply { topMargin = dp(6) })
        dots = LinearLayout(this).apply { gravity = Gravity.CENTER }
        panel.addView(dots, FrameLayout.LayoutParams(-1, dp(16), Gravity.BOTTOM).apply { bottomMargin = dp(8) })

        panel.addView(TextClock(this).apply {
            format12Hour = "EEEE\ndd/MM/yyyy"; format24Hour = "EEEE\ndd/MM/yyyy"
            textSize = 24f; setTextColor(0xFF5A6068.toInt()); setTypeface(null, Typeface.BOLD)
        }, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = dp(48) })
        panel.addView(TextClock(this).apply {
            format12Hour = "HH:mm:ss"; format24Hour = "HH:mm:ss"
            textSize = 40f; setTextColor(0xFF5A6068.toInt()); setTypeface(null, Typeface.BOLD)
        }, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = dp(48) })

        return root
    }

    private fun refresh(animate: Boolean) {
        val step = dp(120)
        icons.forEachIndexed { i, v ->
            val d = i - sel
            val s = if (d == 0) 2.0f else 0.9f
            val tx = d * step + if (d > 0) dp(50) else if (d < 0) -dp(50) else 0
            val a = if (d == 0) 1f else 0.85f
            if (animate) v.animate().translationX(tx.toFloat()).scaleX(s).scaleY(s).alpha(a).setDuration(180).start()
            else { v.translationX = tx.toFloat(); v.scaleX = s; v.scaleY = s; v.alpha = a }
        }
        title.text = cats[sel].title
        renderMenu()
        dots.removeAllViews()
        cats.indices.forEach { i ->
            dots.addView(View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (i == sel) 0xFFE30613.toInt() else 0xFF8A9099.toInt())
                }
            }, LinearLayout.LayoutParams(dp(7), dp(7)).apply { marginStart = dp(5); marginEnd = dp(5) })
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
                textSize = 18f
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(dp(12), dp(4), dp(12), dp(4))
                if (on) {
                    setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD)
                    background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf(0xFFFF3B3B.toInt(), 0xFFB00010.toInt())).apply { cornerRadius = dp(8).toFloat() }
                } else setTextColor(0xFFE8E8E8.toInt())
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        sel = 0; sub = 0; refresh(true)
    }
}
