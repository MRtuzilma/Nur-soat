package uz.nursoat

import android.Manifest
import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.SuperscriptSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar
import java.util.Locale
import java.util.Random
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private val h = Handler(Looper.getMainLooper())
    private val rnd = Random()

    private lateinit var root: FrameLayout
    private lateinit var glowBg: View
    private lateinit var amb: AmbientView
    private lateinit var slide: FrameLayout
    private lateinit var slideTime: TextView
    private var slideShown = false
    private var slidePauseUntil = 0L
    private var slideNextAt = 0L
    private var slideIdx = 0
    private var slideFiles: List<java.io.File> = emptyList()
    private var slideAlbumVer = -1
    private var slideCur: View? = null
    private lateinit var clock: GlowClockView
    private lateinit var flip: FlipClockView
    private lateinit var decorWeb: DecorWeb
    private lateinit var bgImg: ImageView
    private lateinit var bgDim: View
    private var bgVer = -1
    private var bgOn = false
    private var decorMode = false
    private lateinit var dateTv: TextView
    private lateinit var bottomRow: LinearLayout
    private lateinit var sepTv: TextView
    private lateinit var camTv: TextView
    private var camAsked = false
    private lateinit var gear: TextView
    private lateinit var appsBtn: TextView
    private lateinit var fp: RemoteIconView
    private lateinit var fpVid: FingerprintView
    private lateinit var wxBtn: FrameLayout
    private lateinit var wxIcon: ImageView
    private var wxIconCode = -999
    private var pult: PultPanel? = null
    private lateinit var recTv: TextView
    private lateinit var ipTv: TextView
    private lateinit var pray: LinearLayout
    private lateinit var prayIcon: ImageView
    private lateinit var prayName: TextView
    private var prayDim = 0x99FFFFFF.toInt()
    private var prayHi = 0xFFFFFFFF.toInt()
    private var heatBtn: TextView? = null
    private lateinit var prayUntil: TextView
    private var seenVersion = -1

    // Ob-havo oynasi
    private lateinit var card: LinearLayout
    private lateinit var cTop: LinearLayout
    private lateinit var cIconBox: FrameLayout
    private lateinit var cGlow: View
    private lateinit var cIcon: ImageView
    private lateinit var cRight: LinearLayout
    private lateinit var cTemp: TextView
    private lateinit var cDesc: TextView
    private lateinit var cClock: TextView
    private lateinit var cAdvice: TextView
    private var cardNum = "0"
    private var cardGlow = 0xFFFFB347.toInt()
    private val cardAnims = ArrayList<Animator>()

    // Umumiy xabar oynasi
    private lateinit var ev: LinearLayout
    private lateinit var evGlow: View
    private lateinit var evIcon: ImageView
    private lateinit var evBox: FrameLayout
    private lateinit var evTitle: TextView
    private lateinit var evSub: TextView
    private var evShown = false
    private var evSeq = -1

    private lateinit var bedLayer: FrameLayout
    private lateinit var duaLayer: FrameLayout
    private lateinit var duaTitle: TextView
    private lateinit var duaAr: TextView
    private lateinit var duaLat: TextView
    private lateinit var duaMean: TextView
    private var duaShown = 0
    private lateinit var heatLayer: FrameLayout
    private lateinit var heatTv: TextView

    private var accent = Util.colors[0]
    private var brightness = -1f
    private var lastMinute = -1
    private var keepOn = true
    private var cardShown = false

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private val tick = object : Runnable {
        override fun run() {
            try { update() } catch (e: Exception) { }
            h.postDelayed(this, 1000L - System.currentTimeMillis() % 1000L + 5L)
        }
    }
    private val hideGear = Runnable {
        gear.visibility = View.GONE
        appsBtn.visibility = View.GONE
        ipTv.visibility = View.GONE
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_FULLSCREEN
        )
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        buildUi()
        setContentView(root)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        applyPrefs()
        ClockService.start(this, null)
        hideBars()
        // Telegram sozlangan bo'lsa — kamera ruxsatini so'rash
        if (!camAsked && prefs.tgToken.isNotEmpty() && Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
        ) {
            camAsked = true
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 2)
        }
        h.removeCallbacks(tick)
        h.post(tick)
    }

    override fun onPause() {
        h.removeCallbacks(tick)
        decorWeb.pauseAnim()
        super.onPause()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        root.post { applyPrefs() }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    @Suppress("DEPRECATION")
    private fun hideBars() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
    }

    private fun dp(v: Int): Int = Util.dp(this, v)

    private fun tv(sp: Float, color: Int, family: String = "sans-serif-light"): TextView {
        val t = TextView(this)
        t.textSize = sp
        t.setTextColor(color)
        t.typeface = Typeface.create(family, Typeface.NORMAL)
        t.includeFontPadding = false
        return t
    }

    private fun lp(w: Int, h: Int): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h)

    // ---------------- Ekran tuzilishi ----------------

    private fun buildUi() {
        root = FrameLayout(this)
        root.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFF081022.toInt(), 0xFF03050A.toInt())
        )

        glowBg = View(this)
        root.addView(glowBg, FrameLayout.LayoutParams(MATCH, MATCH))

        // Telegram orqali yuborilgan surat — soat orqasida fon
        bgImg = ImageView(this)
        bgImg.scaleType = ImageView.ScaleType.CENTER_CROP
        bgImg.visibility = View.GONE
        root.addView(bgImg, FrameLayout.LayoutParams(MATCH, MATCH))
        bgDim = View(this)
        bgDim.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x66000000, 0x88000000.toInt(), 0xCC000000.toInt()))
        bgDim.visibility = View.GONE
        root.addView(bgDim, FrameLayout.LayoutParams(MATCH, MATCH))

        // Bayram bezaklari (jonli rasm sahifasi)
        decorWeb = DecorWeb(this)
        decorWeb.visibility = View.GONE
        root.addView(decorWeb, FrameLayout.LayoutParams(MATCH, MATCH))

        // Jonli fon (qor, yomg'ir, tungi osmon)
        amb = AmbientView(this)
        root.addView(amb, FrameLayout.LayoutParams(MATCH, MATCH))

        // Faqat soat — butun ekran bo'ylab
        clock = GlowClockView(this)
        root.addView(clock, FrameLayout.LayoutParams(MATCH, MATCH).apply {
            setMargins(dp(10), dp(10), dp(10), dp(44))
        })
        // «4f» varaqli soat
        flip = FlipClockView(this)
        flip.visibility = View.GONE
        root.addView(flip, FrameLayout.LayoutParams(MATCH, MATCH).apply {
            setMargins(dp(10), dp(10), dp(10), dp(44))
        })

        // Namoz: sana qatorida, soat ostida (soatga xalaqit bermaydi)
        pray = LinearLayout(this)
        pray.orientation = LinearLayout.HORIZONTAL
        pray.gravity = Gravity.CENTER_VERTICAL
        prayIcon = ImageView(this)
        prayIcon.scaleType = ImageView.ScaleType.FIT_CENTER
        pray.addView(prayIcon, lp(dp(24), dp(24)))
        prayName = tv(20f, Util.colors[0], "sans-serif-light")
        prayName.letterSpacing = 0.03f
        prayName.includeFontPadding = false
        pray.addView(prayName, lp(WRAP, WRAP).apply { leftMargin = dp(8) })
        pray.setPadding(dp(12), dp(5), dp(16), dp(5))
        prayUntil = tv(12f, 0x00FFFFFF)
        pray.visibility = View.GONE

        // Soat ostida kichik sana — soat rangida, nursiz
        dateTv = tv(20f, Util.colors[0], "sans-serif-light")
        dateTv.letterSpacing = 0.08f
        dateTv.gravity = Gravity.CENTER
        bottomRow = LinearLayout(this)
        bottomRow.orientation = LinearLayout.HORIZONTAL
        bottomRow.gravity = Gravity.CENTER_VERTICAL
        bottomRow.addView(dateTv, lp(WRAP, WRAP))
        sepTv = tv(20f, Util.colors[0], "sans-serif-light")
        sepTv.text = "    "
        sepTv.visibility = View.GONE
        bottomRow.addView(sepTv, lp(WRAP, WRAP))
        bottomRow.addView(pray, lp(WRAP, WRAP))
        root.addView(bottomRow, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            setMargins(dp(10), dp(4), dp(10), dp(14))
        })

        // Oila suratlari slayd-shousi (soat ustida, xabar oynalari ostida)
        slide = FrameLayout(this)
        slide.setBackgroundColor(0xFF000000.toInt())
        slide.visibility = View.GONE
        slideTime = tv(34f, 0xFFFFFFFF.toInt(), "sans-serif-light")
        slideTime.setShadowLayer(dp(8).toFloat(), 0f, 0f, 0xCC000000.toInt())
        slideTime.gravity = Gravity.END
        slide.addView(slideTime, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.END).apply {
            setMargins(dp(16), dp(16), dp(22), dp(16))
        })
        slide.setOnClickListener {
            // Bosilsa — 10 daqiqaga soatga qaytadi
            slidePauseUntil = System.currentTimeMillis() + 10 * 60 * 1000L
            hideSlide()
        }
        root.addView(slide, FrameLayout.LayoutParams(MATCH, MATCH))

        card = buildCard()
        root.addView(card, FrameLayout.LayoutParams(MATCH, MATCH))

        ev = buildEvent()
        root.addView(ev, FrameLayout.LayoutParams(MATCH, MATCH))

        duaLayer = buildDua()
        root.addView(duaLayer, FrameLayout.LayoutParams(MATCH, MATCH))

        bedLayer = buildBed()
        root.addView(bedLayer, FrameLayout.LayoutParams(MATCH, MATCH))

        heatLayer = buildHeat()
        root.addView(heatLayer, FrameLayout.LayoutParams(MATCH, MATCH))

        gear = tv(15f, 0xFFFFFFFF.toInt(), "sans-serif")
        gear.text = "⚙  Sozlamalar"
        gear.setPadding(dp(16), dp(10), dp(16), dp(10))
        gear.background = GradientDrawable().apply {
            cornerRadius = dp(22).toFloat()
            setColor(0x33FFFFFF)
            setStroke(dp(1), 0x44FFFFFF)
        }
        gear.visibility = View.GONE
        gear.setOnClickListener { openSettings() }
        root.addView(gear, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.END).apply {
            setMargins(dp(12), dp(12), dp(12), dp(12))
        })

        // Launcher: boshqa ilovalarni ochish
        appsBtn = tv(15f, 0xFFFFFFFF.toInt(), "sans-serif")
        appsBtn.text = "\u25A6  Ilovalar"
        appsBtn.setPadding(dp(16), dp(10), dp(16), dp(10))
        appsBtn.background = GradientDrawable().apply {
            cornerRadius = dp(22).toFloat()
            setColor(0x33FFFFFF)
            setStroke(dp(1), 0x44FFFFFF)
        }
        appsBtn.visibility = View.GONE
        appsBtn.setOnClickListener { startActivity(Intent(this, AppsActivity::class.java)) }
        root.addView(appsBtn, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.START).apply {
            setMargins(dp(12), dp(12), dp(12), dp(12))
        })

        ipTv = tv(15f, 0xDDFFFFFF.toInt(), "sans-serif")
        ipTv.gravity = Gravity.CENTER
        ipTv.setPadding(dp(16), dp(10), dp(16), dp(10))
        ipTv.background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(0x33000000)
        }
        ipTv.visibility = View.GONE
        root.addView(ipTv, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            setMargins(dp(12), dp(12), dp(12), dp(14))
        })

        // Kamera ishlayotganini ko'rsatuvchi belgi (uydagilar bilib tursin)
        camTv = tv(13f, 0xFFFF6B6B.toInt(), "sans-serif-medium")
        camTv.text = "\u25CF Kamera"
        camTv.visibility = View.GONE
        root.addView(camTv, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.END).apply {
            setMargins(dp(12), dp(12), dp(16), dp(14))
        })

        // Chap pastda pult belgisi: bosilsa televizor pulti ochiladi
        fp = RemoteIconView(this)
        fp.alpha = 0.85f
        fp.setOnClickListener {
            fp.animate().scaleX(0.85f).scaleY(0.85f).setDuration(110L).withEndAction {
                fp.animate().scaleX(1f).scaleY(1f).setDuration(150L).start()
            }.start()
            showPult()
        }
        root.addView(fp, FrameLayout.LayoutParams(dp(72), dp(72), Gravity.BOTTOM or Gravity.START).apply {
            setMargins(dp(14), dp(10), dp(10), dp(12))
        })

        // Pult ustida barmoq izi tugmasi: 15 soniyalik video Telegram'ga
        fpVid = FingerprintView(this)
        fpVid.alpha = 0.8f
        fpVid.setOnClickListener {
            if (prefs.tgOwner == 0L || prefs.tgToken.isEmpty()) {
                android.widget.Toast.makeText(this, "Telegram ulanmagan (Sozlamalar → Telegram)", android.widget.Toast.LENGTH_LONG).show()
            } else if (State.recUntil <= System.currentTimeMillis()) {
                fpVid.animate().scaleX(0.85f).scaleY(0.85f).setDuration(120L).withEndAction {
                    fpVid.animate().scaleX(1f).scaleY(1f).setDuration(160L).start()
                }.start()
                val i = Intent(this, ClockService::class.java)
                i.setAction(ClockService.ACT_DO)
                i.putExtra("a", "fpvideo")
                try {
                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
                } catch (e: Exception) { }
                android.widget.Toast.makeText(this, "\uD83C\uDFA5 15 soniya video yozilmoqda — keyin Telegram'ga yuboriladi", android.widget.Toast.LENGTH_LONG).show()
            }
        }
        root.addView(fpVid, FrameLayout.LayoutParams(dp(64), dp(64), Gravity.BOTTOM or Gravity.START).apply {
            setMargins(dp(18), dp(10), dp(10), dp(96))
        })

        // Barmoq izi ustida ob-havo tugmasi: bosilsa ob-havo oynasi ochiladi
        wxBtn = FrameLayout(this)
        wxBtn.alpha = 0.85f
        wxIcon = ImageView(this)
        wxIcon.setImageResource(R.drawable.w_sun)
        wxBtn.addView(wxIcon, FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER))
        wxBtn.setOnClickListener {
            wxBtn.animate().scaleX(0.85f).scaleY(0.85f).setDuration(110L).withEndAction {
                wxBtn.animate().scaleX(1f).scaleY(1f).setDuration(150L).start()
            }.start()
            if (State.weather != null) {
                State.cardUntil = System.currentTimeMillis() + State.CARD_MS
            } else {
                android.widget.Toast.makeText(this, "Ob-havo hali yuklanmadi — internetni tekshiring", android.widget.Toast.LENGTH_LONG).show()
            }
        }
        root.addView(wxBtn, FrameLayout.LayoutParams(dp(64), dp(64), Gravity.BOTTOM or Gravity.START).apply {
            setMargins(dp(18), dp(10), dp(10), dp(172))
        })
        recTv = tv(16f, 0xFFFF5A5A.toInt(), "sans-serif-medium")
        recTv.visibility = View.GONE
        root.addView(recTv, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START).apply {
            setMargins(dp(90), dp(10), dp(10), dp(190))
        })

        root.setOnClickListener { showGear() }
        root.setOnLongClickListener { openSettings(); true }
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun showGear() {
        gear.visibility = View.VISIBLE
        appsBtn.visibility = View.VISIBLE
        if (prefs.remoteOn) {
            ipTv.text = "Boshqa telefondan sozlash:  " + RemoteServer.address() + "   ·   PIN: " + prefs.pin
            ipTv.visibility = View.VISIBLE
        }
        h.removeCallbacks(hideGear)
        h.postDelayed(hideGear, 6000L)
    }

    private fun buildCard(): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.gravity = Gravity.CENTER
        l.setPadding(dp(20), dp(12), dp(20), dp(12))

        // Ob-havo ko'rsatilganda ham soat kichikroq bo'lib ko'rinib turadi
        cClock = tv(54f, 0xFFFFFFFF.toInt(), "sans-serif-thin")
        cClock.gravity = Gravity.CENTER
        cClock.letterSpacing = 0.04f
        l.addView(cClock, lp(WRAP, WRAP).apply { bottomMargin = dp(2) })

        cTop = LinearLayout(this)
        cTop.gravity = Gravity.CENTER

        // 3D belgi va uning orqasidagi nur
        cIconBox = FrameLayout(this)
        cGlow = View(this)
        cIconBox.addView(cGlow, FrameLayout.LayoutParams(MATCH, MATCH))
        cIcon = ImageView(this)
        cIcon.scaleType = ImageView.ScaleType.FIT_CENTER
        cIconBox.addView(cIcon, FrameLayout.LayoutParams(MATCH, MATCH))
        cTop.addView(cIconBox, lp(dp(160), dp(160)))

        cRight = LinearLayout(this)
        cRight.orientation = LinearLayout.VERTICAL
        cRight.gravity = Gravity.CENTER
        cTemp = tv(120f, 0xFFFFFFFF.toInt(), "sans-serif-light")
        cTemp.gravity = Gravity.CENTER
        cRight.addView(cTemp, lp(WRAP, WRAP))
        cDesc = tv(28f, 0xF2FFFFFF.toInt(), "sans-serif")
        cDesc.gravity = Gravity.CENTER
        cRight.addView(cDesc, lp(WRAP, WRAP))
        cTop.addView(cRight, lp(WRAP, WRAP))
        l.addView(cTop, lp(WRAP, WRAP))

        cAdvice = tv(22f, 0xFFFFFFFF.toInt(), "sans-serif")
        cAdvice.gravity = Gravity.CENTER
        cAdvice.setLineSpacing(0f, 1.15f)
        cAdvice.setPadding(dp(18), dp(10), dp(18), dp(10))
        l.addView(cAdvice, lp(WRAP, WRAP))

        l.alpha = 0f
        l.visibility = View.GONE
        l.setOnClickListener { State.cardUntil = 0L }
        return l
    }

    private fun buildEvent(): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.gravity = Gravity.CENTER
        l.setPadding(dp(20), dp(12), dp(20), dp(12))
        evBox = FrameLayout(this)
        evGlow = View(this)
        evBox.addView(evGlow, FrameLayout.LayoutParams(MATCH, MATCH))
        evIcon = ImageView(this)
        evIcon.scaleType = ImageView.ScaleType.FIT_CENTER
        evBox.addView(evIcon, FrameLayout.LayoutParams(MATCH, MATCH))
        l.addView(evBox, lp(dp(150), dp(150)))
        evTitle = tv(56f, 0xFFFFFFFF.toInt(), "sans-serif-light")
        evTitle.gravity = Gravity.CENTER
        l.addView(evTitle, lp(WRAP, WRAP).apply { topMargin = dp(6) })
        evSub = tv(22f, 0xFFFFFFFF.toInt(), "sans-serif")
        evSub.gravity = Gravity.CENTER
        evSub.setLineSpacing(0f, 1.2f)
        evSub.setPadding(dp(18), dp(10), dp(18), dp(10))
        l.addView(evSub, lp(WRAP, WRAP).apply { topMargin = dp(10) })
        l.alpha = 0f
        l.visibility = View.GONE
        l.setOnClickListener { State.eventUntil = 0L }
        return l
    }

    private fun fillEvent() {
        val glow = State.eventGlow
        val dm = resources.displayMetrics
        val w = (if (root.width > 0) root.width else dm.widthPixels).toFloat()
        val h = (if (root.height > 0) root.height else dm.heightPixels).toFloat()
        val land = w >= h
        ev.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Util.mix(0xFF0A1226.toInt(), glow, 0.18f), 0xFF05070D.toInt())
        )
        val icon = (if (land) h * 0.34f else w * 0.42f).toInt()
        val ilp = evBox.layoutParams as LinearLayout.LayoutParams
        ilp.width = icon
        ilp.height = icon
        evBox.layoutParams = ilp
        val g = GradientDrawable()
        g.gradientType = GradientDrawable.RADIAL_GRADIENT
        g.colors = intArrayOf(Util.withAlpha(glow, 0x66), Util.withAlpha(glow, 0))
        g.gradientRadius = icon * 0.6f
        evGlow.background = g
        if (State.eventIcon != 0) evIcon.setImageResource(State.eventIcon)
        evTitle.text = State.eventTitle
        evTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, if (land) h * 0.15f else w * 0.11f)
        evTitle.setShadowLayer(dp(14).toFloat(), 0f, 0f, Util.withAlpha(glow, 0x99))
        evSub.text = State.eventSub
        evSub.setTextSize(TypedValue.COMPLEX_UNIT_PX, if (land) h * 0.055f else w * 0.048f)
        evSub.setTextColor(Util.mix(glow, 0xFFFFFFFF.toInt(), 0.6f))
        evSub.background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(0x14FFFFFF)
            setStroke(dp(1), Util.withAlpha(glow, 0x40))
        }
    }

    /** Og'iz ochish / yopish duosi — soat o'rniga yarim daqiqa ko'rinadi */
    private fun buildDua(): FrameLayout {
        val f = FrameLayout(this)
        f.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFF07122A.toInt(), 0xFF040814.toInt(), 0xFF0B0A06.toInt()))
        f.addView(StarsView(this), FrameLayout.LayoutParams(MATCH, MATCH))
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.gravity = Gravity.CENTER
        l.setPadding(dp(28), dp(10), dp(28), dp(10))
        duaTitle = tv(30f, 0xFFF3D98C.toInt(), "serif")
        duaTitle.gravity = Gravity.CENTER
        duaTitle.setShadowLayer(dp(12).toFloat(), 0f, 0f, 0x99F3D98C.toInt())
        l.addView(duaTitle, lp(WRAP, WRAP))
        val line = View(this)
        line.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0x00C9A85A, 0xCCC9A85A.toInt(), 0x00C9A85A))
        l.addView(line, lp(dp(220), dp(1)).apply { topMargin = dp(8); bottomMargin = dp(10) })
        duaAr = tv(30f, 0xFFFFFFFF.toInt(), "serif")
        duaAr.gravity = Gravity.CENTER
        duaAr.setLineSpacing(0f, 1.25f)
        if (Build.VERSION.SDK_INT >= 17) duaAr.textDirection = View.TEXT_DIRECTION_RTL
        l.addView(duaAr, lp(MATCH, WRAP))
        duaLat = tv(20f, 0xFFFFE9B8.toInt(), "serif")
        duaLat.gravity = Gravity.CENTER
        duaLat.setTypeface(Typeface.create("serif", Typeface.ITALIC))
        l.addView(duaLat, lp(MATCH, WRAP).apply { topMargin = dp(10) })
        duaMean = tv(16f, 0xFFB9C2D6.toInt(), "sans-serif-light")
        duaMean.gravity = Gravity.CENTER
        l.addView(duaMean, lp(MATCH, WRAP).apply { topMargin = dp(8) })
        f.addView(l, FrameLayout.LayoutParams(MATCH, MATCH))
        f.visibility = View.GONE
        f.setOnClickListener { State.duaUntil = 0L }
        return f
    }

    private fun fillDua(kind: Int) {
        val d = if (kind == 1) Uz.DUA_SAHAR else Uz.DUA_IFTOR
        duaTitle.text = (if (kind == 1) "Og'iz yopish duosi" else "Og'iz ochish duosi") + "  ·  " + State.duaTime
        duaAr.text = d[0]
        duaLat.text = d[1]
        duaMean.text = d[2]
        val dm = resources.displayMetrics
        val w = (if (root.width > 0) root.width else dm.widthPixels).toFloat()
        val h = (if (root.height > 0) root.height else dm.heightPixels).toFloat()
        val land = w >= h
        // matnlar ekranga sig'adigan o'lchamda
        val k = if (land) h else w * 1.25f
        duaTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, k * 0.075f)
        duaAr.setTextSize(TypedValue.COMPLEX_UNIT_PX, k * (if (land) 0.072f else 0.068f))
        duaLat.setTextSize(TypedValue.COMPLEX_UNIT_PX, k * 0.050f)
        duaMean.setTextSize(TypedValue.COMPLEX_UNIT_PX, k * 0.040f)
    }

    private fun buildBed(): FrameLayout {
        val f = FrameLayout(this)
        f.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFF0A0F2E.toInt(), 0xFF1B1140.toInt())
        )
        f.addView(StarsView(this), FrameLayout.LayoutParams(MATCH, MATCH))
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.gravity = Gravity.CENTER
        l.setPadding(dp(20), dp(20), dp(20), dp(20))
        val moon = ImageView(this)
        moon.setImageResource(R.drawable.w_moon)
        l.addView(moon, lp(dp(150), dp(150)))
        val t1 = tv(36f, 0xFFFFE7A8.toInt(), "sans-serif-medium")
        t1.text = "BOLALAR,\nUXLASH VAQTI BO'LDI!"
        t1.gravity = Gravity.CENTER
        t1.setShadowLayer(dp(14).toFloat(), 0f, 0f, 0xFFFFC44D.toInt())
        t1.setLineSpacing(dp(6).toFloat(), 1f)
        l.addView(t1, lp(WRAP, WRAP).apply { topMargin = dp(18) })
        val t2 = tv(30f, 0xFFFFFFFF.toInt(), "sans-serif")
        t2.text = "ENDI UXLANG"
        t2.letterSpacing = 0.12f
        t2.setShadowLayer(dp(12).toFloat(), 0f, 0f, 0xFF8FA8FF.toInt())
        l.addView(t2, lp(WRAP, WRAP).apply { topMargin = dp(16) })
        val t3 = tv(18f, 0xAAFFFFFF.toInt())
        t3.text = "Shirin tushlar!"
        l.addView(t3, lp(WRAP, WRAP).apply { topMargin = dp(14) })
        f.addView(l, FrameLayout.LayoutParams(MATCH, MATCH))
        f.visibility = View.GONE
        f.setOnClickListener {
            State.bedtimeUntil = 0L
            f.visibility = View.GONE
        }
        return f
    }

    private fun buildHeat(): FrameLayout {
        val f = FrameLayout(this)
        f.setBackgroundColor(0xFF000000.toInt())
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.gravity = Gravity.CENTER
        heatTv = tv(20f, 0xFFFF8A6B.toInt(), "sans-serif")
        heatTv.gravity = Gravity.CENTER
        heatTv.setLineSpacing(0f, 1.2f)
        l.addView(heatTv, lp(WRAP, WRAP))
        val b = tv(17f, 0xFFFFFFFF.toInt(), "sans-serif")
        b.text = "\u2699  Sozlamalar"
        b.setPadding(dp(20), dp(12), dp(20), dp(12))
        b.background = GradientDrawable().apply {
            cornerRadius = dp(22).toFloat()
            setColor(0x33FFFFFF)
            setStroke(dp(1), 0x55FFFFFF)
        }
        b.setOnClickListener { openSettings() }
        heatBtn = b
        l.addView(b, lp(WRAP, WRAP).apply { topMargin = dp(22) })
        f.addView(l, FrameLayout.LayoutParams(MATCH, MATCH))
        f.isClickable = true
        f.visibility = View.GONE
        return f
    }

    // ---------------- Sozlamalarni qo'llash ----------------

    private fun applyPrefs() {
        accent = Util.color(prefs.colorIndex)
        clock.glowColor = accent
        fp.color = Util.mix(accent, 0xFFFFFFFF.toInt(), 0.2f)
        fpVid.color = Util.mix(accent, 0xFFFFFFFF.toInt(), 0.2f)
        wxBtn.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Util.withAlpha(Util.mix(accent, 0xFF000000.toInt(), 0.82f), 0xCC))
            setStroke(dp(1), Util.withAlpha(accent, 0x55))
        }
        clock.showSeconds = prefs.showSeconds
        flip.accent = accent
        val flipOn = prefs.clockStyle == 1
        clock.visibility = if (flipOn) View.GONE else View.VISIBLE
        flip.visibility = if (flipOn) View.VISIBLE else View.GONE
        dateTv.setTextColor(Util.mix(accent, 0xFFFFFFFF.toInt(), 0.25f))
        val dmx = resources.displayMetrics
        val shortSide = minOf(dmx.widthPixels, dmx.heightPixels).toFloat()
        val dsz = (shortSide * 0.05f).coerceIn(dp(15).toFloat(), dp(30).toFloat())
        dateTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, dsz)
        sepTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, dsz)
        prayName.setTextSize(TypedValue.COMPLEX_UNIT_PX, dsz * 1.1f)
        val dcol = Util.mix(accent, 0xFFFFFFFF.toInt(), 0.25f)
        sepTv.setTextColor(Util.withAlpha(dcol, 0x88))
        prayName.setTextColor(Util.withAlpha(dcol, 0xEE))
        prayDim = Util.withAlpha(dcol, 0x99)
        prayHi = Util.mix(accent, 0xFFFFFFFF.toInt(), 0.55f)
        pray.background = GradientDrawable().apply {
            cornerRadius = dsz * 2f
            setColor(Util.withAlpha(Util.mix(accent, 0xFF000000.toInt(), 0.7f), 0x99))
            setStroke(dp(1), Util.withAlpha(accent, 0x66))
        }
        val icl = prayIcon.layoutParams as LinearLayout.LayoutParams
        icl.width = (dsz * 1.5f).toInt()
        icl.height = (dsz * 1.5f).toInt()
        prayIcon.layoutParams = icl
        // Soat pastki qatorga tegmasligi uchun joy
        bottomGap = (dsz * 1.8f).toInt() + dp(22)
        layoutClock()
        val dm = resources.displayMetrics
        val g = GradientDrawable()
        g.gradientType = GradientDrawable.RADIAL_GRADIENT
        g.colors = intArrayOf(Util.withAlpha(accent, 0x2A), Util.withAlpha(accent, 0))
        g.gradientRadius = max(dm.widthPixels, dm.heightPixels) * 0.5f
        glowBg.background = g
        layoutCard()
        lastMinute = -1
    }

    private var bottomGap = 0

    /** Soat joylashuvi: bayram bezagi bor kuni soat biroz kichrayib, bezakka joy qoladi */
    private fun layoutClock() {
        val dm = resources.displayMetrics
        val w = if (root.width > 0) root.width else dm.widthPixels
        val hh = if (root.height > 0) root.height else dm.heightPixels
        for (v in arrayOf<View>(clock, flip)) {
            val lp = v.layoutParams as FrameLayout.LayoutParams
            // Soat bayram kunlari ham oldingidek katta — faqat orqa fon o'zgaradi
            lp.setMargins(dp(10), dp(10), dp(10), bottomGap)
            v.layoutParams = lp
        }
        val back = decorMode || bgOn
        flip.cardAlpha = if (back) 175 else 255
    }

    /** Ob-havo oynasini ekranga moslab: raqam va belgi iloji boricha katta */
    private fun layoutCard() {
        val dm = resources.displayMetrics
        val w = (if (root.width > 0) root.width else dm.widthPixels).toFloat()
        val h = (if (root.height > 0) root.height else dm.heightPixels).toFloat()
        val land = w >= h
        cTop.orientation = if (land) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL

        // tepada kichik soat uchun joy qoldiriladi
        var icon = if (land) h * 0.44f else w * 0.50f
        var tSize = if (land) h * 0.40f else w * 0.36f
        cClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, if (land) h * 0.15f else w * 0.13f)
        val p = Paint()
        p.setTypeface(cTemp.typeface)
        p.textSize = tSize
        val tw = p.measureText(cardNum) + p.measureText("°C") * 0.40f
        val gap = dp(18).toFloat()
        val need = if (land) icon + gap + tw else max(icon, tw)
        val maxW = w * 0.92f
        if (need > maxW) {
            val k = maxW / need
            icon *= k
            tSize *= k
        }
        cTemp.setTextSize(TypedValue.COMPLEX_UNIT_PX, tSize)
        cTemp.setShadowLayer(tSize * 0.06f, 0f, 0f, Util.withAlpha(cardGlow, 0x88))

        val ilp = cIconBox.layoutParams as LinearLayout.LayoutParams
        ilp.width = icon.toInt()
        ilp.height = icon.toInt()
        ilp.rightMargin = if (land) gap.toInt() else 0
        ilp.bottomMargin = if (land) 0 else dp(6)
        cIconBox.layoutParams = ilp

        cDesc.setTextSize(TypedValue.COMPLEX_UNIT_PX, if (land) h * 0.072f else w * 0.068f)
        cAdvice.setTextSize(TypedValue.COMPLEX_UNIT_PX, if (land) h * 0.054f else w * 0.05f)
        val alp = cAdvice.layoutParams as LinearLayout.LayoutParams
        alp.topMargin = if (land) dp(2) else dp(16)
        cAdvice.layoutParams = alp
    }

    // ---------------- Har soniya ----------------

    private fun update() {
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        val hh = cal.get(Calendar.HOUR_OF_DAY)
        val mm = cal.get(Calendar.MINUTE)
        if (cardShown) {
            val ct = (if (hh < 10) "0" else "") + hh + ":" + (if (mm < 10) "0" else "") + mm
            if (cClock.text.toString() != ct) cClock.text = ct
        }
        val ss = cal.get(Calendar.SECOND)

        val hStr = if (prefs.use24) Util.two(hh) else (if (hh % 12 == 0) 12 else hh % 12).toString()
        clock.setTime(hStr, Util.two(mm), Util.two(ss), ss % 2 == 0)
        if (flip.visibility == View.VISIBLE) flip.setTime(hStr, Util.two(mm), ss % 2 == 0)

        if (mm != lastMinute) {
            lastMinute = mm
            updatePrayerBadge(hh * 60 + mm)
            dateTv.text = cal.get(Calendar.DAY_OF_MONTH).toString() + "-" + Uz.months[cal.get(Calendar.MONTH)]
            if (prefs.shiftOn) {
                // Ekran "kuyib" qolmasligi uchun har daqiqada ozgina siljitish
                clock.translationX = (rnd.nextInt(dp(16) + 1) - dp(8)).toFloat()
                clock.translationY = (rnd.nextInt(dp(12) + 1) - dp(6)).toFloat()
                bottomRow.translationX = clock.translationX
                bottomRow.translationY = clock.translationY
            } else {
                clock.translationX = 0f
                clock.translationY = 0f
            }
            flip.translationX = clock.translationX
            flip.translationY = clock.translationY
        }

        if (State.prefsVersion != seenVersion) {
            val first = seenVersion == -1
            seenVersion = State.prefsVersion
            if (!first) applyPrefs()
        }

        val rlock = prefs.screenLock
        val batt = State.battLow
        val heat = if (batt || rlock) 2 else State.heat
        val hb = if (rlock) View.GONE else View.VISIBLE
        if (heatBtn?.visibility != hb) heatBtn?.visibility = hb
        if (rlock) {
            heatTv.text = "\uD83D\uDD12\n\nEkran bloklangan\n\nOta-ona tomonidan masofadan bloklandi."
        } else if (batt) {
            heatTv.text = "\uD83D\uDD0B Zaryad kam: " + State.batteryLevel + "%\n" +
                "Ekran o'chirildi. Telefonni quvvatga ulang —\nzaryad olish boshlanganda soat o'zi qaytadi."
        } else if (heat == 2) {
            heatTv.text = "Telefon qizib ketdi (" + String.format(Locale.US, "%.0f", State.batteryTemp) +
                "°C)\nSovushi uchun ekran xiralashtirildi.\nHarorat tushgach soat o'zi qaytadi.\n\nHarorat noto'g'ri ko'rsatilayotgan bo'lsa,\nSozlamalarda himoyani o'chiring."
        }
        val hv = if (heat == 2) View.VISIBLE else View.GONE
        if (heatLayer.visibility != hv) {
            heatLayer.visibility = hv
            if (hv == View.VISIBLE) heatLayer.bringToFront()
        }
        setKeepOn(heat != 2)

        val bed = State.bedtimeUntil > now
        val bv = if (bed) View.VISIBLE else View.GONE
        if (bedLayer.visibility != bv) bedLayer.visibility = bv

        val wantEv = State.eventUntil > now && heat == 0 && !bed
        if (wantEv && (!evShown || evSeq != State.eventSeq)) {
            evSeq = State.eventSeq
            evShown = true
            fillEvent()
            ev.animate().cancel()
            ev.visibility = View.VISIBLE
            ev.animate().alpha(1f).setDuration(700L).start()
            evIcon.scaleX = 0.6f
            evIcon.scaleY = 0.6f
            evIcon.animate().scaleX(1f).scaleY(1f).setDuration(900L).setInterpolator(OvershootInterpolator(1.6f)).start()
        } else if (!wantEv && evShown) {
            evShown = false
            ev.animate().cancel()
            ev.animate().alpha(0f).setDuration(700L).withEndAction { ev.visibility = View.GONE }.start()
        }

        val wantDua = State.duaUntil > now && heat == 0 && !bed
        if (wantDua && duaShown != State.duaKind) {
            duaShown = State.duaKind
            fillDua(duaShown)
            duaLayer.animate().cancel()
            duaLayer.alpha = 0f
            duaLayer.visibility = View.VISIBLE
            duaLayer.animate().alpha(1f).setDuration(900L).start()
        } else if (!wantDua && duaShown != 0) {
            duaShown = 0
            duaLayer.animate().cancel()
            duaLayer.animate().alpha(0f).setDuration(900L).withEndAction { duaLayer.visibility = View.GONE }.start()
        }

        val wantCard = State.cardUntil > now && State.weather != null && heat == 0 && !bed && !wantEv
        if (wantCard && !cardShown) showCard() else if (!wantCard && cardShown) hideCard()

        updateAmbient(now, heat)
        updateSlide(now, hh * 60 + mm, heat == 0 && !bed && !wantEv && !wantCard && !wantDua)

        applyBrightness(hh * 60 + mm, heat)

        val cv = if (State.camActive) View.VISIBLE else View.GONE
        if (camTv.visibility != cv) camTv.visibility = cv
        // ob-havo tugmasidagi belgi hozirgi ob-havoga mos
        val wnow = State.weather
        if (wnow != null) {
            val key = wnow.code * 2 + (if (wnow.isDay) 1 else 0)
            if (key != wxIconCode) {
                wxIconCode = key
                try { wxIcon.setImageResource(Weather.image(wnow.code, wnow.isDay)) } catch (e: Exception) { }
            }
        }
        if (State.openPult) {
            State.openPult = false
            showPult()
        }
        val left = (State.recUntil - now) / 1000
        if (left > 0) {
            recTv.text = "\u25CF Video yozilmoqda " + minOf(left, 15L)
            if (recTv.visibility != View.VISIBLE) recTv.visibility = View.VISIBLE
        } else if (recTv.visibility != View.GONE) {
            recTv.visibility = View.GONE
        }
    }

    // ---------------- Televizor pulti ----------------

    private fun showPult() {
        if (pult != null) return
        val p = PultPanel(this, Util.mix(accent, 0xFFFFFFFF.toInt(), 0.15f)) { hidePult() }
        pult = p
        if (!Tv.connected) Tv.retryNow()
        root.addView(p, FrameLayout.LayoutParams(MATCH, MATCH))
        p.slideIn()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (pult != null) {
            hidePult()
            return
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    private fun hidePult() {
        val p = pult ?: return
        pult = null
        p.slideOut { root.removeView(p) }
    }

    // ---------------- Jonli fon va bezaklar ----------------

    private fun updateAmbient(now: Long, heat: Int) {
        var wfx = ""
        var dec = ""
        val w = State.weather
        var name = ""
        // Ob-havoga qarab fon (3 soatdan eski ma'lumot bo'yicha chiqmaydi)
        if (prefs.fxOn && w != null && now - w.fetched < 3 * 3600000L) {
            val cat = Scenes.catFor(w)
            if (cat.isNotEmpty()) { dec = "havo"; name = Scenes.chosen(prefs, cat).key }
            else if (!w.isDay && w.code <= 2) wfx = "night"
        }
        if (prefs.decorOn) {
            val t = Decor.today(Calendar.getInstance(), prefs)
            if (t != null) { dec = t.first; name = t.second }
        }
        // «Har doim tursin» deb belgilangan fon hammasidan ustun
        val pin = Scenes.byKey(prefs.scenePin)
        val pinHol = if (pin == null && prefs.scenePin in Decor.names) prefs.scenePin else ""
        if (pin != null) { dec = "havo"; name = pin.key; wfx = "" }
        else if (pinHol.isNotEmpty()) {
            dec = pinHol; wfx = ""
            name = if (dec == "tugilgan") prefs.birthdays.firstOrNull()?.second ?: "" else ""
        }
        if (State.fxPreviewUntil > now) {
            val pv = State.fxPreview
            val sc = Scenes.byKey(pv)
            if (sc != null) { dec = "havo"; name = sc.key; wfx = "" }
            else if (pv == "night") { wfx = pv; dec = "" }
            else if (pv != "slide") {
                dec = Decor.alias(pv); wfx = ""; name = ""
                if (dec == "tugilgan") name = prefs.birthdays.firstOrNull()?.second ?: ""
            if (dec == "yangiyil" && State.nyPartyUntil > now) name = "party"
            }
        }
        // Surat foni (Telegram orqali yuborilgan) — o'chirilguncha turadi
        val photo = prefs.bgPhoto && State.fxPreviewUntil <= now && pin == null && pinHol.isEmpty()
        if (photo && bgVer != State.bgVersion) {
            bgVer = State.bgVersion
            val f = java.io.File(filesDir, "fon.jpg")
            val dm = resources.displayMetrics
            val bm = if (f.exists()) Album.load(f, max(dm.widthPixels, dm.heightPixels), min(dm.widthPixels, dm.heightPixels)) else null
            bgImg.setImageBitmap(bm)
        }
        val showPhoto = photo && heat == 0 && bgImg.drawable != null
        if (!photo && bgVer != -1) { bgVer = -1; bgImg.setImageDrawable(null) }
        val pv2 = if (showPhoto) View.VISIBLE else View.GONE
        if (bgImg.visibility != pv2) { bgImg.visibility = pv2; bgDim.visibility = pv2 }
        if (showPhoto) dec = ""
        // Bayram bezagi
        val bed = State.bedtimeUntil > now
        val showDec = dec.isNotEmpty() && heat == 0
        if (showDec) {
            decorWeb.show(dec, name)
            if (bed) decorWeb.pauseAnim()
            if (decorWeb.visibility != View.VISIBLE) decorWeb.visibility = View.VISIBLE
        } else if (decorWeb.visibility != View.GONE) {
            decorWeb.visibility = View.GONE
            decorWeb.clear()
        }
        if (showDec != decorMode || showPhoto != bgOn) {
            decorMode = showDec
            bgOn = showPhoto
            layoutClock()
        }
        // Bezak yoki surat bor paytda qor/yomg'ir chizilmaydi
        if (showDec || showPhoto) wfx = ""
        amb.weather = wfx
        amb.decor = ""
        val v = if (heat == 0 && wfx.isNotEmpty()) View.VISIBLE else View.GONE
        if (amb.visibility != v) {
            amb.visibility = v
            if (v == View.VISIBLE) amb.invalidate()
        }
    }

    // ---------------- Slayd-shou ----------------

    private fun slideTimeNow(nowMin: Int): Boolean {
        if (!prefs.slideOn) return false
        if (prefs.slideWeekend) {
            val dw = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
            if (dw != Calendar.SATURDAY && dw != Calendar.SUNDAY) return false
        }
        val a = prefs.slideFrom
        val b = prefs.slideTo
        return if (a == b) true else if (a < b) nowMin in a until b else (nowMin >= a || nowMin < b)
    }

    private fun updateSlide(now: Long, nowMin: Int, free: Boolean) {
        if (slideAlbumVer != State.albumVersion || slideFiles.isEmpty() && slideAlbumVer == -1) {
            slideAlbumVer = State.albumVersion
            slideFiles = Album.list(this)
        }
        val want = (slideTimeNow(nowMin) || (State.fxPreview == "slide" && State.fxPreviewUntil > now)) &&
            slideFiles.isNotEmpty() && free && now > slidePauseUntil
        if (!want) {
            if (slideShown) hideSlide()
            return
        }
        val cal = Calendar.getInstance()
        slideTime.text = Util.hm(nowMin) + "\n" + cal.get(Calendar.DAY_OF_MONTH) + "-" + Uz.months[cal.get(Calendar.MONTH)]
        if (!slideShown) {
            slideShown = true
            slide.alpha = 0f
            slide.visibility = View.VISIBLE
            slide.animate().alpha(1f).setDuration(900L).start()
            slideNextAt = 0L
        }
        if (now >= slideNextAt) {
            slideNextAt = now + prefs.slideSec.coerceIn(5, 300) * 1000L
            showNextPhoto()
        }
    }

    private fun hideSlide() {
        slideShown = false
        slide.animate().cancel()
        slide.animate().alpha(0f).setDuration(700L).withEndAction {
            slide.visibility = View.GONE
            slideCur?.let { slide.removeView(it) }
            slideCur = null
        }.start()
    }

    private fun showNextPhoto() {
        val files = slideFiles
        if (files.isEmpty()) return
        slideIdx = (slideIdx + 1) % files.size
        val f = files[slideIdx]
        val sw = maxOf(root.width, 480)
        val sh = maxOf(root.height, 320)
        Thread {
            val bm = Album.load(f, sw, sh)
            val blur = if (bm != null) try {
                android.graphics.Bitmap.createScaledBitmap(bm, 24, maxOf(1, 24 * bm.height / maxOf(1, bm.width)), true)
            } catch (e: Throwable) { null } else null
            h.post {
                if (bm == null || !slideShown) return@post
                val slot = FrameLayout(this)
                val back = ImageView(this)
                back.scaleType = ImageView.ScaleType.CENTER_CROP
                if (blur != null) back.setImageBitmap(blur)
                back.alpha = 0.55f
                slot.addView(back, FrameLayout.LayoutParams(MATCH, MATCH))
                val front = ImageView(this)
                front.scaleType = ImageView.ScaleType.FIT_CENTER
                front.setImageBitmap(bm)
                slot.addView(front, FrameLayout.LayoutParams(MATCH, MATCH))
                slot.alpha = 0f
                slide.addView(slot, 0, FrameLayout.LayoutParams(MATCH, MATCH))
                // yangi surat eskisining ustida paydo bo'lsin, vaqt yozuvi esa eng ustida
                slot.bringToFront()
                slideTime.bringToFront()
                val old = slideCur
                slideCur = slot
                slot.animate().alpha(1f).setDuration(1200L).withEndAction {
                    if (old != null) slide.removeView(old)
                }.start()
                // sekin yaqinlashish (Ken Burns)
                front.scaleX = 1f
                front.scaleY = 1f
                front.animate().scaleX(1.06f).scaleY(1.06f).setDuration(prefs.slideSec.coerceIn(5, 300) * 1000L + 1500L)
                    .setInterpolator(android.view.animation.LinearInterpolator()).start()
            }
        }.start()
    }

    /** Hozirgi namoz: belgisi, nomi va qachongacha o'qish mumkin (sana yonida) */
    private fun updatePrayerBadge(nowMin: Int) {
        val t = State.prayer
        if (!prefs.prayerOn || t == null) {
            pray.visibility = View.GONE
            sepTv.visibility = View.GONE
            return
        }
        // t: [Bomdod, Quyosh, Peshin, Asr, Shom, Xufton] — keyingi vaqtni ko'rsatamiz
        val names = arrayOf("Bomdod", "Quyosh", "Peshin", "Asr", "Shom", "Xufton")
        val icons = intArrayOf(R.drawable.w_mosque, R.drawable.w_sunrise, R.drawable.w_sun,
            R.drawable.w_sun_small_cloud, R.drawable.w_sunset, R.drawable.w_moon)
        var idx = 0
        for (i in t.indices) {
            if (t[i] > nowMin) { idx = i; break }
            if (i == t.size - 1) idx = 0
        }
        var name = names[idx]
        var at = t[idx]
        var icon = icons[idx]
        val cal = Calendar.getInstance()
        val ram = when (prefs.ramadanMode) {
            1 -> true
            2 -> false
            else -> Hijri.of(cal, prefs.hijriAdj)[1] == 9
        }
        if (ram) {
            if (nowMin >= t[0] && nowMin < t[4]) {
                name = "Iftorlik"; at = t[4]; icon = R.drawable.w_sunset
            } else {
                name = "Saharlik"; at = t[0]; icon = R.drawable.w_moon
            }
        }
        var left = at - nowMin
        if (left <= 0) left += 1440
        val leftTxt = if (left >= 60) (left / 60).toString() + " soat " + (left % 60) + " daq" else left.toString() + " daqiqa"

        val sb = android.text.SpannableStringBuilder()
        var st = sb.length
        sb.append(name)
        sb.setSpan(android.text.style.TypefaceSpan("sans-serif-medium"), st, sb.length, 0)
        sb.append("  ")
        st = sb.length
        sb.append(Util.hm(at))
        sb.setSpan(android.text.style.ForegroundColorSpan(prayHi), st, sb.length, 0)
        sb.append("   ")
        st = sb.length
        sb.append(leftTxt + " qoldi")
        sb.setSpan(android.text.style.RelativeSizeSpan(0.72f), st, sb.length, 0)
        sb.setSpan(android.text.style.ForegroundColorSpan(prayDim), st, sb.length, 0)

        prayIcon.setImageResource(icon)
        prayName.text = sb
        pray.visibility = View.VISIBLE
        sepTv.visibility = View.VISIBLE
    }

    private fun setKeepOn(on: Boolean) {
        if (on == keepOn) return
        keepOn = on
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun isNight(nowMin: Int): Boolean {
        val w = State.weather
        if (prefs.sunMode && w != null && w.sunrise > 0 && w.sunset > w.sunrise) {
            return nowMin < w.sunrise || nowMin >= w.sunset
        }
        return Util.inRange(nowMin, prefs.nightStart, prefs.nightEnd)
    }

    private fun applyBrightness(nowMin: Int, heat: Int) {
        val night = isNight(nowMin)
        var target = (if (night) prefs.nightBright else prefs.dayBright) / 100f
        if (heat == 1) target = minOf(target, 0.15f)
        target = target.coerceIn(0.03f, 1f)
        if (heat == 2) target = 0.06f
        if (brightness < 0f || heat > 0) {
            brightness = target
        } else {
            val d = target - brightness
            brightness += d.coerceIn(-0.02f, 0.02f)
        }
        val lp = window.attributes
        if (abs(lp.screenBrightness - brightness) > 0.002f) {
            lp.screenBrightness = brightness
            window.attributes = lp
        }
        val a = if (night) 0.82f else 1f
        if (clock.alpha != a) clock.alpha = a
        if (bottomRow.alpha != a) bottomRow.alpha = a

    }

    // ---------------- Ob-havo oynasi ----------------

    private fun fillCard(w: WeatherData) {
        val cal = Calendar.getInstance()
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val day = if (w.sunrise > 0 && w.sunset > w.sunrise) nowMin >= w.sunrise && nowMin < w.sunset else w.isDay
        val pal = Weather.palette(w.code, day)
        cardGlow = pal[2]

        // Ob-havoga mos fon
        card.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(pal[0], pal[1]))
        val g = GradientDrawable()
        g.gradientType = GradientDrawable.RADIAL_GRADIENT
        g.colors = intArrayOf(Util.withAlpha(pal[2], 0x66), Util.withAlpha(pal[2], 0x00))
        g.gradientRadius = max(dp(160), cIconBox.layoutParams.width) * 0.55f
        cGlow.background = g

        cIcon.setImageResource(Weather.image(w.code, day))

        // Katta raqam, kichikroq «°C»
        cardNum = w.temp.toString()
        val sp = SpannableString(cardNum + "°C")
        val n = cardNum.length
        sp.setSpan(RelativeSizeSpan(0.40f), n, n + 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sp.setSpan(SuperscriptSpan(), n, n + 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sp.setSpan(ForegroundColorSpan(Util.mix(pal[2], 0xFFFFFFFF.toInt(), 0.35f)), n, n + 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        cTemp.text = sp

        cDesc.text = Weather.desc(w.code, day) + "  ·  " + w.place +
            (if (prefs.usdOn && State.usdRate.isNotEmpty()) "\n\uD83D\uDCB5 1 $ = " + State.usdRate + " so'm" else "")
        cAdvice.text = Weather.advice(w)
        cAdvice.setTextColor(Util.mix(pal[2], 0xFFFFFFFF.toInt(), 0.55f))
        cAdvice.background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(0x14FFFFFF)
            setStroke(dp(1), Util.withAlpha(pal[2], 0x40))
        }
    }

    private fun showCard() {
        val w = State.weather ?: return
        cardShown = true
        val cn = Calendar.getInstance()
        cClock.text = String.format(Locale.US, "%02d:%02d", cn.get(Calendar.HOUR_OF_DAY), cn.get(Calendar.MINUTE))
        val acc = Util.colors[prefs.colorIndex.coerceIn(0, Util.colors.size - 1)]
        cClock.setTextColor(Util.mix(acc, 0xFFFFFFFF.toInt(), 0.35f))
        cClock.setShadowLayer(dp(14).toFloat(), 0f, 0f, Util.withAlpha(acc, 0xAA))
        fillCard(w)
        layoutCard()
        stopCardAnims()
        card.animate().cancel()
        card.visibility = View.VISIBLE
        card.animate().alpha(1f).setDuration(800L).start()

        // Belgi «sakrab» chiqadi, so'ng sekin suzib turadi, nur esa nafas oladi
        cIcon.scaleX = 0.6f
        cIcon.scaleY = 0.6f
        cIcon.animate().scaleX(1f).scaleY(1f).setDuration(900L).setInterpolator(OvershootInterpolator(1.6f)).start()
        val f = ObjectAnimator.ofFloat(cIcon, "translationY", -dp(7).toFloat(), dp(7).toFloat())
        f.setDuration(2600L)
        f.repeatCount = ValueAnimator.INFINITE
        f.repeatMode = ValueAnimator.REVERSE
        f.interpolator = AccelerateDecelerateInterpolator()
        f.start()
        val gl = ObjectAnimator.ofFloat(cGlow, "alpha", 0.55f, 1f)
        gl.setDuration(2000L)
        gl.repeatCount = ValueAnimator.INFINITE
        gl.repeatMode = ValueAnimator.REVERSE
        gl.start()
        cardAnims.add(f)
        cardAnims.add(gl)
    }

    private fun stopCardAnims() {
        for (a in cardAnims) a.cancel()
        cardAnims.clear()
    }

    private fun hideCard() {
        cardShown = false
        card.animate().cancel()
        card.animate().alpha(0f).setDuration(800L).withEndAction {
            card.visibility = View.GONE
            stopCardAnims()
        }.start()
    }
}
