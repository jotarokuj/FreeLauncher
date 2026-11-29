package fr.freelauncher

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextClock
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

    private lateinit var numBadge: TextView
    private var groups: Map<String, List<Channel>> = emptyMap()
    private var names: List<String> = emptyList()
    private var g = 0
    private var c = 0
    private var full = false
    private var playingUrl: String? = null
    private var digitBuf = StringBuilder()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun cur(): List<Channel> = groups[names.getOrNull(g)] ?: emptyList()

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
        loadChannels(s, intent.getBooleanExtra("refresh", false))
    }

    private var src: Source? = null

    private fun showList(list: List<Channel>) {
        val grouped = LinkedHashMap<String, List<Channel>>()
        if (list.map { it.group }.distinct().size > 1) grouped["Toutes les chaînes"] = list
        grouped.putAll(list.groupBy { it.group })
        runOnUiThread {
            groups = grouped; names = grouped.keys.toList(); g = 0; c = 0
            status.text = if (list.isEmpty()) "Liste vide" else "Choisis une chaîne (OK)"
            render()
        }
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
            textSize = 22f; setTextColor(Color.WHITE); visibility = View.GONE
            setBackgroundColor(0xAA000000.toInt()); setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        sky.addView(info, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply {
            marginStart = dp(30); topMargin = dp(24)
        })
        numBadge = TextView(this).apply {
            textSize = 34f; setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD)
            visibility = View.GONE
            background = GradientDrawable().apply {
                setColor(0xCC15181D.toInt())
                cornerRadius = dp(10).toFloat()
                setStroke(dp(2), 0xFFE30613.toInt())
            }
            setPadding(dp(22), dp(10), dp(22), dp(10))
        }
        sky.addView(numBadge, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
            marginEnd = dp(36); topMargin = dp(24)
        })

        panel = FrameLayout(this).apply { setBackgroundColor(0xFF15181D.toInt()) }
        root.addView(panel, LinearLayout.LayoutParams(-1, 0, 0.38f))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        panel.addView(col, FrameLayout.LayoutParams(-1, -1))
        title = TextView(this).apply {
            textSize = 30f; setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER; maxLines = 1
        }
        col.addView(title, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) })
        menu = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(menu, LinearLayout.LayoutParams(dp(420), -2).apply { topMargin = dp(4) })
        footer = TextView(this).apply { textSize = 12f; setTextColor(0xFF8A9099.toInt()); gravity = Gravity.CENTER }
        panel.addView(footer, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dp(6) })
        panel.addView(TextClock(this).apply {
            format12Hour = "EEEE\ndd/MM/yyyy"; format24Hour = "EEEE\ndd/MM/yyyy"
            textSize = 20f; setTextColor(0xFF5A6068.toInt()); setTypeface(null, Typeface.BOLD)
        }, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = dp(40) })
        panel.addView(TextClock(this).apply {
            format12Hour = "HH:mm:ss"; format24Hour = "HH:mm:ss"
            textSize = 34f; setTextColor(0xFF5A6068.toInt()); setTypeface(null, Typeface.BOLD)
        }, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = dp(40) })
        return root
    }

    private fun render() {
        title.text = if (names.isEmpty()) "Télévision" else "‹  ${names[g]}  ›"
        menu.removeAllViews()
        val items = cur()
        if (items.isEmpty()) return
        c = c.coerceIn(0, items.size - 1)
        val start = (c - 1).coerceIn(0, maxOf(0, items.size - 4))
        for (i in start until minOf(items.size, start + 4)) {
            val on = i == c
            val playing = items[i].url == playingUrl
            val assignedNum = Config.numberForChannel(this, items[i].name)
            val prefix = (if (playing) "▶  " else "") + (if (assignedNum != null) "$assignedNum. " else "")
            menu.addView(TextView(this).apply {
                text = prefix + items[i].name
                textSize = 18f; gravity = Gravity.CENTER; maxLines = 1
                setPadding(dp(12), dp(4), dp(12), dp(4))
                if (on) {
                    setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD)
                    background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf(0xFFFF3B3B.toInt(), 0xFFB00010.toInt())).apply { cornerRadius = dp(8).toFloat() }
                } else setTextColor(0xFFE8E8E8.toInt())
            }, ViewGroup.LayoutParams(-1, -2))
        }
        footer.text = "Groupe ${g + 1}/${names.size}  •  chaîne ${c + 1}/${items.size}  •  MENU : actualiser"
    }

    private fun play(ch: Channel) {
        playingUrl = ch.url
        status.text = "Chargement…"; status.visibility = View.VISIBLE
        player.setMediaItem(MediaItem.fromUri(ch.url))
        player.prepare(); player.playWhenReady = true
        val n = Config.numberForChannel(this, ch.name)
        info.text = (if (n != null) "$n - " else "") + ch.name
        info.visibility = View.VISIBLE
        info.removeCallbacks(hideInfo); info.postDelayed(hideInfo, 3000)
        render()
    }

    private val hideInfo = Runnable { info.visibility = View.GONE }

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


    private val commitDigits = Runnable {
        val targetNum = digitBuf.toString().toIntOrNull()
        digitBuf.clear()
        numBadge.visibility = View.GONE
        if (targetNum != null) zapToNumber(targetNum)
    }

    private fun onDigit(d: Int) {
        if (digitBuf.length >= 4) digitBuf.clear()
        digitBuf.append(d)
        numBadge.text = digitBuf.toString()
        numBadge.visibility = View.VISIBLE
        numBadge.removeCallbacks(commitDigits)
        numBadge.postDelayed(commitDigits, 1400)
    }

    private fun zapToNumber(num: Int) {
        val targetName = Config.channelNumbers(this)[num]
        val allChannels = groups["Toutes les chaînes"] ?: cur()
        if (allChannels.isEmpty()) return

        var matchIdx = -1
        if (targetName != null) {
            matchIdx = allChannels.indexOfFirst { it.name.equals(targetName, ignoreCase = true) }
            if (matchIdx < 0) {
                matchIdx = allChannels.indexOfFirst { it.name.contains(targetName, ignoreCase = true) }
            }
        }
        // Fallback: if no custom mapping or not found, use 1-based index in current list
        if (matchIdx < 0 && num in 1..allChannels.size) {
            matchIdx = num - 1
        }

        if (matchIdx >= 0) {
            val allGroupIdx = names.indexOf("Toutes les chaînes")
            if (allGroupIdx >= 0) g = allGroupIdx
            c = matchIdx
            play(allChannels[matchIdx])
        } else {
            info.text = "Chaîne $num introuvable"
            info.visibility = View.VISIBLE
            info.removeCallbacks(hideInfo)
            info.postDelayed(hideInfo, 2500)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) {
            onDigit(keyCode - KeyEvent.KEYCODE_0)
            return true
        }
        if (keyCode in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9) {
            onDigit(keyCode - KeyEvent.KEYCODE_NUMPAD_0)
            return true
        }
        val items = cur()
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (!full && g > 0) { g--; c = 0; render() }
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (!full && g < names.size - 1) { g++; c = 0; render() }
            KeyEvent.KEYCODE_DPAD_UP -> if (full) zap(-1) else if (c > 0) { c--; render() }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (full) zap(1) else if (c < items.size - 1) { c++; render() }
            KeyEvent.KEYCODE_CHANNEL_UP -> zap(1)
            KeyEvent.KEYCODE_CHANNEL_DOWN -> zap(-1)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (digitBuf.isNotEmpty()) {
                    numBadge.removeCallbacks(commitDigits)
                    commitDigits.run()
                    return true
                }
                val ch = items.getOrNull(c) ?: return true
                if (full) setFull(false)
                else if (ch.url == playingUrl) setFull(true)
                else play(ch)
            }
            KeyEvent.KEYCODE_MENU -> src?.let { loadChannels(it, true) }
            KeyEvent.KEYCODE_BACK -> if (full) setFull(false) else finish()
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    override fun onStop() { super.onStop(); player.pause() }
    override fun onDestroy() { super.onDestroy(); player.release() }
}
