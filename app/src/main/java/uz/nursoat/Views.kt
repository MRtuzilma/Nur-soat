package uz.nursoat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import java.util.Random
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Katta, o'zidan nur taratayotgandek soat.
 * Nur (blur) har daqiqada bir marta rasmga chiziladi — telefonni qizdirmaydi.
 */
class GlowClockView(ctx: Context) : View(ctx) {

    var glowColor: Int = Util.colors[0]
        set(v) {
            if (field != v) { field = v; cacheKey = ""; invalidate() }
        }
    var showSeconds = true
        set(v) {
            if (field != v) { field = v; cacheKey = ""; invalidate() }
        }

    private var hh = "00"
    private var mm = "00"
    private var ss = "00"
    private var colon = true

    private val face: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    private val measure = Paint(Paint.ANTI_ALIAS_FLAG)
    private val secPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var bmpOn: Bitmap? = null
    private var bmpOff: Bitmap? = null
    private var cacheKey = ""

    private var stacked = false
    private var size = 0f
    private var x0 = 0f
    private var base = 0f
    private var base2 = 0f
    private var slot = 0f
    private var colonW = 0f
    private var secX = 0f

    init {
        measure.setTypeface(face)
        measure.fontFeatureSettings = "tnum"
        secPaint.setTypeface(face)
        secPaint.fontFeatureSettings = "tnum"
    }

    fun setTime(h: String, m: String, s: String, c: Boolean) {
        hh = h; mm = m; ss = s; colon = c
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cacheKey = ""
    }

    private fun computeLayout() {
        val w = width.toFloat()
        val hgt = height.toFloat()
        measure.textSize = 100f
        val slot100 = measure.measureText("88")
        val colon100 = measure.measureText(":")
        val r = Rect()
        measure.getTextBounds("8", 0, 1, r)
        val digitH100 = r.height().toFloat().coerceAtLeast(1f)
        val sec100 = if (showSeconds) slot100 * 0.34f + 6f else 0f

        stacked = hgt > w * 1.15f
        if (!stacked) {
            val total100 = slot100 * 2 + colon100 + sec100
            size = min(100f * w * 0.95f / total100, 100f * hgt * 0.84f / digitH100)
            val k = size / 100f
            slot = slot100 * k
            colonW = colon100 * k
            x0 = (w - total100 * k) / 2f
            base = hgt / 2f + digitH100 * k / 2f
            base2 = base
            secX = x0 + slot * 2 + colonW + 6f * k
        } else {
            val need100 = slot100 + sec100
            val gap100 = digitH100 * 0.30f
            size = min(100f * w * 0.94f / need100, 100f * hgt * 0.90f / (digitH100 * 2 + gap100))
            val k = size / 100f
            slot = slot100 * k
            colonW = 0f
            x0 = (w - need100 * k) / 2f
            val blockH = (digitH100 * 2 + gap100) * k
            base = (hgt - blockH) / 2f + digitH100 * k
            base2 = base + (gap100 + digitH100) * k
            secX = x0 + slot + 6f * k
        }
    }

    private fun build() {
        if (width <= 0 || height <= 0) return
        computeLayout()
        if (size < 4f) return
        bmpOn = render(bmpOn, true)
        bmpOff = if (stacked) bmpOn else render(if (bmpOff === bmpOn) null else bmpOff, false)
        cacheKey = "$hh:$mm:$width:$height"
    }

