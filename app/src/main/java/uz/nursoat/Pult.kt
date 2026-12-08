package uz.nursoat

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

/** Soat ekranidagi minimalistik pult belgisi */
class RemoteIconView(ctx: Context) : View(ctx) {
    var color: Int = Util.colors[0]
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val s = min(width, height).toFloat()
        if (s <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        p.style = Paint.Style.FILL
        p.color = Util.withAlpha(Util.mix(color, 0xFF000000.toInt(), 0.82f), 0xCC)
        c.drawCircle(cx, cy, s * 0.48f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = s * 0.014f
        p.color = Util.withAlpha(color, 0x55)
        c.drawCircle(cx, cy, s * 0.48f, p)
        // pult tanasi
        p.strokeWidth = s * 0.035f
        p.color = color
        r.set(cx - s * 0.15f, cy - s * 0.30f, cx + s * 0.15f, cy + s * 0.30f)
        c.drawRoundRect(r, s * 0.09f, s * 0.09f, p)
        // yo'nalish doirasi
        c.drawCircle(cx, cy - s * 0.13f, s * 0.075f, p)
        p.style = Paint.Style.FILL
        c.drawCircle(cx, cy - s * 0.13f, s * 0.025f, p)
        // tugmachalar
        for (row in 0..1) for (col in 0..1) {
            c.drawCircle(cx + (col - 0.5f) * s * 0.11f, cy + s * 0.04f + row * s * 0.1f, s * 0.022f, p)
        }
        r.set(cx - s * 0.05f, cy + s * 0.215f, cx + s * 0.05f, cy + s * 0.235f)
        c.drawRoundRect(r, s * 0.01f, s * 0.01f, p)
    }
}

/** Chizilgan ikonkali dumaloq tugma */
class IconBtn(ctx: Context, private val icon: String, private val accent: Int) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val r = RectF()
    var pressedNow = false

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val s = min(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        p.style = Paint.Style.FILL
        p.color = if (pressedNow) Util.withAlpha(accent, 0x55) else 0xFF262A34.toInt()
        c.drawCircle(cx, cy, s * 0.48f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = s * 0.02f
        p.color = Util.withAlpha(accent, if (pressedNow) 0xDD else 0x40)
        c.drawCircle(cx, cy, s * 0.47f, p)
        p.strokeWidth = s * 0.055f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.color = if (icon == "power") 0xFFFF6B6B.toInt() else 0xFFF2F4F8.toInt()
        val u = s * 0.16f
        when (icon) {
            "power" -> {
                r.set(cx - u * 1.1f, cy - u * 1.0f, cx + u * 1.1f, cy + u * 1.2f)
                c.drawArc(r, -60f, 300f, false, p)
                c.drawLine(cx, cy - u * 1.4f, cx, cy - u * 0.1f, p)
            }
            "back" -> {
                path.reset()
                path.moveTo(cx - u * 0.4f, cy - u * 1.2f)
                path.lineTo(cx - u * 1.2f, cy - u * 0.5f)
                path.lineTo(cx - u * 0.4f, cy + u * 0.2f)
                c.drawPath(path, p)
                path.reset()
                path.moveTo(cx - u * 1.1f, cy - u * 0.5f)
                path.lineTo(cx + u * 0.3f, cy - u * 0.5f)
                path.quadTo(cx + u * 1.3f, cy - u * 0.5f, cx + u * 1.3f, cy + u * 0.4f)
                path.quadTo(cx + u * 1.3f, cy + u * 1.2f, cx + u * 0.3f, cy + u * 1.2f)
                path.lineTo(cx - u * 0.5f, cy + u * 1.2f)
                c.drawPath(path, p)
            }
            "home" -> {
                path.reset()
                path.moveTo(cx - u * 1.3f, cy - u * 0.1f)
                path.lineTo(cx, cy - u * 1.3f)
                path.lineTo(cx + u * 1.3f, cy - u * 0.1f)
                c.drawPath(path, p)
                path.reset()
                path.moveTo(cx - u * 0.95f, cy - u * 0.4f)
                path.lineTo(cx - u * 0.95f, cy + u * 1.2f)
                path.lineTo(cx + u * 0.95f, cy + u * 1.2f)
                path.lineTo(cx + u * 0.95f, cy - u * 0.4f)
                c.drawPath(path, p)
                c.drawLine(cx, cy + u * 0.5f, cx, cy + u * 1.2f, p)
            }
            "menu" -> {
                for (k in -1..1) c.drawLine(cx - u * 1.1f, cy + k * u * 0.75f, cx + u * 1.1f, cy + k * u * 0.75f, p)
            }
            "mute" -> {
                speaker(c, cx - u * 0.4f, cy, u)
                c.drawLine(cx + u * 0.5f, cy - u * 0.55f, cx + u * 1.5f, cy + u * 0.55f, p)
                c.drawLine(cx + u * 0.5f, cy + u * 0.55f, cx + u * 1.5f, cy - u * 0.55f, p)
            }
            "yt" -> {
                p.style = Paint.Style.FILL
                p.color = 0xFFFF3B3B.toInt()
                r.set(cx - u * 1.4f, cy - u * 0.95f, cx + u * 1.4f, cy + u * 0.95f)
                c.drawRoundRect(r, u * 0.5f, u * 0.5f, p)
                p.color = 0xFFFFFFFF.toInt()
                path.reset()
                path.moveTo(cx - u * 0.4f, cy - u * 0.5f)
                path.lineTo(cx + u * 0.6f, cy)
                path.lineTo(cx - u * 0.4f, cy + u * 0.5f)
                path.close()
                c.drawPath(path, p)
            }
            "tv" -> {
                r.set(cx - u * 1.4f, cy - u * 0.9f, cx + u * 1.4f, cy + u * 0.8f)
                c.drawRoundRect(r, u * 0.25f, u * 0.25f, p)
                c.drawLine(cx - u * 0.6f, cy + u * 1.3f, cx + u * 0.6f, cy + u * 1.3f, p)
            }
            "rew", "ff" -> {
                p.style = Paint.Style.FILL
                val dir = if (icon == "ff") 1f else -1f
                for (k in 0..1) {
                    val ox = cx + dir * (k * u * 1.0f - u * 0.5f)
                    path.reset()
                    path.moveTo(ox - dir * u * 0.55f, cy - u * 0.8f)
                    path.lineTo(ox + dir * u * 0.65f, cy)
                    path.lineTo(ox - dir * u * 0.55f, cy + u * 0.8f)
                    path.close()
                    c.drawPath(path, p)
                }
            }
            "pp" -> {
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(cx - u * 1.2f, cy - u * 0.85f)
                path.lineTo(cx - u * 0.05f, cy)
                path.lineTo(cx - u * 1.2f, cy + u * 0.85f)
                path.close()
                c.drawPath(path, p)
                r.set(cx + u * 0.3f, cy - u * 0.85f, cx + u * 0.65f, cy + u * 0.85f)
                c.drawRoundRect(r, u * 0.1f, u * 0.1f, p)
                r.set(cx + u * 0.95f, cy - u * 0.85f, cx + u * 1.3f, cy + u * 0.85f)
                c.drawRoundRect(r, u * 0.1f, u * 0.1f, p)
            }
            "mic" -> {
                r.set(cx - u * 0.45f, cy - u * 1.3f, cx + u * 0.45f, cy + u * 0.3f)
                c.drawRoundRect(r, u * 0.45f, u * 0.45f, p)
                r.set(cx - u * 0.9f, cy - u * 0.6f, cx + u * 0.9f, cy + u * 0.75f)
                c.drawArc(r, 0f, 180f, false, p)
                c.drawLine(cx, cy + u * 0.75f, cx, cy + u * 1.3f, p)
            }
        }
    }

    private fun speaker(c: Canvas, x: Float, y: Float, u: Float) {
        path.reset()
        path.moveTo(x - u * 0.9f, y - u * 0.4f)
        path.lineTo(x - u * 0.4f, y - u * 0.4f)
        path.lineTo(x + u * 0.3f, y - u * 1.0f)
        path.lineTo(x + u * 0.3f, y + u * 1.0f)
        path.lineTo(x - u * 0.4f, y + u * 0.4f)
        path.lineTo(x - u * 0.9f, y + u * 0.4f)
        path.close()
        c.drawPath(path, p)
    }
}

/** Katta yo'nalish doirasi: yuqori/past/chap/o'ng va o'rtada OK */
class DpadView(ctx: Context, private val accent: Int, private val onKey: (Int) -> Unit) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val r = RectF()
    private var pressed = -1
    private val h = Handler(Looper.getMainLooper())
    private var repeat: Runnable? = null

