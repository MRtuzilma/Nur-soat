package uz.nursoat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/**
 * «4f» uslubi: minimal varaqli soat. Har raqam alohida to'q kartochkada,
 * raqam o'zgarganda kartochka yarmi varaqlanib tushadi.
 */
class FlipClockView(ctx: Context) : View(ctx) {

    var accent: Int = Util.colors[0]
        set(v) { field = v; invalidate() }
    /** Kartochka shaffofligi: oddiy kunda 255, bezak yoki surat fonida kamroq */
    var cardAlpha: Int = 255
        set(v) { if (field != v) { field = v; shaderKey = -1f; invalidate() } }

    private val digits = arrayOf("", "", "", "")
    private val prev = arrayOf("", "", "", "")
    private val animStart = LongArray(4)
    private var colon = true
    private val FLIP = 620L

    private val face: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cardP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lineP = Paint()
    private val colonP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val tb = Rect()

    // joylashuv
    private var stacked = false
    private var cw = 0f
    private var ch = 0f
    private var gapIn = 0f
    private var colonW = 0f
    private var x0 = 0f
    private var y0 = 0f
    private var rowGap = 0f
    private var shaderKey = -1f

    init {
        tp.setTypeface(face)
        tp.textAlign = Paint.Align.CENTER
        colonP.setTypeface(face)
        colonP.textAlign = Paint.Align.CENTER
    }

    fun setTime(h: String, m: String, c: Boolean) {
        val hh = if (h.length < 2) " $h" else h
        val now = SystemClock.uptimeMillis()
        val nd = arrayOf(hh.substring(0, 1).trim(), hh.substring(1, 2), m.substring(0, 1), m.substring(1, 2))
        for (i in 0..3) {
            if (nd[i] != digits[i]) {
                prev[i] = if (digits[i].isEmpty() && animStart[i] == 0L) nd[i] else digits[i]
                digits[i] = nd[i]
                animStart[i] = if (prev[i] == nd[i]) 0L else now
            }
        }
        colon = c
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layout()
    }

    private fun layout() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        stacked = h > w * 1.15f
        val ratio = 1.5f
        if (!stacked) {
            // 4 kartochka + 2 ichki oraliq + ikki nuqta
            val units = 4f + 2 * 0.085f + 0.5f
            cw = min(w * 0.97f / units, h * 0.97f / ratio)
            ch = cw * ratio
            gapIn = cw * 0.085f
            colonW = cw * 0.5f
            x0 = (w - cw * units) / 2f
            y0 = (h - ch) / 2f
        } else {
            val units = 2f + 0.085f
            rowGap = 0.12f
            cw = min(w * 0.94f / units, h * 0.96f / (ratio * 2 + rowGap * ratio))
            ch = cw * ratio
            gapIn = cw * 0.085f
            colonW = 0f
            x0 = (w - cw * units) / 2f
            y0 = (h - ch * (2 + rowGap)) / 2f
        }
        tp.textSize = ch * 0.80f
        colonP.textSize = ch * 0.62f
        shaderKey = -1f
    }

    private fun cardLeft(i: Int): Float = if (!stacked) {
        x0 + when (i) {
            0 -> 0f
            1 -> cw + gapIn
            2 -> 2 * cw + gapIn + colonW
            else -> 3 * cw + 2 * gapIn + colonW
        }
    } else x0 + (if (i % 2 == 0) 0f else cw + gapIn)

    private fun cardTop(i: Int): Float = if (!stacked || i < 2) y0 else y0 + ch * (1 + rowGap)

    private fun ensureShader() {
        if (shaderKey == ch) return
        shaderKey = ch
        val a = cardAlpha
        cardP.shader = null
        cardP.color = Color.argb(a, 0x13, 0x13, 0x15)
        lineP.color = Color.argb(min(255, a), 0, 0, 0)
    }

    /** Kartochkaning yarmini chizish: top=true — yuqori yarim. sy — vertikal siqilish (varaqlash) */
    private fun half(c: Canvas, left: Float, top: Float, d: String, upper: Boolean, sy: Float, shade: Float) {
        if (sy <= 0.01f) return
        val mid = top + ch / 2f
        c.save()
        c.scale(1f, sy, 0f, mid)
        if (upper) c.clipRect(left, top, left + cw, mid) else c.clipRect(left, mid, left + cw, top + ch)
        r.set(left, top, left + cw, top + ch)
        val rad = cw * 0.06f
        c.drawRoundRect(r, rad, rad, cardP)
        if (upper) {
            // yuqori yarmi biroz yorug'roq — hajm beradi
            cardP.color = Color.argb((cardAlpha * 0.10f).toInt(), 255, 255, 255)
            c.drawRoundRect(r, rad, rad, cardP)
            cardP.color = Color.argb(cardAlpha, 0x13, 0x13, 0x15)
        }
        if (d.isNotEmpty()) {
            tp.color = Util.mix(accent, 0xFFF5F5F7.toInt(), 0.88f)
            tp.getTextBounds("8", 0, 1, tb)
            c.drawText(d, left + cw / 2f, top + ch / 2f - (tb.top + tb.bottom) / 2f, tp)
        }
        if (shade > 0f) {
            cardP.color = Color.argb((255 * shade).toInt(), 0, 0, 0)
            c.drawRoundRect(r, rad, rad, cardP)
            cardP.color = Color.argb(cardAlpha, 0x13, 0x13, 0x15)
        }
        c.restore()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (cw <= 0f) layout()
        if (cw <= 0f) return
        ensureShader()
        val now = SystemClock.uptimeMillis()
        var animating = false
        for (i in 0..3) {
            val l = cardLeft(i)
            val t = cardTop(i)
            val st = animStart[i]
            val p = if (st == 0L) 1f else min(1f, (now - st).toFloat() / FLIP)
            if (p >= 1f) {
                animStart[i] = 0L
                half(c, l, t, digits[i], true, 1f, 0f)
                half(c, l, t, digits[i], false, 1f, 0f)
            } else {
                animating = true
                // orqada: yangi raqamning yuqorisi, eski raqamning pasti
                half(c, l, t, digits[i], true, 1f, 0.35f * (1f - p))
                if (p < 0.5f) {
                    half(c, l, t, prev[i], false, 1f, 0f)
                    // eski yuqori yarim pastga yiqiladi
                    val s = cos(p * Math.PI).toFloat()
                    half(c, l, t, prev[i], true, s, 0.25f * p * 2)
                } else {
                    half(c, l, t, prev[i], false, 1f, 0.3f * (p - 0.5f) * 2)
                    // yangi pastki yarim ochiladi
                    val s = -cos(p * Math.PI).toFloat()
                    half(c, l, t, digits[i], false, s, 0.25f * (1f - p) * 2)
                }
            }
            // o'rtadagi ingichka ajratuvchi chiziq
            val mid = t + ch / 2f
            lineP.strokeWidth = max(1.5f, ch * 0.008f)
            c.drawLine(l, mid, l + cw, mid, lineP)
        }
        if (!stacked) {
            colonP.color = accent
            colonP.alpha = if (colon) 255 else 70
            colonP.getTextBounds(":", 0, 1, tb)
            val cx = x0 + 2 * cw + gapIn + colonW / 2f
            c.drawText(":", cx, y0 + ch / 2f - (tb.top + tb.bottom) / 2f, colonP)
        }
        if (animating) postInvalidateOnAnimation()
    }
}
