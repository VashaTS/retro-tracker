package pl.vashats.retrotracker.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import pl.vashats.retrotracker.audio.Radio
import pl.vashats.retrotracker.music.SongGenerator
import kotlin.math.sin

private fun View.dp(v: Float) = v * resources.displayMetrics.density

/** Oscilloscope of the mix plus one VU bar per tracker channel. */
class ScopeView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var palette: Palette = Palettes.all[0]
        set(value) { field = value; invalidate() }
    var typeface: Typeface? = null
    var animating = true
        set(value) { field = value; if (value) invalidate() }

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f }
    private val fill = Paint()
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val shown = FloatArray(16)
    private val copy = FloatArray(1024)
    private val labels = listOf("LD", "EC", "AR", "BS", "P1", "P2", "P3", "KK", "SN", "HH", "CR")

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, dp(132f).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val scopeH = h * 0.5f
        fill.color = 0x66000000
        canvas.drawRect(0f, 0f, w, h, fill)
        line.color = palette.dim; line.strokeWidth = 1f
        canvas.drawLine(0f, scopeH / 2, w, scopeH / 2, line)
        // waveform, triggered on a rising zero crossing so it stands still
        val start = Radio.scopeWrite
        for (i in 0 until 1024) copy[i] = Radio.scope[(start + i) and 1023]
        var trig = 0
        for (i in 1 until 512) if (copy[i - 1] < 0 && copy[i] >= 0) { trig = i; break }
        path.reset()
        val n = 400
        for (i in 0 until n) {
            val v = copy[(trig + i).coerceAtMost(1023)]
            val x = i * w / (n - 1)
            val y = scopeH / 2 - v * scopeH * 0.9f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        line.color = palette.accent; line.strokeWidth = dp(1.5f)
        canvas.drawPath(path, line)
        // VU bars
        val count = SongGenerator.CHANNEL_NAMES.size
        val top = scopeH + dp(6f)
        val labelH = dp(14f)
        val barH = h - top - labelH - dp(2f)
        val gap = dp(4f)
        val bw = (w - gap * (count + 1)) / count
        text.typeface = typeface; text.textSize = dp(13f); text.textAlign = Paint.Align.CENTER
        for (c in 0 until count) {
            val target = (Radio.levels[c] * if (c >= 7) 1.4f else 3f).coerceIn(0f, 1f)
            shown[c] = if (target > shown[c]) target else shown[c] * 0.86f
            val x = gap + c * (bw + gap)
            val segs = 10
            val segH = barH / segs
            for (sgm in 0 until segs) {
                val on = shown[c] * segs > sgm
                fill.color = when {
                    !on -> 0x33FFFFFF
                    sgm >= 8 -> palette.accent2
                    else -> palette.accent
                }
                val y = top + barH - (sgm + 1) * segH
                canvas.drawRect(x, y + 1, x + bw, y + segH - 1, fill)
            }
            text.color = palette.dim
            canvas.drawText(labels[c], x + bw / 2, h - dp(3f), text)
        }
        // ~30 fps is plenty for the retro look and kind to the battery; idle when nothing plays
        if (animating && isShown) postInvalidateDelayed(if (Radio.playing) 33L else 250L)
    }
}

/** The big title, with a colour bar sweeping through the letters. */
class LogoView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var palette: Palette = Palettes.all[0]
        set(value) { field = value; invalidate() }
    var typeface: Typeface? = null
        set(value) { field = value; paint.typeface = value; shadow.typeface = value; requestLayout() }
    var animating = true
        set(value) { field = value; if (value) invalidate() }
    var text = "RETRO TRACKER"

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, dp(64f).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        var size = dp(56f)
        paint.textSize = size
        while (paint.measureText(text) > w * 0.94f && size > 10f) { size -= 2f; paint.textSize = size }
        shadow.textSize = size
        val t = SystemClock.uptimeMillis() / 1000f
        val shift = (t * w * 0.35f) % (w * 2)
        paint.shader = LinearGradient(
            shift - w, 0f, shift, 0f,
            intArrayOf(palette.accent, palette.accent2, 0xFFFFFFFF.toInt(), palette.accent2, palette.accent),
            null, Shader.TileMode.MIRROR,
        )
        shadow.color = 0xCC000000.toInt()
        val baseY = height * 0.78f
        // each letter bobs a little, like an old intro logo
        val total = paint.measureText(text)
        var x = (w - total) / 2
        for ((i, ch) in text.withIndex()) {
            val s = ch.toString()
            val cw = paint.measureText(s)
            val y = baseY + sin(t * 3 + i * 0.5f) * dp(2.5f)
            canvas.drawText(s, x + cw / 2 + dp(3f), y + dp(3f), shadow)
            canvas.drawText(s, x + cw / 2, y, paint)
            x += cw
        }
        if (animating && isShown) postInvalidateDelayed(33L)
    }
}

/** A sine-wave text scroller along the bottom of the window. */
class ScrollerView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var palette: Palette = Palettes.all[0]
        set(value) { field = value; invalidate() }
    var typeface: Typeface? = null
        set(value) { field = value; paint.typeface = value }
    var animating = true
        set(value) { field = value; if (value) invalidate() }
    var message = ""

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var offset = 0f
    private var last = 0L
    private var charW = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), dp(44f).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        paint.textSize = dp(26f)
        if (charW == 0f) charW = paint.measureText("M")
        val now = SystemClock.uptimeMillis()
        if (last != 0L) offset += (now - last) * dp(0.07f)
        last = now
        val text = "$message          "
        val totalW = text.length * charW
        if (totalW <= 0f) return
        offset %= totalW
        val t = now / 1000f
        var i = 0
        val first = (offset / charW).toInt()
        val visible = (width / charW).toInt() + 2
        while (i < visible) {
            val idx = (first + i) % text.length
            val x = i * charW - (offset % charW)
            val y = height * 0.62f + sin(t * 4f + (first + i) * 0.45f) * dp(6f)
            val hueMix = (sin(t * 2 + (first + i) * 0.3f) + 1) / 2
            paint.color = if (hueMix > 0.5f) palette.accent2 else palette.accent
            canvas.drawText(text[idx].toString(), x, y, paint)
            i++
        }
        if (animating && isShown) postInvalidateDelayed(33L)
    }
}