    private fun zone(x: Float, y: Float): Int {
        val cx = width / 2f
        val cy = height / 2f
        val rad = min(width, height) / 2f
        val d = hypot(x - cx, y - cy)
        if (d > rad * 1.05f) return -1
        if (d < rad * 0.36f) return Tv.KEY_OK
        val a = Math.toDegrees(atan2((y - cy).toDouble(), (x - cx).toDouble()))
        return when {
            a >= -45 && a < 45 -> Tv.KEY_RIGHT
            a >= 45 && a < 135 -> Tv.KEY_DOWN
            a >= -135 && a < -45 -> Tv.KEY_UP
            else -> Tv.KEY_LEFT
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val z = zone(e.x, e.y)
                if (z < 0) return false
                pressed = z
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onKey(z)
                if (z != Tv.KEY_OK) {
                    val rr = object : Runnable {
                        override fun run() {
                            onKey(z)
                            h.postDelayed(this, 140L)
                        }
                    }
                    repeat = rr
                    h.postDelayed(rr, 450L)
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                repeat?.let { h.removeCallbacks(it) }
                repeat = null
                pressed = -1
                invalidate()
                return true
            }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val cx = width / 2f
        val cy = height / 2f
        val rad = min(width, height) / 2f * 0.97f
        p.style = Paint.Style.FILL
        p.color = 0xFF20242D.toInt()
        c.drawCircle(cx, cy, rad, p)
        // bosilgan yo'nalish
        if (pressed >= 0 && pressed != Tv.KEY_OK) {
            val start = when (pressed) {
                Tv.KEY_RIGHT -> -45f
                Tv.KEY_DOWN -> 45f
                Tv.KEY_LEFT -> 135f
                else -> 225f
            }
            p.color = Util.withAlpha(accent, 0x44)
            r.set(cx - rad, cy - rad, cx + rad, cy + rad)
            c.drawArc(r, start, 90f, true, p)
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = rad * 0.02f
        p.color = Util.withAlpha(accent, 0x55)
        c.drawCircle(cx, cy, rad, p)
        // strelkalar
        p.strokeWidth = rad * 0.055f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.color = 0xFFF2F4F8.toInt()
        val d = rad * 0.7f
        val a = rad * 0.1f
        fun chevron(x: Float, y: Float, dx: Float, dy: Float) {
            path.reset()
            path.moveTo(x - dx * a - dy * a * 1.4f, y - dy * a - dx * a * 1.4f)
            path.lineTo(x + dx * a * 0.6f, y + dy * a * 0.6f)
            path.lineTo(x - dx * a + dy * a * 1.4f, y - dy * a + dx * a * 1.4f)
            c.drawPath(path, p)
        }
        chevron(cx, cy - d, 0f, -1f)
        chevron(cx, cy + d, 0f, 1f)
        chevron(cx - d, cy, -1f, 0f)
        chevron(cx + d, cy, 1f, 0f)
        // OK
        p.style = Paint.Style.FILL
        p.color = if (pressed == Tv.KEY_OK) Util.withAlpha(accent, 0x88) else 0xFF2C313C.toInt()
        c.drawCircle(cx, cy, rad * 0.34f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = rad * 0.025f
        p.color = accent
        c.drawCircle(cx, cy, rad * 0.34f, p)
        p.style = Paint.Style.FILL
        p.color = 0xFFFFFFFF.toInt()
        p.textSize = rad * 0.2f
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        c.drawText("OK", cx, cy + p.textSize * 0.36f, p)
    }
}

/** Vertikal «+ / −» tugma (ovoz yoki kanal) */
class RockerView(ctx: Context, private val label: String, private val accent: Int,
                 private val upKey: Int, private val downKey: Int, private val onKey: (Int) -> Unit) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private var pressed = 0
    private val h = Handler(Looper.getMainLooper())
    private var repeat: Runnable? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = if (e.y < height / 2f) 1 else -1
                val k = if (pressed > 0) upKey else downKey
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onKey(k)
                val rr = object : Runnable {
                    override fun run() {
                        onKey(k)
                        h.postDelayed(this, 160L)
                    }
                }
                repeat = rr
                h.postDelayed(rr, 500L)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                repeat?.let { h.removeCallbacks(it) }
                repeat = null
                pressed = 0
                invalidate()
            }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val w = width.toFloat()
        val hh = height.toFloat()
        val rad = w / 2f
        p.style = Paint.Style.FILL
        p.color = 0xFF20242D.toInt()
        r.set(0f, 0f, w, hh)
        c.drawRoundRect(r, rad, rad, p)
        if (pressed != 0) {
            p.color = Util.withAlpha(accent, 0x44)
            if (pressed > 0) r.set(0f, 0f, w, hh / 2f) else r.set(0f, hh / 2f, w, hh)
            c.save()
            c.clipRect(r)
            r.set(0f, 0f, w, hh)
            c.drawRoundRect(r, rad, rad, p)
            c.restore()
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = w * 0.025f
        p.color = Util.withAlpha(accent, 0x55)
        r.set(1f, 1f, w - 1f, hh - 1f)
        c.drawRoundRect(r, rad, rad, p)
        p.color = 0xFFF2F4F8.toInt()
        p.strokeWidth = w * 0.07f
        p.strokeCap = Paint.Cap.ROUND
        val u = w * 0.18f
        val y1 = hh * 0.18f + u * 0.3f
        c.drawLine(rad - u, y1, rad + u, y1, p)
        c.drawLine(rad, y1 - u, rad, y1 + u, p)
        val y2 = hh * 0.82f - u * 0.3f
        c.drawLine(rad - u, y2, rad + u, y2, p)
        p.style = Paint.Style.FILL
        p.color = 0xFF9AA3B5.toInt()
        p.textSize = w * 0.24f
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        c.drawText(label, rad, hh / 2f + p.textSize * 0.36f, p)
    }
}

/** To'liq ekranli pult oynasi */
class PultPanel(private val ctx: Context, private val accent: Int, private val onClose: () -> Unit) : FrameLayout(ctx) {
    private val h = Handler(Looper.getMainLooper())
    private val dens = ctx.resources.displayMetrics.density
    private fun dp(v: Int) = (v * dens).toInt()
    private val card = LinearLayout(ctx)
    private val title = TextView(ctx)
    private val sub = TextView(ctx)
    private val body = FrameLayout(ctx)
    private var lastTouch = System.currentTimeMillis()
    private var shownPaired: Boolean? = null
    private var pairBox: LinearLayout? = null
    private var pairMsgTv: TextView? = null
    private var codeRow: LinearLayout? = null
    private var foundBox: LinearLayout? = null
    private var lastStage = -1
    private var lastFound = -1

