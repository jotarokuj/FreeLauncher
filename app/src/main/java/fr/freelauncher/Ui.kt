package fr.freelauncher

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

object Ui {
    const val GREY = 0xFF5E6672.toInt()
    const val GREY2 = 0xFF8E97A5.toInt()
    val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    fun pill(radius: Float, strokePx: Int): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFFFF4A4A.toInt(), 0xFFD0101F.toInt(), 0xFF9E0012.toInt())
        ).apply { cornerRadius = radius; setStroke(strokePx, 0x77FFFFFF) }

    fun panelBg() = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF1D222A.toInt(), 0xFF0C0E12.toInt())
    )

    // Icône perso : on lui ajoute le même reflet que les icônes d'origine (256x336, base à 240)
    fun withReflection(src: Bitmap): Bitmap {
        val w = 256; val h = 336; val base = 240
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val s = minOf(w.toFloat() / src.width, (base - 10f) / src.height)
        val dw = src.width * s; val dh = src.height * s
        val dst = RectF((w - dw) / 2f, base - dh, (w + dw) / 2f, base.toFloat())
        c.drawBitmap(src, null, dst, p)
        val layer = c.saveLayer(RectF(0f, base.toFloat(), w.toFloat(), h.toFloat()), null)
        c.save(); c.scale(1f, -1f, 0f, base.toFloat())
        c.drawBitmap(src, null, dst, p)
        c.restore()
        val mask = Paint().apply {
            shader = LinearGradient(0f, base.toFloat(), 0f, h.toFloat(), 0x66000000, 0x00000000, Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        c.drawRect(0f, base.toFloat(), w.toFloat(), h.toFloat(), mask)
        c.restoreToCount(layer)
        return out
    }
}

// Ciel bleu avec rayons de lumière qui respirent doucement
class RaysView(ctx: Context) : View(ctx) {
    private val bg = Paint()
    private val glow = Paint()
    private val ray = Paint(Paint.ANTI_ALIAS_FLAG)
    private val vig = Paint()
    private val path = Path()
    private var k = 1f
    private val angles = floatArrayOf(-48f, -36f, -26f, -16f, -7f, 4f, 13f, 24f, 35f, 47f)
    private val spans = floatArrayOf(3.5f, 5f, 3f, 6f, 4f, 3.2f, 5.5f, 3.5f, 5f, 3f)
    private val anim = ValueAnimator.ofFloat(0.7f, 1.2f).apply {
        duration = 7000
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener { k = it.animatedValue as Float; invalidate() }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val fw = w.toFloat(); val fh = h.toFloat()
        bg.shader = LinearGradient(0f, 0f, 0f, fh,
            intArrayOf(0xFF06295A.toInt(), 0xFF1568B9.toInt(), 0xFF3EA2EA.toInt(), 0xFFAADCFB.toInt()),
            floatArrayOf(0f, 0.45f, 0.8f, 1f), Shader.TileMode.CLAMP)
        glow.shader = RadialGradient(fw / 2f, fh * 0.12f, fw * 0.55f,
            intArrayOf(0x66BFE6FF, 0x00BFE6FF), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        ray.shader = LinearGradient(0f, 0f, 0f, fh * 0.95f, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        vig.shader = RadialGradient(fw / 2f, fh * 0.55f, max(fw, fh) * 0.75f,
            intArrayOf(0x00000000, 0x00000000, 0x66000000), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, h, bg)
        canvas.drawRect(0f, 0f, w, h, glow)
        ray.alpha = (200f * k).coerceIn(0f, 255f).toInt()
        val ax = w / 2f; val ay = -h * 0.18f; val len = h * 1.8f
        for (i in angles.indices) {
            val a1 = Math.toRadians((angles[i] - spans[i]).toDouble())
            val a2 = Math.toRadians((angles[i] + spans[i]).toDouble())
            path.reset()
            path.moveTo(ax, ay)
            path.lineTo(ax + len * sin(a1).toFloat(), ay + len * cos(a1).toFloat())
            path.lineTo(ax + len * sin(a2).toFloat(), ay + len * cos(a2).toFloat())
            path.close()
            canvas.drawPath(path, ray)
        }
        canvas.drawRect(0f, 0f, w, h, vig)
    }
}

// Date : "Mercredi" + "19/01/2011"
class DateBlock(ctx: Context, big: Float, small: Float) : LinearLayout(ctx) {
    private val day = TextView(ctx).apply { textSize = big; setTextColor(Ui.GREY); typeface = Ui.medium }
    private val date = TextView(ctx).apply { textSize = small; setTextColor(Ui.GREY); typeface = Ui.medium }
    private val fDay = SimpleDateFormat("EEEE", Locale.getDefault())
    private val fDate = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
    private val tick = object : Runnable {
        override fun run() { update(); postDelayed(this, 1000) }
    }
    init { orientation = VERTICAL; addView(day); addView(date) }
    private fun update() {
        val d = Date()
        day.text = fDay.format(d).replaceFirstChar { it.titlecase() }
        date.text = fDate.format(d)
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); post(tick) }
    override fun onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow() }
}

// Heure : "16:47" + secondes en petit
class TimeBlock(ctx: Context, big: Float, small: Float) : LinearLayout(ctx) {
    private val hm = TextView(ctx).apply { textSize = big; setTextColor(Ui.GREY); typeface = Ui.medium }
    private val ss = TextView(ctx).apply {
        textSize = small; setTextColor(Ui.GREY2); typeface = Ui.medium
        setPadding(Ui.dp(ctx, 4), Ui.dp(ctx, 6), 0, 0)
    }
    private val fHm = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val fSs = SimpleDateFormat("ss", Locale.getDefault())
    private val tick = object : Runnable {
        override fun run() { update(); postDelayed(this, 1000) }
    }
    init { orientation = HORIZONTAL; gravity = Gravity.TOP; addView(hm); addView(ss) }
    private fun update() {
        val d = Date()
        hm.text = fHm.format(d); ss.text = fSs.format(d)
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); post(tick) }
    override fun onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow() }
}