    private fun paint(alpha: Int, blur: Float, color: Int): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.setTypeface(face)
        p.fontFeatureSettings = "tnum"
        p.textSize = size
        p.color = color
        p.alpha = alpha
        if (blur > 0f) p.setMaskFilter(BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL))
        return p
    }

    private fun render(old: Bitmap?, colonOn: Boolean): Bitmap {
        val b: Bitmap
        if (old != null && !old.isRecycled && old.width == width && old.height == height) {
            old.eraseColor(Color.TRANSPARENT)
            b = old
        } else {
            b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        }
        val c = Canvas(b)
        val passes = arrayOf(
            paint(120, size * 0.12f, glowColor),
            paint(210, size * 0.035f, glowColor),
            paint(255, 0f, Util.mix(glowColor, Color.WHITE, 0.62f))
        )
        for (p in passes) drawDigits(c, p, colonOn)
        return b
    }

    private fun drawDigits(c: Canvas, p: Paint, colonOn: Boolean) {
        val a = p.alpha
        if (stacked) {
            c.drawText(hh, x0 + (slot - p.measureText(hh)) / 2f, base, p)
            c.drawText(mm, x0 + (slot - p.measureText(mm)) / 2f, base2, p)
            return
        }
        c.drawText(hh, x0 + (slot - p.measureText(hh)) / 2f, base, p)
        p.alpha = if (colonOn) a else (a * 0.18f).toInt()
        c.drawText(":", x0 + slot + (colonW - p.measureText(":")) / 2f, base - size * 0.05f, p)
        p.alpha = a
        c.drawText(mm, x0 + slot + colonW + (slot - p.measureText(mm)) / 2f, base, p)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (cacheKey != "$hh:$mm:$width:$height" || bmpOn == null) build()
        val b = if (colon) bmpOn else bmpOff
        if (b != null && !b.isRecycled) canvas.drawBitmap(b, 0f, 0f, null)
        if (showSeconds && size > 4f) {
            secPaint.textSize = size * 0.30f
            secPaint.color = Util.mix(glowColor, Color.WHITE, 0.45f)
            secPaint.setShadowLayer(size * 0.05f, 0f, 0f, glowColor)
            canvas.drawText(ss, secX, if (stacked) base2 else base, secPaint)
        }
    }
}

/** Chizilgan ob-havo belgilari (har qanday telefonda bir xil chiroyli ko'rinadi). */
class WeatherIconView(ctx: Context) : View(ctx) {
    var kind = Weather.K_SUN
        set(v) { if (field != v) { field = v; invalidate() } }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val s = min(width, height).toFloat()
        if (s <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        when (kind) {
            Weather.K_SUN -> sun(c, cx, cy, s * 0.48f)
            Weather.K_MOON -> moon(c, cx, cy, s * 0.48f)
            Weather.K_PARTLY_DAY -> {
                sun(c, cx - s * 0.13f, cy - s * 0.13f, s * 0.34f)
                cloud(c, cx + s * 0.07f, cy + s * 0.08f, s * 0.68f, LIGHT)
            }
            Weather.K_PARTLY_NIGHT -> {
                moon(c, cx - s * 0.12f, cy - s * 0.14f, s * 0.34f)
                cloud(c, cx + s * 0.07f, cy + s * 0.08f, s * 0.68f, LIGHT)
            }
            Weather.K_CLOUD -> {
                cloud(c, cx - s * 0.12f, cy - s * 0.10f, s * 0.56f, DARK)
                cloud(c, cx + s * 0.05f, cy + s * 0.05f, s * 0.80f, LIGHT)
            }
            Weather.K_FOG -> fog(c, cx, cy, s)
            Weather.K_RAIN -> {
                cloud(c, cx, cy - s * 0.14f, s * 0.84f, LIGHT)
                p.reset(); p.isAntiAlias = true
                p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
                p.strokeWidth = s * 0.055f; p.color = 0xFF4FC3F7.toInt()
                for (i in 0..2) {
                    val x = cx - s * 0.18f + i * s * 0.18f
                    c.drawLine(x, cy + s * 0.18f, x - s * 0.06f, cy + s * 0.36f, p)
                }
            }
            Weather.K_SNOW -> {
                cloud(c, cx, cy - s * 0.14f, s * 0.84f, LIGHT)
                p.reset(); p.isAntiAlias = true; p.color = Color.WHITE
                p.setShadowLayer(s * 0.04f, 0f, 0f, 0xFF9FD8FF.toInt())
                for (i in 0..2) c.drawCircle(cx - s * 0.18f + i * s * 0.18f, cy + s * 0.22f, s * 0.045f, p)
                for (i in 0..1) c.drawCircle(cx - s * 0.09f + i * s * 0.18f, cy + s * 0.36f, s * 0.045f, p)
            }
            Weather.K_STORM -> {
                cloud(c, cx, cy - s * 0.16f, s * 0.84f, DARK)
                val path = Path()
                path.moveTo(cx + s * 0.03f, cy + s * 0.04f)
                path.lineTo(cx - s * 0.11f, cy + s * 0.25f)
                path.lineTo(cx - s * 0.01f, cy + s * 0.25f)
                path.lineTo(cx - s * 0.07f, cy + s * 0.45f)
                path.lineTo(cx + s * 0.13f, cy + s * 0.18f)
                path.lineTo(cx + s * 0.03f, cy + s * 0.18f)
                path.lineTo(cx + s * 0.10f, cy + s * 0.04f)
                path.close()
                p.reset(); p.isAntiAlias = true; p.color = 0xFFFFD54F.toInt()
                p.setShadowLayer(s * 0.06f, 0f, 0f, 0xFFFFB300.toInt())
                c.drawPath(path, p)
            }
            else -> cloud(c, cx, cy, s * 0.8f, LIGHT)
        }
    }