    private val tick = object : Runnable {
        override fun run() {
            refresh()
            if (System.currentTimeMillis() - lastTouch > 60000L) {
                onClose()
                return
            }
            h.postDelayed(this, 500L)
        }
    }

    init {
        setBackgroundColor(0xD9000000.toInt())
        isClickable = true
        setOnClickListener { onClose() }
        card.orientation = LinearLayout.VERTICAL
        card.isClickable = true
        card.setPadding(dp(18), dp(12), dp(18), dp(16))
        card.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFF1B1F27.toInt(), 0xFF0F1116.toInt())).apply {
            cornerRadius = dp(28).toFloat()
            setStroke(dp(1), Util.withAlpha(accent, 0x55))
        }
        // sarlavha
        val head = LinearLayout(ctx)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val tcol = LinearLayout(ctx)
        tcol.orientation = LinearLayout.VERTICAL
        title.setTextColor(0xFFFFFFFF.toInt())
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        title.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        sub.setTextColor(0xFF8D96A8.toInt())
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        tcol.addView(title)
        tcol.addView(sub)
        head.addView(tcol, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val x = TextView(ctx)
        x.text = "✕"
        x.setTextColor(0xFFCDD3DE.toInt())
        x.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
        x.gravity = Gravity.CENTER
        x.setOnClickListener { onClose() }
        head.addView(x, LinearLayout.LayoutParams(dp(52), dp(52)))
        card.addView(head, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        card.addView(body, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        addView(card, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            setMargins(dp(10), dp(10), dp(10), dp(10))
        })
        h.post(tick)
    }

    /** Chap tomondan asta-sekin chiqib kelish */
    fun slideIn() {
        val w = resources.displayMetrics.widthPixels.toFloat()
        background.alpha = 0
        card.translationX = -w
        card.alpha = 0.3f
        android.animation.ValueAnimator.ofInt(0, 255).apply {
            duration = 450L
            addUpdateListener { background.alpha = it.animatedValue as Int }
            start()
        }
        card.animate().translationX(0f).alpha(1f).setDuration(650L)
            .setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
    }

    /** Chap tomonga qaytib kirish */
    fun slideOut(end: () -> Unit) {
        val w = resources.displayMetrics.widthPixels.toFloat()
        isClickable = false
        android.animation.ValueAnimator.ofInt(background.alpha, 0).apply {
            duration = 400L
            addUpdateListener { background.alpha = it.animatedValue as Int }
            start()
        }
        card.animate().translationX(-w).alpha(0.3f).setDuration(420L)
            .setInterpolator(android.view.animation.AccelerateInterpolator(1.5f))
            .withEndAction { end() }.start()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean {
        lastTouch = System.currentTimeMillis()
        return super.onInterceptTouchEvent(ev)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        h.removeCallbacksAndMessages(null)
    }

    private fun press(k: Int) {
        lastTouch = System.currentTimeMillis()
        Tv.key(k)
    }

    private fun btn(icon: String, size: Int, act: () -> Unit): IconBtn {
        val b = IconBtn(ctx, icon, accent)
        b.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    (v as IconBtn).pressedNow = true
                    v.invalidate()
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    lastTouch = System.currentTimeMillis()
                    act()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    (v as IconBtn).pressedNow = false
                    v.invalidate()
                }
            }
            true
        }
        b.layoutParams = LinearLayout.LayoutParams(dp(size), dp(size)).apply { setMargins(dp(7), dp(7), dp(7), dp(7)) }
        return b
    }

    private fun refresh() {
        val paired = Tv.paired
        title.text = "📺 " + (if (Tv.tvName.isNotEmpty()) Tv.tvName else "Televizor pulti")
        sub.text = if (paired) Tv.status + (if (Tv.volLevel >= 0) "  ·  ovoz " + Tv.volPercent() else "") +
            (if (State.assistStatus.startsWith("tayyor")) "  ·  🎙 «Tivi» deb chaqiring" else "")
            else "Televizor hali ulanmagan"
        if (shownPaired != paired) {
            shownPaired = paired
            body.removeAllViews()
            if (paired) buildControls() else buildPairing()
        }
        if (!paired) refreshPairing()
    }

    private fun buildControls() {
        val land = resources.displayMetrics.widthPixels > resources.displayMetrics.heightPixels
        val screenH = resources.displayMetrics.heightPixels / dens
        val screenW = resources.displayMetrics.widthPixels / dens
        var bs: Int
        var dpad: Int
        if (land) {
            val availH = screenH - 110f
            val availW = screenW - 70f
            var b = min(84f, availH * 0.26f)
            var d = min(300f, availH - b * 0.85f - 22f)
            val need = 4.7f * b + d + 102f
            if (need > availW) {
                val k = availW / need
                b *= k
                d *= k
            }
            bs = b.toInt()
            dpad = d.toInt()
        } else {
            dpad = min(screenW * 0.68f, 300f).toInt()
            bs = min(80f, (screenW - 60f) / 6.2f).toInt()
        }
        val ms = (bs * 0.85f).toInt()
        val rockW = (bs * 0.95f).toInt()
        val rockH = if (land) dpad else (bs * 2.3f).toInt()

        val grid = LinearLayout(ctx)
        grid.orientation = LinearLayout.VERTICAL
        val r1 = LinearLayout(ctx)
        r1.addView(btn("power", bs) { press(Tv.KEY_POWER) })
        r1.addView(btn("menu", bs) { press(Tv.KEY_MENU) })
        val r2 = LinearLayout(ctx)
        r2.addView(btn("back", bs) { press(Tv.KEY_BACK) })
        r2.addView(btn("home", bs) { press(Tv.KEY_HOME) })
        val r3 = LinearLayout(ctx)
        r3.addView(btn("yt", bs) { lastTouch = System.currentTimeMillis(); Tv.openLink("https://www.youtube.com") })
        r3.addView(btn("tv", bs) { press(Tv.KEY_TV) })
        grid.addView(r1)
        grid.addView(r2)
        grid.addView(r3)

        val pad = DpadView(ctx, accent) { k -> press(k) }
        // Multimedia: orqaga o'tkazish, ijro/pauza, oldinga o'tkazish
        val media = LinearLayout(ctx)
        media.gravity = Gravity.CENTER
        media.addView(btn("rew", ms) { press(Tv.KEY_REWIND) })
        media.addView(btn("pp", ms) { press(Tv.KEY_PLAY_PAUSE) })
        media.addView(btn("ff", ms) { press(Tv.KEY_FFWD) })
        val center = LinearLayout(ctx)
        center.orientation = LinearLayout.VERTICAL
        center.gravity = Gravity.CENTER_HORIZONTAL
        center.addView(pad, LinearLayout.LayoutParams(dp(dpad), dp(dpad)))
        center.addView(media)

        val rock = LinearLayout(ctx)
        rock.orientation = LinearLayout.HORIZONTAL
        rock.gravity = Gravity.CENTER_VERTICAL
        val vol = RockerView(ctx, "OVOZ", accent, Tv.KEY_VOL_UP, Tv.KEY_VOL_DOWN) { k -> press(k) }
        val ch = RockerView(ctx, "KANAL", accent, Tv.KEY_CH_UP, Tv.KEY_CH_DOWN) { k -> press(k) }
        rock.addView(vol, LinearLayout.LayoutParams(dp(rockW), dp(rockH)).apply { setMargins(dp(8), 0, dp(8), 0) })
        val mid = LinearLayout(ctx)
        mid.orientation = LinearLayout.VERTICAL
        mid.gravity = Gravity.CENTER
        mid.addView(btn("mute", (bs * 0.8f).toInt()) { press(Tv.KEY_MUTE) })
        rock.addView(mid)
        rock.addView(ch, LinearLayout.LayoutParams(dp(rockW), dp(rockH)).apply { setMargins(dp(8), 0, dp(8), 0) })

        val wrap = LinearLayout(ctx)
        wrap.gravity = Gravity.CENTER
        if (land) {
            wrap.orientation = LinearLayout.HORIZONTAL
            wrap.addView(grid)
            wrap.addView(center, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { setMargins(dp(14), 0, dp(14), 0) })
            wrap.addView(rock)
        } else {
            wrap.orientation = LinearLayout.VERTICAL
            wrap.addView(center, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })
            val row = LinearLayout(ctx)
            row.gravity = Gravity.CENTER
            row.addView(grid)
            row.addView(rock)
            wrap.addView(row)
        }
        body.addView(wrap, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
    }

    // ---------------- Ulash oynasi ----------------

    private fun bigBtn(text: String, act: () -> Unit): TextView {
        val t = TextView(ctx)
        t.text = text
        t.setTextColor(0xFFFFFFFF.toInt())
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        t.gravity = Gravity.CENTER
        t.setPadding(dp(18), dp(14), dp(18), dp(14))
        t.background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(0xFF262A34.toInt())
            setStroke(dp(1), Util.withAlpha(accent, 0x77))
        }
        t.setOnClickListener { lastTouch = System.currentTimeMillis(); act() }
        return t
    }

    private fun buildPairing() {
        val sc = ScrollView(ctx)
        val box = LinearLayout(ctx)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(4), dp(4), dp(4), dp(4))
        pairBox = box
        val info = TextView(ctx)
        info.setTextColor(0xFFCDD3DE.toInt())
        info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        info.text = "Televizor va soat bitta Wi-Fi'ga ulangan bo'lsin. Televizorni yoqing va «Qidirish»ni bosing."
        box.addView(info)
        val msg = TextView(ctx)
        msg.setTextColor(accent)
        msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        msg.setPadding(0, dp(10), 0, dp(6))
        pairMsgTv = msg
        box.addView(msg)
        box.addView(bigBtn("🔍  Televizorni qidirish") {
            Tv.pairMsg = "Qidirilmoqda (6 soniya)…"
            Tv.pairStage = 0
            Tv.discover {
                Tv.pairMsg = if (Tv.found.isEmpty()) "Televizor topilmadi. IP manzilni qo'lda kiriting (televizor sozlamalari → Tarmoq)." else "Televizoringizni tanlang:"
                lastFound = -1
            }
        }, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        val fb = LinearLayout(ctx)
        fb.orientation = LinearLayout.VERTICAL
        foundBox = fb
        box.addView(fb)
        // qo'lda IP
        val ipRow = LinearLayout(ctx)
        ipRow.gravity = Gravity.CENTER_VERTICAL
        val ip = EditText(ctx)
        ip.hint = "IP: 192.168.1.50"
        ip.setTextColor(0xFFFFFFFF.toInt())
        ip.setHintTextColor(0xFF6B7385.toInt())
        ip.inputType = InputType.TYPE_CLASS_TEXT
        ip.setSingleLine(true)
        ipRow.addView(ip, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        ipRow.addView(bigBtn("Ulash") {
            val a = ip.text.toString().trim()
            if (a.isNotEmpty()) Tv.startPairing(a, "Televizor")
        })
        box.addView(ipRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        // kod
        val cr = LinearLayout(ctx)
        cr.gravity = Gravity.CENTER_VERTICAL
        val code = EditText(ctx)
        code.hint = "Kod: A1B2C3"
        code.setTextColor(0xFFFFFFFF.toInt())
        code.setHintTextColor(0xFF6B7385.toInt())
        code.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        code.filters = arrayOf(InputFilter.LengthFilter(6), InputFilter.AllCaps())
        code.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        code.setSingleLine(true)
        cr.addView(code, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        cr.addView(bigBtn("Tasdiqlash") { Tv.submitCode(code.text.toString()) })
        cr.visibility = View.GONE
        codeRow = cr
        box.addView(cr, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        sc.addView(box)
        val w = min(resources.displayMetrics.widthPixels - dp(60), dp(520))
        val hgt = min(resources.displayMetrics.heightPixels - dp(130), dp(420))
        body.addView(sc, FrameLayout.LayoutParams(w, hgt))
    }

    private fun refreshPairing() {
        pairMsgTv?.text = Tv.pairMsg
        if (Tv.pairStage != lastStage) {
            lastStage = Tv.pairStage
            codeRow?.visibility = if (Tv.pairStage == 2) View.VISIBLE else View.GONE
        }
        val fb = foundBox ?: return
        if (Tv.found.size != lastFound) {
            lastFound = Tv.found.size
            fb.removeAllViews()
            for (f in Tv.found) {
                fb.addView(bigBtn("📺  " + f.first + "  (" + f.second + ")") { Tv.startPairing(f.second, f.first) },
                    LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
            }
        }
    }
}

/** Yordamchi tinglayotganda: nurli doira, to'lqinlanayotgan halqalar va ovoz ustunchalari */
class ListenView(ctx: Context) : View(ctx) {
    var accent: Int = Util.colors[0]
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bars = FloatArray(28)
    private var lvl = 0f

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f) return
        val t = android.os.SystemClock.uptimeMillis() / 1000f
        lvl += (State.micLevel - lvl) * 0.35f
        val cx = w / 2f
        val cy = h * 0.42f
        val r = min(w, h) * 0.16f
        // to'lqin halqalari
        p.style = Paint.Style.STROKE
        for (k in 0 until 3) {
            val ph = ((t * 0.7f + k / 3f) % 1f)
            p.strokeWidth = r * 0.06f
            p.color = accent
            p.alpha = ((1f - ph) * 150).toInt()
            c.drawCircle(cx, cy, r * (1f + ph * 1.3f), p)
        }
        // nur
        p.style = Paint.Style.FILL
        p.color = accent
        p.alpha = (60 + lvl * 120).toInt().coerceAtMost(200)
        c.drawCircle(cx, cy, r * (1.15f + lvl * 0.35f), p)
        p.alpha = 255
        p.shader = android.graphics.RadialGradient(cx - r * 0.3f, cy - r * 0.3f, r * 1.3f,
            Util.mix(accent, 0xFFFFFFFF.toInt(), 0.55f), Util.mix(accent, 0xFF000000.toInt(), 0.25f),
            android.graphics.Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r * (1f + lvl * 0.12f), p)
        p.shader = null
        // mikrofon belgisi
        p.color = 0xFFFFFFFF.toInt()
        p.style = Paint.Style.STROKE
        p.strokeWidth = r * 0.09f
        p.strokeCap = Paint.Cap.ROUND
        val u = r * 0.32f
        val rr = RectF(cx - u * 0.55f, cy - u * 1.3f, cx + u * 0.55f, cy + u * 0.35f)
        c.drawRoundRect(rr, u * 0.55f, u * 0.55f, p)
        rr.set(cx - u, cy - u * 0.6f, cx + u, cy + u * 0.85f)
        c.drawArc(rr, 0f, 180f, false, p)
        c.drawLine(cx, cy + u * 0.85f, cx, cy + u * 1.35f, p)
        // ovoz ustunchalari
        p.style = Paint.Style.FILL
        p.strokeCap = Paint.Cap.ROUND
        val bw = w * 0.012f
        val gap = w * 0.022f
        val total = bars.size * gap
        val y0 = cy + r * 2.25f
        for (i in bars.indices) {
            val target = (0.15f + lvl * (0.5f + 0.5f * kotlin.math.sin(t * 9f + i * 0.9f).toFloat())) *
                (1f - kotlin.math.abs(i - bars.size / 2f) / (bars.size * 0.75f))
            bars[i] += (target - bars[i]) * 0.4f
            val bh = h * 0.12f * bars[i].coerceIn(0.05f, 1f)
            p.color = accent
            p.alpha = 220
            val x = cx - total / 2f + i * gap
            val rect = RectF(x - bw / 2f, y0 - bh, x + bw / 2f, y0 + bh)
            c.drawRoundRect(rect, bw / 2f, bw / 2f, p)
        }
        if (visibility == VISIBLE) postInvalidateDelayed(33L)
    }
}
