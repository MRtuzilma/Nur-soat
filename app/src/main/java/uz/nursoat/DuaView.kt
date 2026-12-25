package uz.nursoat

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View

/**
 * Og'iz ochish / yopish duosi. Duo (kirillcha) ekranga sig'adigan eng katta shriftda,
 * pastida ma'nosi kichik yozuvda.
 */
class DuaView(ctx: Context) : View(ctx) {
    private var title = ""
    private var dua = ""
    private var mean = ""
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val dp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val mp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint()
    private var tl: StaticLayout? = null
    private var dl: StaticLayout? = null
    private var ml: StaticLayout? = null

    init {
        tp.color = 0xFFF3D98C.toInt()
        tp.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        dp.color = 0xFFFFFFFF.toInt()
        dp.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        mp.color = 0xFFC9D2E3.toInt()
        mp.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }

    fun set(kind: Int, time: String) {
        title = (if (kind == 1) "Оғиз ёпиш дуоси" else "Оғиз очиш дуоси") + (if (time.isNotEmpty()) "  ·  $time" else "")
        val d = if (kind == 1) Uz.DUA_SAHAR else Uz.DUA_IFTOR
        dua = d[0]
        mean = d[1]
        fit()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fit()
    }

    @Suppress("DEPRECATION")
    private fun lay(t: String, p: TextPaint, w: Int, mult: Float) =
        StaticLayout(t, p, w, Layout.Alignment.ALIGN_CENTER, mult, 0f, false)

    private fun fit() {
        if (width <= 0 || height <= 0 || dua.isEmpty()) return
        val w = (width * 0.90f).toInt()
        val h = height * 0.92f
        val short = minOf(width, height).toFloat()
        tp.textSize = short * 0.062f
        val t = lay(title, tp, w, 1f)
        tl = t
        val words = dua.split(" ")
        var s = short * 0.22f
        while (s > 10f) {
            dp.textSize = s
            mp.textSize = maxOf(s * 0.40f, short * 0.036f)
            val a = lay(dua, dp, w, 1.08f)
            val b = lay(mean, mp, w, 1.12f)
            dl = a
            ml = b
            if (words.all { dp.measureText(it) <= w } && t.height + a.height + b.height + gaps() <= h) break
            s *= 0.97f
        }
    }

    private fun gaps() = minOf(width, height) * 0.11f

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val t = tl ?: return
        val a = dl ?: return
        val b = ml ?: return
        val g = gaps()
        val x = width * 0.05f
        var y = (height - (t.height + a.height + b.height + g)) / 2f
        fun put(l: StaticLayout) {
            c.save()
            c.translate(x, y)
            l.draw(c)
            c.restore()
            y += l.height
        }
        put(t)
        y += g * 0.22f
        val m = width / 2f
        val r = width * 0.22f
        line.shader = LinearGradient(m - r, 0f, m + r, 0f, intArrayOf(0x00C9A85A, 0xDDC9A85A.toInt(), 0x00C9A85A), null, Shader.TileMode.CLAMP)
        c.drawRect(m - r, y, m + r, y + maxOf(2f, g * 0.03f), line)
        y += g * 0.28f
        put(a)
        y += g * 0.5f
        put(b)
    }
}