    private fun sun(c: Canvas, cx: Float, cy: Float, r: Float) {
        p.reset(); p.isAntiAlias = true
        p.color = 0xFFFFC93C.toInt()
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = r * 0.10f
        for (i in 0 until 8) {
            val a = Math.PI * i / 4
            val r1 = r * 0.70f
            val r2 = r * 0.95f
            c.drawLine(
                cx + (r1 * cos(a)).toFloat(), cy + (r1 * sin(a)).toFloat(),
                cx + (r2 * cos(a)).toFloat(), cy + (r2 * sin(a)).toFloat(), p
            )
        }
        p.style = Paint.Style.FILL
        p.setShadowLayer(r * 0.35f, 0f, 0f, 0xFFFFA000.toInt())
        c.drawCircle(cx, cy, r * 0.50f, p)
        p.clearShadowLayer()
    }

    private fun moon(c: Canvas, cx: Float, cy: Float, r: Float) {
        val a = Path()
        a.addCircle(cx, cy, r * 0.66f, Path.Direction.CW)
        val b = Path()
        b.addCircle(cx + r * 0.38f, cy - r * 0.26f, r * 0.56f, Path.Direction.CW)
        a.op(b, Path.Op.DIFFERENCE)
        p.reset(); p.isAntiAlias = true
        p.color = 0xFFFFE7A8.toInt()
        p.setShadowLayer(r * 0.30f, 0f, 0f, 0xFFFFD27A.toInt())
        c.drawPath(a, p)
        p.clearShadowLayer()
    }

    private fun cloud(c: Canvas, cx: Float, cy: Float, w: Float, color: Int) {
        val path = Path()
        path.addCircle(cx - w * 0.20f, cy + w * 0.02f, w * 0.20f, Path.Direction.CW)
        path.addCircle(cx + w * 0.05f, cy - w * 0.08f, w * 0.27f, Path.Direction.CW)
        path.addCircle(cx + w * 0.27f, cy + w * 0.04f, w * 0.18f, Path.Direction.CW)
        path.addRoundRect(
            RectF(cx - w * 0.40f, cy + w * 0.02f, cx + w * 0.45f, cy + w * 0.22f),
            w * 0.10f, w * 0.10f, Path.Direction.CW
        )
        p.reset(); p.isAntiAlias = true
        p.color = color
        p.setShadowLayer(w * 0.07f, 0f, w * 0.02f, 0x66000000)
        c.drawPath(path, p)
        p.clearShadowLayer()
    }

    private fun fog(c: Canvas, cx: Float, cy: Float, s: Float) {
        p.reset(); p.isAntiAlias = true
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = s * 0.07f
        p.color = 0xFFB0BEC5.toInt()
        for (i in 0..3) {
            val y = cy - s * 0.24f + i * s * 0.16f
            val off = if (i % 2 == 0) -s * 0.05f else s * 0.05f
            c.drawLine(cx - s * 0.32f + off, y, cx + s * 0.32f + off, y, p)
        }
    }

    companion object {
        private val LIGHT = 0xFFEAF2FF.toInt()
        private val DARK = 0xFF8C9BB3.toInt()
    }
}

