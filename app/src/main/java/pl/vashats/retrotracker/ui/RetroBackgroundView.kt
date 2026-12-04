package pl.vashats.retrotracker.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import pl.vashats.retrotracker.audio.Radio
import kotlin.math.atan2
import kotlin.math.sin
import kotlin.math.sqrt

/** Old-school demo effects rendered into a tiny bitmap and scaled up without filtering. */
class RetroBackgroundView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var backdrop: Backdrop = Backdrop.PLASMA
        set(value) { field = value; resetBuffers(); invalidate() }
    var palette: Palette = Palettes.all[0]
        set(value) { field = value; buildLut(); invalidate() }
    var animating = true
        set(value) { field = value; if (value) invalidate() }

    private val lowW = 112
    private var lowH = 200
    private var bitmap: Bitmap? = null
    private var pixels = IntArray(0)
    private var heat = IntArray(0)
    private val lut = IntArray(256)
    private val paint = Paint().apply { isFilterBitmap = false }
    private val dst = Rect()
    private var lastFrame = 0L
    private var time = 0.0
    private val sinTab = FloatArray(1024) { sin(it * Math.PI * 2 / 1024).toFloat() }
    private var dist = IntArray(0)
    private var angle = IntArray(0)
    private var seed = 0x2545F491
    private val stars = Array(140) { floatArrayOf(0f, 0f, 0f) }
    private val drops = IntArray(lowW)

    init { buildLut() }

    private fun rnd(): Int { seed = seed xor (seed shl 13); seed = seed xor (seed ushr 17); seed = seed xor (seed shl 5); return seed and 0x7FFFFFFF }

    private fun buildLut() {
        val bg = palette.bg; val a = palette.accent; val b = palette.accent2
        fun lerp(c1: Int, c2: Int, f: Float): Int {
            var out = 0xFF shl 24
            for (sh in intArrayOf(16, 8, 0)) {
                val x = (c1 shr sh) and 0xFF; val y = (c2 shr sh) and 0xFF
                out = out or ((x + (y - x) * f).toInt().coerceIn(0, 255) shl sh)
            }
            return out
        }
        // dark background -> half-bright accent -> a touch of the light accent; text stays readable on top
        val mid = lerp(bg, a, 0.5f)
        for (i in 0 until 256) {
            lut[i] = if (i <= 200) lerp(bg, a, i / 200f * 0.5f) else lerp(mid, b, (i - 200) / 55f * 0.35f)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        lowH = if (w > 0) (lowW * h / w).coerceIn(80, 400) else 200
        bitmap = Bitmap.createBitmap(lowW, lowH, Bitmap.Config.ARGB_8888)
        pixels = IntArray(lowW * lowH)
        resetBuffers()
        dst.set(0, 0, w, h)
    }

    private fun resetBuffers() {
        heat = IntArray(lowW * lowH)
        dist = IntArray(lowW * lowH)
        angle = IntArray(lowW * lowH)
        val cx = lowW / 2f; val cy = lowH / 2f
        for (y in 0 until lowH) for (x in 0 until lowW) {
            val dx = x - cx; val dy = y - cy
            val d = sqrt(dx * dx + dy * dy).coerceAtLeast(0.5f)
            dist[y * lowW + x] = (1800f / d).toInt()
            angle[y * lowW + x] = ((atan2(dy, dx) / Math.PI + 1) * 128).toInt()
        }
        for (s in stars) newStar(s, true)
        for (i in drops.indices) drops[i] = -(rnd() % lowH.coerceAtLeast(1))
    }

    private fun newStar(s: FloatArray, anyDepth: Boolean) {
        s[0] = (rnd() % 2000 - 1000) / 1000f
        s[1] = (rnd() % 2000 - 1000) / 1000f
        s[2] = if (anyDepth) (rnd() % 1000) / 1000f + 0.05f else 1f
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(palette.bg)
        val bmp = bitmap ?: return
        if (backdrop == Backdrop.OFF) return
        val now = SystemClock.uptimeMillis()
        if (now - lastFrame >= 33) {
            val dt = if (lastFrame == 0L) 0.033 else ((now - lastFrame) / 1000.0).coerceAtMost(0.1)
            lastFrame = now
            val beat = Radio.level.coerceIn(0f, 1f)
            time += dt * (1.0 + beat * 1.5)
            step(beat)
            bmp.setPixels(pixels, 0, lowW, 0, 0, lowW, lowH)
        }
        canvas.drawBitmap(bmp, null, dst, paint)
        if (animating && isShown) postInvalidateDelayed(33L)
    }

    private fun s(i: Int) = sinTab[i and 1023]

    private fun step(beat: Float) {
        val w = lowW; val h = lowH
        val t = (time * 60).toInt()
        val boost = (beat * 60).toInt()
        when (backdrop) {
            Backdrop.PLASMA -> {
                for (y in 0 until h) for (x in 0 until w) {
                    val v = s(x * 9 + t * 3) + s(y * 7 - t * 4) + s((x + y) * 5 + t * 2) + s((sqrt(((x - w / 2) * (x - w / 2) + (y - h / 2) * (y - h / 2)).toFloat()) * 14).toInt() - t * 5)
                    val i = ((v + 4) * 24).toInt() + boost / 3
                    pixels[y * w + x] = lut[((i % 256 + 256) % 256) * 2 / 3 + 30]
                }
            }
            Backdrop.TUNNEL -> {
                val shiftD = t * 2; val shiftA = t / 2
                for (p in pixels.indices) {
                    val tex = ((dist[p] + shiftD) xor (angle[p] + shiftA)) and 63
                    val shade = (2200 / (dist[p] + 30)).coerceAtMost(64)
                    pixels[p] = lut[(tex * shade / 24 + boost / 2).coerceIn(0, 255)]
                }
            }
            Backdrop.STARS -> {
                for (p in heat.indices) heat[p] = heat[p] * 3 / 5
                val speed = 0.012f + beat * 0.03f
                for (st in stars) {
                    st[2] -= speed
                    if (st[2] <= 0.02f) newStar(st, false)
                    val sx = (st[0] / st[2] * w / 2 + w / 2).toInt()
                    val sy = (st[1] / st[2] * w / 2 + h / 2).toInt()
                    if (sx !in 0 until w || sy !in 0 until h) { newStar(st, false); continue }
                    heat[sy * w + sx] = (255 * (1.1f - st[2])).toInt().coerceIn(40, 255)
                }
                for (p in pixels.indices) pixels[p] = lut[heat[p]]
            }
            Backdrop.RAIN -> {
                for (p in heat.indices) heat[p] = heat[p] * 7 / 8
                for (x in 0 until w step 2) {
                    drops[x] += 1 + (x * 7 % 3)
                    if (drops[x] >= h + 20) drops[x] = -(rnd() % h)
                    val y = drops[x]
                    if (y in 0 until h) heat[y * w + x] = 255
                }
                for (p in pixels.indices) pixels[p] = lut[(heat[p] * 3 / 4 + if (heat[p] > 0) boost / 4 else 0).coerceAtMost(255)]
            }
            Backdrop.FIRE -> {
                for (x in 0 until w) heat[(h - 1) * w + x] = if (rnd() % 100 < 55 + boost / 2) 255 else 40
                for (y in 0 until h - 1) for (x in 0 until w) {
                    val below = (y + 1) * w
                    val sum = heat[below + x] + heat[below + (x - 1 + w) % w] + heat[below + (x + 1) % w] + heat[((y + 2).coerceAtMost(h - 1)) * w + x]
                    heat[y * w + x] = (sum / 4 - (if (rnd() % 3 == 0) 3 else 1)).coerceAtLeast(0)
                }
                for (p in pixels.indices) pixels[p] = lut[heat[p]]
            }
            Backdrop.OFF -> {}
        }
    }
}
