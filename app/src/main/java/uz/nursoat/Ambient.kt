package uz.nursoat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Soat orqasidagi jonli fon (qor, yomg'ir, tungi osmon) va bayram bezaklari
 * (Yangi yil gulchambari, Navro'z gullari, Ramazon/hayit hilol va fonuslari).
 */
class AmbientView(ctx: Context) : View(ctx) {
    /** "", "snow", "rain", "night" */
    var weather = ""
        set(v) { if (field != v) { field = v; reset() } }
    /** "", "newyear", "navroz", "ramadan", "hayit" */
    var decor = ""
        set(v) { if (field != v) { field = v; reset() } }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rnd = Random(11)
    private val path = Path()
    private val rf = RectF()
    private val dens = ctx.resources.displayMetrics.density

    private class Pt(var x: Float, var y: Float, var v: Float, var s: Float, var ph: Float, var c: Int)
    private val fall = ArrayList<Pt>()      // qor / yomg'ir / gulbarg
    private val stars = ArrayList<Pt>()     // miltillovchi yulduzlar
    private var last = 0L

    private fun reset() {
        fall.clear()
        stars.clear()
        last = 0L
        invalidate()
    }

    private fun fallKind(): String = when {
        weather == "snow" || weather == "rain" -> weather
        decor == "newyear" -> "snow"
        decor == "navroz" -> "petal"
        else -> ""
    }

    private fun spawn(k: String, top: Boolean): Pt {
        val w = width.toFloat()
        val h = height.toFloat()
        val y = if (top) -rnd.nextFloat() * h * 0.2f - 10f else rnd.nextFloat() * h
        return when (k) {
            "rain" -> Pt(rnd.nextFloat() * (w + h * 0.2f), y, (700 + rnd.nextInt(400)) * dens / 2f,
                (10 + rnd.nextInt(14)) * dens, 0f, 0)
            "petal" -> {
                val cols = intArrayOf(0xFFFFB7D5.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFD1E8.toInt(), 0xFFFF9CC4.toInt())
                Pt(rnd.nextFloat() * w, y, (25 + rnd.nextInt(35)) * dens, (3 + rnd.nextInt(4)) * dens,
                    rnd.nextFloat() * 6.28f, cols[rnd.nextInt(cols.size)])
            }
            else -> Pt(rnd.nextFloat() * w, y, (20 + rnd.nextInt(45)) * dens, (1.2f + rnd.nextFloat() * 2.8f) * dens,
                rnd.nextFloat() * 6.28f, 0)
        }
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (width == 0 || (weather.isEmpty() && decor.isEmpty())) return
        val now = SystemClock.uptimeMillis()
        val dt = if (last == 0L) 0f else min(0.1f, (now - last) / 1000f)
        last = now
        val t = now / 1000f
        val w = width.toFloat()
        val h = height.toFloat()

        // Tungi osmon: miltillovchi yulduzlar va oy
        if (weather == "night" || decor == "ramadan" || decor == "hayit") {
            if (stars.isEmpty()) {
                for (i in 0 until 55) stars.add(Pt(rnd.nextFloat() * w, rnd.nextFloat() * h * 0.75f, 0f,
                    (0.8f + rnd.nextFloat() * 1.6f) * dens, rnd.nextFloat() * 6.28f, 0))
            }
            p.style = Paint.Style.FILL
            for (s in stars) {
                val a = 0.25f + 0.75f * (0.5f + 0.5f * sin(t * 1.3f + s.ph))
                p.color = if (decor == "ramadan" || decor == "hayit") 0xFFFFE3A0.toInt() else 0xFFFFFFFF.toInt()
                p.alpha = (a * 150).toInt()
                c.drawCircle(s.x, s.y, s.s, p)
            }
            if (weather == "night" && decor.isEmpty()) moon(c, w * 0.88f, h * 0.14f, min(w, h) * 0.055f, 0xFFF3F0E0.toInt(), 110)
        }

        // Tushayotgan zarrachalar
        val k = fallKind()
        if (k.isNotEmpty()) {
            val n = when (k) { "rain" -> 70; "petal" -> 28; else -> if (weather == "snow") 75 else 40 }
            while (fall.size < n) fall.add(spawn(k, fall.size >= n / 2 && last != 0L))
            for (f in fall) {
                when (k) {
                    "rain" -> {
                        f.y += f.v * dt
                        f.x -= f.v * dt * 0.18f
                        p.style = Paint.Style.STROKE
                        p.strokeWidth = 1.3f * dens
                        p.color = 0x77A9D8FF
                        c.drawLine(f.x, f.y, f.x + f.s * 0.18f, f.y - f.s, p)
                    }
                    "petal" -> {
                        f.y += f.v * dt
                        f.ph += dt * 1.6f
                        f.x += sin(f.ph) * 22f * dens * dt
                        p.style = Paint.Style.FILL
                        p.color = f.c
                        p.alpha = 170
                        c.save()
                        c.rotate(f.ph * 57f, f.x, f.y)
                        rf.set(f.x - f.s, f.y - f.s * 0.55f, f.x + f.s, f.y + f.s * 0.55f)
                        c.drawOval(rf, p)
                        c.restore()
                    }
                    else -> {
                        f.y += f.v * dt
                        f.ph += dt
                        f.x += sin(f.ph * 1.4f) * 14f * dens * dt
                        p.style = Paint.Style.FILL
                        p.color = 0xFFFFFFFF.toInt()
                        p.alpha = (90 + f.s / dens * 35).toInt().coerceAtMost(220)
                        c.drawCircle(f.x, f.y, f.s, p)
                    }
                }
                if (f.y - f.s > h + 20f || f.x < -40f) {
                    val nf = spawn(k, true)
                    f.x = nf.x; f.y = nf.y; f.v = nf.v; f.s = nf.s; f.ph = nf.ph; f.c = nf.c
                }
            }
        }

        // Bezaklar
        when (decor) {
            "newyear" -> garland(c, w, h, t)
            "navroz" -> flowers(c, w, h, t)
            "ramadan", "hayit" -> {
                val r = min(w, h) * 0.07f
                moon(c, w * 0.09f + r, h * 0.1f + r, r, 0xFFFFD36B.toInt(), 230)
                lantern(c, w * 0.80f, h * 0.20f, r * 0.75f, t, 0f)
                lantern(c, w * 0.92f, h * 0.30f, r * 0.62f, t, 1.7f)
                if (decor == "hayit") lantern(c, w * 0.68f, h * 0.13f, r * 0.5f, t, 3.1f)
            }
        }

        if (visibility == VISIBLE) postInvalidateDelayed(40L)
    }

    /** Hilol (yarim oy) va kichik yulduz */
    private fun moon(c: Canvas, cx: Float, cy: Float, r: Float, col: Int, alpha: Int) {
        p.style = Paint.Style.FILL
        p.color = col
        p.alpha = alpha / 5
        c.drawCircle(cx, cy, r * 1.5f, p)
        path.reset()
        path.addCircle(cx, cy, r, Path.Direction.CW)
        val cut = Path()
        cut.addCircle(cx + r * 0.45f, cy - r * 0.22f, r * 0.86f, Path.Direction.CW)
        path.op(cut, Path.Op.DIFFERENCE)
        p.alpha = alpha
        c.drawPath(path, p)
        star(c, cx + r * 0.9f, cy - r * 0.05f, r * 0.26f, col, alpha)
    }

    private fun star(c: Canvas, cx: Float, cy: Float, r: Float, col: Int, alpha: Int) {
        path.reset()
        for (i in 0 until 10) {
            val rr = if (i % 2 == 0) r else r * 0.45f
            val a = -PI / 2 + i * PI / 5
            val x = cx + (rr * cos(a)).toFloat()
            val y = cy + (rr * sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        p.style = Paint.Style.FILL
        p.color = col
        p.alpha = alpha
        c.drawPath(path, p)
    }

    /** Osilib turgan fonus */
    private fun lantern(c: Canvas, x: Float, y: Float, r: Float, t: Float, ph: Float) {
        val sway = sin(t * 1.1f + ph) * 4f
        c.save()
        c.rotate(sway, x, 0f)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.2f * dens
        p.color = 0x99FFD36B.toInt()
        c.drawLine(x, 0f, x, y - r * 1.3f, p)
        // nur
        val glow = 0.6f + 0.4f * sin(t * 2.3f + ph)
        p.style = Paint.Style.FILL
        p.color = 0xFFFFB347.toInt()
        p.alpha = (40 * glow).toInt()
        c.drawCircle(x, y, r * 2.2f, p)
        // tanasi
        p.color = 0xFFFFC94D.toInt()
        p.alpha = 220
        rf.set(x - r * 0.45f, y - r * 1.35f, x + r * 0.45f, y - r * 1.05f)
        c.drawRoundRect(rf, r * 0.1f, r * 0.1f, p)
        p.color = 0xFFE89A2E.toInt()
        rf.set(x - r * 0.75f, y - r * 1.05f, x + r * 0.75f, y + r * 1.0f)
        c.drawRoundRect(rf, r * 0.5f, r * 0.5f, p)
        p.color = 0xFFFFF1B8.toInt()
        p.alpha = (150 + 100 * glow).toInt().coerceAtMost(255)
        rf.set(x - r * 0.42f, y - r * 0.7f, x + r * 0.42f, y + r * 0.65f)
        c.drawRoundRect(rf, r * 0.3f, r * 0.3f, p)
        p.color = 0xFFFFC94D.toInt()
        p.alpha = 220
        rf.set(x - r * 0.35f, y + r * 1.0f, x + r * 0.35f, y + r * 1.25f)
        c.drawRoundRect(rf, r * 0.1f, r * 0.1f, p)
        c.restore()
    }

    /** Yangi yil gulchambari — tepada miltillovchi rangli chiroqlar */
    private fun garland(c: Canvas, w: Float, h: Float, t: Float) {
        val cols = intArrayOf(0xFFFF4D5E.toInt(), 0xFF4DFF88.toInt(), 0xFFFFD34D.toInt(), 0xFF4DA6FF.toInt(), 0xFFFF7FE3.toInt())
        val sag = h * 0.07f
        val top = h * 0.015f
        val spans = 3
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.5f * dens
        p.color = 0x8838503A.toInt()
        for (sIdx in 0 until spans) {
            val x0 = w * sIdx / spans
            val x1 = w * (sIdx + 1) / spans
            path.reset()
            path.moveTo(x0, top)
            path.quadTo((x0 + x1) / 2f, top + sag * 2f, x1, top)
            c.drawPath(path, p)
        }
        val n = 27
        val rr = 4.2f * dens
        for (i in 0 until n) {
            val u = (i + 0.5f) / n
            val sIdx = (u * spans).toInt()
            val lu = u * spans - sIdx
            val x = w * u
            val y = top + sag * 4f * lu * (1f - lu) + rr * 1.2f
            val col = cols[i % cols.size]
            val on = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * 2.6f + i * 1.9f))
            p.style = Paint.Style.FILL
            p.color = col
            p.alpha = (55 * on).toInt()
            c.drawCircle(x, y, rr * 2.6f, p)
            p.alpha = (110 + 145 * on).toInt()
            rf.set(x - rr * 0.75f, y - rr, x + rr * 0.75f, y + rr * 1.15f)
            c.drawOval(rf, p)
        }
    }

    /** Navro'z — pastki burchaklarda gullar */
    private fun flowers(c: Canvas, w: Float, h: Float, t: Float) {
        val base = min(w, h) * 0.045f
        val spots = floatArrayOf(0.04f, 0.93f, 1f, 0.11f, 0.97f, 0.8f, 0.92f, 0.95f, 1f, 0.85f, 0.98f, 0.75f)
        val cols = intArrayOf(0xFFFF9CC4.toInt(), 0xFFFFD34D.toInt(), 0xFFFFB7D5.toInt(), 0xFFB98CFF.toInt(), 0xFFFF9CC4.toInt(), 0xFFFFFFFF.toInt())
        for (i in 0 until spots.size / 2) {
            val x = w * spots[i * 2]
            val y = h * spots[i * 2 + 1]
            val r = base * (0.8f + (i % 3) * 0.25f)
            val rot = t * 8f + i * 40f
            c.save()
            c.rotate(rot, x, y)
            p.style = Paint.Style.FILL
            p.color = cols[i % cols.size]
            p.alpha = 190
            for (k in 0 until 5) {
                val a = k * 2 * PI / 5
                c.drawCircle(x + (r * 0.55f * cos(a)).toFloat(), y + (r * 0.55f * sin(a)).toFloat(), r * 0.45f, p)
            }
            p.color = 0xFFFFE066.toInt()
            p.alpha = 230
            c.drawCircle(x, y, r * 0.3f, p)
            c.restore()
        }
    }
}
