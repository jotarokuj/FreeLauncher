package fr.freelauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView

class TvActivity : Activity() {

    private lateinit var player: ExoPlayer
    private lateinit var playerView: PlayerView
    private lateinit var sky: FrameLayout
    private lateinit var panel: FrameLayout
    private lateinit var title: TextView
    private lateinit var menu: LinearLayout
    private lateinit var footer: TextView
    private lateinit var status: TextView
    private lateinit var info: TextView

    private var all: List<Channel> = emptyList()
    private var groups: Map<String, List<Channel>> = emptyMap()
    private var names: List<String> = emptyList()
    private var nums: MutableMap<String, Int> = HashMap()
    private var byNumber: Map<Int, Channel> = HashMap()
    private var g = 0
    private var c = 0
    private var full = false
    private var playingUrl: String? = null
    private var src: Source? = null
    private var typed = ""

    private val hideInfo = Runnable { info.visibility = View.GONE }
    private val commit = Runnable { commitNumber() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun cur(): List<Channel> = groups[names.getOrNull(g)] ?: emptyList()
    private fun label(ch: Channel) = (nums[ch.url]?.let { "$it  " } ?: "") + ch.name

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val http = DefaultHttpDataSource.Factory()
            .setUserAgent("VLC/3.0.18 LibVLC/3.0.18")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000).setReadTimeoutMs(15000)
        player = ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build()
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_BUFFERING -> { status.text = "Chargement…"; status.visibility = View.VISIBLE }
                    Player.STATE_READY -> status.visibility = View.GONE
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                status.text = "Flux indisponible"; status.visibility = View.VISIBLE
            }
        })

        setContentView(buildUi())
        val srcs = Store.all(this)
        if (srcs.isEmpty()) {
            startActivity(Intent(this, ListsActivity::class.java)); finish(); return
        }
        val s = srcs[Store.active(this).coerceIn(0, srcs.size - 1)]
        src = s
        nums = Config.nums(this, Config.srcKey(s))
        loadChannels(s, intent.getBooleanExtra("refresh", false))
    }

    override fun onResume() {
        super.onResume()
        if (all.isNotEmpty()) rebuild()
    }

    // ---------- Chargement ----------
    private fun showList(list: List<Channel>) {
        runOnUiThread { all = list; rebuild() }
    }

    private fun loadChannels(s: Source, force: Boolean) {
        status.text = "Chargement de « ${s.name} »…"
        status.visibility = View.VISIBLE
        Thread {
            var cached: List<Channel>? = null
            try {
                val cc = if (force) null else Cache.load(this, s)
                cached = cc
                if (cc != null) showList(cc)
                val stale = Cache.ageMs(this, s) > 24L * 3600 * 1000
                if (cc == null || stale) {
                    val fresh = Loader.load(s) { n ->
                        if (cc == null) runOnUiThread { status.text = "Chargement… $n chaînes" }
                    }
                    Cache.save(this, s, fresh)
                    if (cc == null) showList(fresh)
                }
            } catch (t: Throwable) {
                if (cached == null) runOnUiThread {
                    status.text = if (t is OutOfMemoryError) "Mémoire insuffisante : liste trop grande"
                    else "Erreur de chargement : " + (t.message ?: t.javaClass.simpleName)
                }
            }
        }.start()
    }

    // ---------- Filtrage, Groupes, Tri, Numéros ----------
    private fun applyFilter(raw: List<Channel>): List<Channel> {
        val fMode = Config.tvFilterMode(this)
        val kw = Config.tvKeywordFilter(this).lowercase()
        val s = src
        val allowed = if (s != null) Config.allowedGroups(this, Config.srcKey(s)) else emptySet()

        return raw.filter { ch ->
            val passMode = when (fMode) {
                1 -> nums.containsKey(ch.url) // Uniquement mes chaînes numérotées
                2 -> allowed.isEmpty() || allowed.contains(ch.group) // Groupes sélectionnés uniquement
                3 -> { // Masquer XXX / Adultes / VOD / 24/7 encombrants
                    val gLow = ch.group.lowercase()
                    val nLow = ch.name.lowercase()
                    !gLow.contains("xxx") && !gLow.contains("adult") && !gLow.contains("18+") &&
                        !gLow.contains("vod") && !nLow.contains("xxx") && !nLow.contains("adult")
                }
                else -> true
            }
            val passKw = if (kw.isEmpty()) true else {
                ch.name.lowercase().contains(kw) || ch.group.lowercase().contains(kw)
            }
            passMode && passKw
        }
    }

    private fun rebuild() {
        val prevName = names.getOrNull(g)
        val prevUrl = cur().getOrNull(c)?.url
        val mode = Config.sortMode(this)
        val filteredAll = applyFilter(all)

        fun sorted(l: List<Channel>): List<Channel> = when (mode) {
            1 -> l.sortedBy { it.name.lowercase() }
            2 -> l.sortedBy { nums[it.url] ?: Int.MAX_VALUE }
            else -> l
        }
        val numbered = filteredAll.filter { nums.containsKey(it.url) }.sortedBy { nums[it.url] ?: 0 }
        val grouped = LinkedHashMap<String, List<Channel>>()
        if (numbered.isNotEmpty()) grouped["★ Mes chaînes"] = numbered
        if (filteredAll.map { it.group }.distinct().size > 1) grouped["Toutes les chaînes"] = sorted(filteredAll)
        for ((k, v) in filteredAll.groupBy { it.group }) grouped[k] = sorted(v)
        groups = grouped
        names = grouped.keys.toList()
        val bn = HashMap<Int, Channel>()
        numbered.forEach { ch -> nums[ch.url]?.let { bn[it] = ch } }
        byNumber = bn

        g = 0; c = 0
        if (prevName != null) {
            val gi = names.indexOf(prevName)
            if (gi >= 0) {
                g = gi
                val ci = cur().indexOfFirst { it.url == prevUrl }
                c = if (ci >= 0) ci else 0
            }
        }
        status.text = when {
            all.isEmpty() -> "Liste vide"
            filteredAll.isEmpty() -> "Aucune chaîne avec ce filtre (Réglages ▸ Personnaliser)"
            else -> "Choisis une chaîne (OK)"
        }
        render()
    }

    private fun saveNums() {
        src?.let { Config.saveNums(this, Config.srcKey(it), nums) }
        rebuild()
    }

    private fun askNumber() {
        val ch = cur().getOrNull(c) ?: return
        val et = EditText(this).apply {
            setSingleLine(); inputType = InputType.TYPE_CLASS_NUMBER
            hint = "Numéro (vide = retirer)"
            nums[ch.url]?.let { setText(it.toString()) }
        }
        val box = LinearLayout(this).apply { setPadding(dp(24), dp(8), dp(24), 0); addView(et, -1, -2) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(ch.name).setView(box)
            .setPositiveButton("OK") { _, _ ->
                val n = et.text.toString().trim().toIntOrNull()
                if (n == null) nums.remove(ch.url)
                else {
                    nums.entries.removeAll { it.value == n && it.key != ch.url }
                    nums[ch.url] = n
                }
                saveNums()
            }
            .setNeutralButton("Numéroter ce groupe") { _, _ ->
                val start = et.text.toString().trim().toIntOrNull() ?: 1
                cur().forEachIndexed { i, x -> nums[x.url] = start + i }
                saveNums()
            }
            .setNegativeButton("Annuler", null).show()
    }

    private fun onDigit(d: Int) {
        typed = (typed + d).takeLast(4)
        info.text = typed; info.visibility = View.VISIBLE
        info.removeCallbacks(hideInfo); info.removeCallbacks(commit)
        info.postDelayed(commit, 1500)
    }

    private fun commitNumber() {
        val n = typed.toIntOrNull()
        typed = ""
        val ch = n?.let { byNumber[it] }
        if (ch == null) {
            info.text = "Aucune chaîne n° ${n ?: ""}"; info.visibility = View.VISIBLE
            info.removeCallbacks(hideInfo); info.postDelayed(hideInfo, 1500)
            return
        }
        val gi = names.indexOf("★ Mes chaînes")
        if (gi >= 0) { g = gi; c = cur().indexOf(ch).coerceAtLeast(0) }
        play(ch)
    }

    // ---------- Interface ----------
    private fun buildUi(): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        sky = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        root.addView(sky, LinearLayout.LayoutParams(-1, 0, 0.62f))
        playerView = PlayerView(this).apply { useController = false }
        playerView.player = player
        sky.addView(playerView, FrameLayout.LayoutParams(-1, -1))
        status = TextView(this).apply {
            textSize = 20f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setShadowLayer(6f, 0f, 0f, Color.BLACK)
            setPadding(dp(30), 0, dp(30), 0)
        }
        sky.addView(status, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        info = TextView(this).apply {
            textSize = 24f; setTextColor(Color.WHITE); visibility = View.GONE; typeface = Ui.medium
            setBackgroundColor(0xAA000000.toInt()); setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        sky.addView(info, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply {
            marginStart = dp(30); topMargin = dp(24)
        })

        panel = FrameLayout(this).apply { background = Ui.panelBg() }
        root.addView(panel, LinearLayout.LayoutParams(-1, 0, 0.38f))
        panel.addView(View(this).apply { setBackgroundColor(0x33FFFFFF) }, FrameLayout.LayoutParams(-1, dp(1), Gravity.TOP))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        panel.addView(col, FrameLayout.LayoutParams(-1, -1))
        title = TextView(this).apply {
            textSize = 30f; setTextColor(Color.WHITE); typeface = Ui.medium
            gravity = Gravity.CENTER; maxLines = 1
        }
        col.addView(title, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) })
        menu = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(menu, LinearLayout.LayoutParams(dp(460), -2).apply { topMargin = dp(4) })
        footer = TextView(this).apply { textSize = 12f; setTextColor(0xFF8A9099.toInt()); gravity = Gravity.CENTER }
        panel.addView(footer, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dp(6) })
        panel.addView(DateBlock(this, 22f, 14f),
            FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = dp(40) })
        panel.addView(TimeBlock(this, 36f, 18f),
            FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = dp(40) })
        return root
    }

    private fun render() {
        title.text = if (names.isEmpty()) "Télévision" else "‹  ${names[g]}  ›"
        menu.removeAllViews()
        val items = cur()
        if (items.isEmpty()) {
            footer.text = "Aucune chaîne affichée  •  MENU : actualiser"
            return
        }
        c = c.coerceIn(0, items.size - 1)
        val start = (c - 1).coerceIn(0, maxOf(0, items.size - 4))
        for (i in start until minOf(items.size, start + 4)) {
            val on = i == c
            val playing = items[i].url == playingUrl
            menu.addView(TextView(this).apply {
                text = (if (playing) "▶  " else "") + label(items[i])
                gravity = Gravity.CENTER; maxLines = 1
                setPadding(dp(12), dp(4), dp(12), dp(4))
                if (on) {
                    textSize = 19f
                    setTextColor(Color.WHITE); setTypeface(Ui.medium, android.graphics.Typeface.BOLD)
                    background = Ui.pill(dp(10).toFloat(), dp(1))
                } else {
                    textSize = 16f; typeface = Ui.medium
                    setTextColor(0xFFE8EAEE.toInt()); alpha = 0.82f
                }
            }, ViewGroup.LayoutParams(-1, -2))
        }
        footer.text = "Groupe ${g + 1}/${names.size}  •  ${c + 1}/${items.size}  •  OK long : n°  •  MENU : actualiser"
    }

    private fun play(ch: Channel) {
        playingUrl = ch.url
        status.text = "Chargement…"; status.visibility = View.VISIBLE
        player.setMediaItem(MediaItem.fromUri(ch.url))
        player.prepare(); player.playWhenReady = true
        info.text = label(ch); info.visibility = View.VISIBLE
        info.removeCallbacks(hideInfo); info.postDelayed(hideInfo, 3000)
        render()
    }

    private fun setFull(f: Boolean) {
        full = f
        panel.visibility = if (f) View.GONE else View.VISIBLE
        sky.layoutParams = LinearLayout.LayoutParams(-1, 0, if (f) 1f else 0.62f)
        if (f) { info.visibility = View.VISIBLE; info.removeCallbacks(hideInfo); info.postDelayed(hideInfo, 3000) }
    }

    private fun zap(d: Int) {
        val items = cur(); if (items.isEmpty()) return
        c = (c + d + items.size) % items.size
        play(items[c])
    }

    private fun onOk() {
        if (typed.isNotEmpty()) { info.removeCallbacks(commit); commitNumber(); return }
        val ch = cur().getOrNull(c) ?: return
        if (full) setFull(false)
        else if (ch.url == playingUrl) setFull(true)
        else play(ch)
    }

    // ---------- Télécommande ----------
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val digit = when (keyCode) {
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> keyCode - KeyEvent.KEYCODE_0
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> keyCode - KeyEvent.KEYCODE_NUMPAD_0
            else -> -1
        }
        if (digit >= 0) { onDigit(digit); return true }
        val items = cur()
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (!full && g > 0) { g--; c = 0; render() }
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (!full && g < names.size - 1) { g++; c = 0; render() }
            KeyEvent.KEYCODE_DPAD_UP -> if (full) zap(-1) else if (c > 0) { c--; render() }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (full) zap(1) else if (c < items.size - 1) { c++; render() }
            KeyEvent.KEYCODE_CHANNEL_UP -> zap(1)
            KeyEvent.KEYCODE_CHANNEL_DOWN -> zap(-1)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { if (event.repeatCount == 0) event.startTracking() }
            KeyEvent.KEYCODE_MENU -> src?.let { loadChannels(it, true) }
            KeyEvent.KEYCODE_BACK -> if (full) setFull(false) else finish()
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) &&
            event.isTracking && !event.isCanceled) {
            onOk(); return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            if (!full) askNumber()
            return true
        }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun onStop() { super.onStop(); player.pause() }
    override fun onDestroy() { super.onDestroy(); player.release() }
}