/** Uxlash vaqti ekrani uchun yulduzli osmon */
class StarsView(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rnd = Random(7)
    private val n = 140
    private val pts = FloatArray(n * 3)

    init {
        p.color = Color.WHITE
        for (i in 0 until n) {
            pts[i * 3] = rnd.nextFloat()
            pts[i * 3 + 1] = rnd.nextFloat()
            pts[i * 3 + 2] = rnd.nextFloat()
        }
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        for (i in 0 until n) {
            val k = pts[i * 3 + 2]
            p.alpha = (50 + k * 190).toInt()
            c.drawCircle(pts[i * 3] * width, pts[i * 3 + 1] * height, 1f + k * 2.6f, p)
        }
    }
}

/**
 * Neumorfik (yumshoq soyali, bo'rtib chiqqan yoki botiq) fon — BT Ekran uslubi, oq fonda.
 * Soya bir marta kichik rasmga chiziladi va 9 bo'lakka bo'linib cho'ziladi —
 * katta bo'limlarda ham xotira kam sarflanadi va istalgan qurilmada to'g'ri chiziladi.
 */
class NeuDrawable(
    private val radius: Float,
    private val inset: Boolean,
    private val depth: Float,
    private val fillColor: Int = Neu.BG
) : android.graphics.drawable.Drawable() {
    private val pad = if (inset) depth * 0.4f else depth * 2.2f
    private val corner = Math.ceil((radius + pad + depth).toDouble()).toInt() + 1
    private val tile: Bitmap = makeTile()
    private val bp = Paint(Paint.FILTER_BITMAP_FLAG)

    private fun makeTile(): Bitmap {
        val size = corner * 2 + 1
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val light = Paint(Paint.ANTI_ALIAS_FLAG)
        val dark = Paint(Paint.ANTI_ALIAS_FLAG)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        light.color = Neu.LIGHT
        dark.color = Neu.DARK
        fill.color = fillColor
        light.setMaskFilter(BlurMaskFilter(depth * 1.4f, BlurMaskFilter.Blur.NORMAL))
        dark.setMaskFilter(BlurMaskFilter(depth * 1.4f, BlurMaskFilter.Blur.NORMAL))
        val r = RectF(pad, pad, size - pad, size - pad)
        if (!inset) {
            c.save(); c.translate(-depth * 0.7f, -depth * 0.7f); c.drawRoundRect(r, radius, radius, light); c.restore()
            c.save(); c.translate(depth * 0.7f, depth * 0.7f); c.drawRoundRect(r, radius, radius, dark); c.restore()
            c.drawRoundRect(r, radius, radius, fill)
        } else {
            light.style = Paint.Style.STROKE
            dark.style = Paint.Style.STROKE
            light.strokeWidth = depth * 1.6f
            dark.strokeWidth = depth * 1.6f
            c.drawRoundRect(r, radius, radius, fill)
            val clip = Path()
            clip.addRoundRect(r, radius, radius, Path.Direction.CW)
            c.save()
            c.clipPath(clip)
            c.save(); c.translate(depth * 0.6f, depth * 0.6f); c.drawRoundRect(r, radius, radius, dark); c.restore()
            c.save(); c.translate(-depth * 0.6f, -depth * 0.6f); c.drawRoundRect(r, radius, radius, light); c.restore()
            c.restore()
        }
        return b
    }

    override fun draw(c: Canvas) {
        val b = bounds
        val w = b.width()
        val h = b.height()
        if (w <= 0 || h <= 0) return
        val k = corner
        val n = tile.width
        // Juda kichik bo'lsa — burchaklarni kichraytiramiz
        val kx = minOf(k, w / 2)
        val ky = minOf(k, h / 2)
        val sx = intArrayOf(0, k, k + 1, n)
        val sy = intArrayOf(0, k, k + 1, n)
        val dx = intArrayOf(b.left, b.left + kx, b.right - kx, b.right)
        val dy = intArrayOf(b.top, b.top + ky, b.bottom - ky, b.bottom)
        val src = Rect()
        val dst = Rect()
        for (iy in 0..2) {
            for (ix in 0..2) {
                if (dx[ix + 1] <= dx[ix] || dy[iy + 1] <= dy[iy]) continue
                src.set(sx[ix], sy[iy], sx[ix + 1], sy[iy + 1])
                dst.set(dx[ix], dy[iy], dx[ix + 1], dy[iy + 1])
                c.drawBitmap(tile, src, dst, bp)
            }
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}

object Neu {
    val BG = 0xFFE6EBF2.toInt()
    val LIGHT = 0xFFFFFFFF.toInt()
    val DARK = 0xFFBEC8D6.toInt()
    val TEXT = 0xFF2B3442.toInt()
    val MUTED = 0xFF6B7686.toInt()
    val ACCENT = 0xFF3A7BD5.toInt()
    val RED = 0xFFE5534B.toInt()
    val GREEN = 0xFF2E9B62.toInt()
    val ORANGE = 0xFFD9822B.toInt()

    /** Ko'rinishga neumorfik fon berish (alohida qatlam kerak emas) */
    fun apply(v: View, radiusPx: Float, inset: Boolean, depthPx: Float, fill: Int = BG) {
        v.background = NeuDrawable(radiusPx, inset, depthPx, fill)
    }
}

/** Barmoq izi ko'rinishidagi tugma: dumaloq fon ichida haqiqiy barmoq izi chiziqlari */
class FingerprintView(ctx: Context) : View(ctx) {
    var color: Int = Util.colors[0]
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val path = android.graphics.Path()
    // [rx, ry, boshlanish, uzunlik, uzilish joyi, uzilish uzunligi]
    private val ridges = arrayOf(
        floatArrayOf(0.05f, 0.075f, 180f, 180f, -1f, 0f),
        floatArrayOf(0.10f, 0.13f, 165f, 215f, 300f, 18f),
        floatArrayOf(0.15f, 0.185f, 150f, 240f, 230f, 16f),
        floatArrayOf(0.20f, 0.24f, 145f, 250f, 320f, 14f),
        floatArrayOf(0.25f, 0.295f, 150f, 235f, 250f, 12f),
        floatArrayOf(0.30f, 0.35f, 160f, 215f, 300f, 10f),
        floatArrayOf(0.35f, 0.405f, 175f, 185f, 230f, 9f)
    )

    private fun arc(c: Canvas, cx: Float, cy: Float, s: Float, rx: Float, ry: Float, a: Float, sw: Float) {
        if (sw <= 0f) return
        r.set(cx - rx * s, cy - ry * s, cx + rx * s, cy + ry * s)
        c.drawArc(r, a, sw, false, p)
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val s = min(width, height).toFloat()
        if (s <= 0f) return
        val mx = width / 2f
        val my = height / 2f
        // Fon doirasi
        p.style = Paint.Style.FILL
        p.color = Util.withAlpha(Util.mix(color, 0xFF000000.toInt(), 0.82f), 0xCC)
        c.drawCircle(mx, my, s * 0.48f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = s * 0.014f
        p.color = Util.withAlpha(color, 0x55)
        c.drawCircle(mx, my, s * 0.48f, p)
        // Barmoq izi chiziqlari
        c.save()
        path.reset()
        path.addCircle(mx, my, s * 0.40f, android.graphics.Path.Direction.CW)
        c.clipPath(path)
        val cx = mx
        val cy = my - s / 2f + s * 0.56f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = s * 0.03f
        p.color = color
        for (g in ridges) {
            if (g[4] < 0f) {
                arc(c, cx, cy, s, g[0], g[1], g[2], g[3])
            } else {
                arc(c, cx, cy, s, g[0], g[1], g[2], g[4] - g[2])
                arc(c, cx, cy, s, g[0], g[1], g[4] + g[5], g[2] + g[3] - g[4] - g[5])
            }
        }
        c.drawLine(cx - s * 0.05f, cy, cx - s * 0.05f, cy + s * 0.12f, p)
        path.reset()
        path.moveTo(cx + s * 0.05f, cy)
        path.quadTo(cx + s * 0.05f, cy + s * 0.1f, cx + s * 0.02f, cy + s * 0.16f)
        c.drawPath(path, p)
        c.restore()
    }
}
