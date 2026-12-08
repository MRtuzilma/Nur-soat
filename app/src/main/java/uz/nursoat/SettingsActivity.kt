package uz.nursoat

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private val h = Handler(Looper.getMainLooper())
    private lateinit var list: LinearLayout
    private lateinit var bedBox: LinearLayout
    private lateinit var remBox: LinearLayout
    private lateinit var kidBox: LinearLayout
    private var albumTv: TextView? = null
    private var tvTv: TextView? = null
    private var asTv: TextView? = null
    private lateinit var bdayBox: LinearLayout
    private lateinit var tempNow: TextView
    private lateinit var voiceTv: TextView
    private lateinit var adminBtn: Button
    private var tgStatusTv: TextView? = null
    private var pairTv: TextView? = null
    private var babyTv: TextView? = null
    private var hijriTv: TextView? = null
    private var gpsSwitch: Switch? = null
    private var accent = Util.colors[0]

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private val live = object : Runnable {
        override fun run() {
            tempNow.text = (if (!State.tempValid) "Bu qurilma haroratni to'g'ri bermayapti — himoya o'chiq.\n" else "") +
                "Hozirgi harorat: " +
                (if (State.batteryTemp > 0f) String.format(Locale.US, "%.1f", State.batteryTemp) + "°C" else "—") +
                when (State.heat) {
                    2 -> "  (bloklangan)"
                    1 -> "  (qizigan)"
                    else -> "  (me'yorda)"
                }
            val left = (prefs.tgPairUntil - System.currentTimeMillis()) / 1000
            pairTv?.text = if (left > 0) "Kutilmoqda… " + (left / 60) + ":" + Util.two((left % 60).toInt()) +
                "\nTelefoningizda botni oching va START ni bosing" +
                (if (State.tgBotName.isNotEmpty()) "\nt.me/" + State.tgBotName else "")
            else if (prefs.tgOwner != 0L) "\u2705 Telegram ulangan" else ""
            tgStatusTv?.text = "Holat: " + State.tgStatus +
                (if (prefs.tgOwner != 0L) " · egasi bog'langan ✓" else if (prefs.tgToken.isNotEmpty()) " · «Telegram'ni ulash» ni bosing" else "") +
                (if (State.camError.isNotEmpty()) "\nKamera: " + State.camError else "")
            voiceTv.text = "Ovoz: Madina (ilova ichida, internet kerak emas)"
            hijriTv?.text = "Bugun hijriy: " + Hijri.text(Hijri.of(java.util.Calendar.getInstance(), prefs.hijriAdj))
            tvTv?.text = if (Tv.paired) "Televizor: " + Tv.tvName + " · " + Tv.status else "Televizor ulanmagan"
            asTv?.text = "Yordamchi: " + (if (prefs.assistOn) State.assistStatus else "o'chiq")
            albumTv?.text = "Albomda " + Album.count(this@SettingsActivity) + " ta surat"
            babyTv?.text = "Holat: " + (if (prefs.babyOn) State.babyStatus.ifEmpty { "ishga tushmoqda…" } else "o'chiq")
            h.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        accent = Neu.ACCENT
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Neu.BG)
        list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(16), dp(20), dp(16), dp(40))
        scroll.addView(list, ViewGroup.LayoutParams(MATCH, WRAP))
        setContentView(scroll)
        build()
    }

    // 1 daqiqa hech narsa bosilmasa — sozlamalar yopilib, soat qaytadi
    private val idle = Runnable { finish() }

    override fun onUserInteraction() {
        super.onUserInteraction()
        h.removeCallbacks(idle)
        h.postDelayed(idle, 60000L)
    }

    override fun onResume() {
        super.onResume()
        h.removeCallbacks(idle)
        h.postDelayed(idle, 60000L)
        h.post(live)
        updateAdmin()
    }

    override fun onPause() {
        h.removeCallbacks(idle)
        h.removeCallbacks(live)
        super.onPause()
    }

    private fun dp(v: Int): Int = Util.dp(this, v)

    private fun tv(sp: Float, color: Int, family: String = "sans-serif"): TextView {
        val t = TextView(this)
        t.textSize = sp
        t.setTextColor(color)
        t.typeface = Typeface.create(family, Typeface.NORMAL)
        return t
    }

    private fun lp(w: Int, hh: Int): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, hh)

    private fun reload() = ClockService.start(this, ClockService.ACT_RELOAD)

    private fun remoteAct(a: String) {
        val i = Intent(this, ClockService::class.java)
        i.setAction(ClockService.ACT_DO)
        i.putExtra("a", a)
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
        } catch (e: Exception) { }
    }

    // ---------------- Bloklar (neumorfik, oq fon) ----------------

    /** Yig'iladigan bo'lim: sarlavha bosilganda ochiladi/yopiladi */
    private fun section(icon: String, title: String, subtitle: String): LinearLayout {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(26), dp(20), dp(26), dp(20))
        Neu.apply(card, dp(24).toFloat(), false, dp(8).toFloat())
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val ic = tv(26f, Neu.TEXT)
        ic.text = icon
        head.addView(ic, lp(dp(46), WRAP))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val t = tv(18f, Neu.TEXT, "sans-serif-medium")
        t.text = title
        val st = tv(13f, Neu.MUTED)
        st.text = subtitle
        col.addView(t, lp(WRAP, WRAP))
        col.addView(st, lp(WRAP, WRAP).apply { topMargin = dp(2) })
        head.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        val arrow = tv(22f, Neu.MUTED)
        arrow.text = "\u25BE"
        arrow.rotation = -90f
        head.addView(arrow, lp(WRAP, WRAP))
        card.addView(head, lp(MATCH, WRAP))
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.setPadding(0, dp(14), 0, 0)
        body.visibility = View.GONE
        card.addView(body, lp(MATCH, WRAP))
        head.setOnClickListener {
            val open = body.visibility != View.VISIBLE
            body.visibility = if (open) View.VISIBLE else View.GONE
            arrow.animate().rotation(if (open) 0f else -90f).setDuration(200L).start()
        }
        list.addView(card, lp(MATCH, WRAP).apply { topMargin = dp(16) })
        return body
    }

    private fun subTitle(box: LinearLayout, text: String) {
        val t = tv(12f, Neu.ACCENT, "sans-serif-medium")
        t.text = text.uppercase(Locale.ROOT)
        t.letterSpacing = 0.1f
        box.addView(t, lp(MATCH, WRAP).apply { topMargin = dp(22); bottomMargin = dp(2) })
    }

    private fun note(box: LinearLayout, text: String) {
        val t = tv(13f, Neu.MUTED)
        t.text = text
        t.setLineSpacing(0f, 1.15f)
        box.addView(t, lp(MATCH, WRAP).apply { topMargin = dp(4); bottomMargin = dp(8) })
    }

    private fun switchRow(box: LinearLayout, label: String, value: Boolean, onChange: (Boolean) -> Unit): Switch {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = dp(54)
        val t = tv(16f, Neu.TEXT)
        t.text = label
        row.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        val s = Switch(this)
        s.isChecked = value
        s.setOnCheckedChangeListener { _, c -> onChange(c) }
        row.addView(s, lp(WRAP, WRAP))
        box.addView(row, lp(MATCH, WRAP))
        return s
    }

    private fun seekRow(
        box: LinearLayout, label: String, min: Int, max: Int, value: Int, suffix: String,
        onChange: (Int) -> Unit
    ) {
        val t = tv(16f, Neu.TEXT)
        t.text = "$label: $value$suffix"
        box.addView(t, lp(MATCH, WRAP).apply { topMargin = dp(10) })
        val sb = SeekBar(this)
        sb.max = max - min
        sb.progress = (value - min).coerceIn(0, max - min)
        sb.setPadding(dp(18), dp(10), dp(18), dp(10))
        Neu.apply(sb, dp(16).toFloat(), true, dp(4).toFloat())
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                t.text = "$label: ${p + min}$suffix"
                if (fromUser) onChange(p + min)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        box.addView(sb, lp(MATCH, dp(40)).apply { topMargin = dp(8); bottomMargin = dp(6) })
    }

    private fun chips(box: LinearLayout, label: String?, options: List<String>, selected: Int, colors: IntArray? = null, onSelect: (Int) -> Unit) {
        if (label != null) {
            val t = tv(16f, Neu.TEXT)
            t.text = label
            box.addView(t, lp(MATCH, WRAP).apply { topMargin = dp(10) })
        }
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        hs.clipToPadding = false
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(4), 0, dp(4))
        hs.addView(row)
        val views = ArrayList<TextView>()
        var sel = selected
        fun paint() {
            for (i in views.indices) {
                val v = views[i]
                val on = i == sel
                Neu.apply(v, dp(20).toFloat(), on, dp(5).toFloat())
                val col = colors?.get(i)
                v.setTextColor(
                    if (col != null) (if (col == Util.colors[5]) Neu.TEXT else Util.mix(col, 0xFF000000.toInt(), 0.25f))
                    else if (on) Neu.ACCENT else Neu.TEXT
                )
            }
        }
        for (i in options.indices) {
            val v = tv(15f, Neu.TEXT, "sans-serif-medium")
            v.text = (if (colors != null) "\u25CF  " else "") + options[i]
            v.setPadding(dp(22), dp(14), dp(22), dp(14))
            v.setOnClickListener {
                sel = i
                paint()
                onSelect(i)
            }
            row.addView(v, lp(WRAP, WRAP).apply { rightMargin = dp(4) })
            views.add(v)
        }
        paint()
        box.addView(hs, lp(MATCH, WRAP).apply { topMargin = dp(6); bottomMargin = dp(6) })
    }

    private fun timeRow(box: LinearLayout, label: String, value: Int, onChange: (Int) -> Unit) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = dp(58)
        val t = tv(16f, Neu.TEXT)
        t.text = label
        row.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        val v = tv(18f, Neu.ACCENT, "sans-serif-medium")
        v.text = Util.hm(value)
        v.setPadding(dp(18), dp(10), dp(18), dp(10))
        Neu.apply(v, dp(14).toFloat(), true, dp(4).toFloat())
        var cur = value
        v.setOnClickListener {
            pickTime(cur) { m ->
                cur = m
                v.text = Util.hm(m)
                onChange(m)
            }
        }
        row.addView(v, lp(WRAP, WRAP))
        box.addView(row, lp(MATCH, WRAP))
    }

    @Suppress("DEPRECATION")
    private fun pickTime(value: Int, done: (Int) -> Unit) {
        TimePickerDialog(
            this, android.R.style.Theme_Material_Light_Dialog_Alert,
            { _, hh, mm -> done(hh * 60 + mm) },
            value / 60, value % 60, true
        ).show()
    }

    private fun button(box: LinearLayout, text: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.isAllCaps = false
        b.textSize = 15f
        b.setTextColor(Neu.TEXT)
        b.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        b.stateListAnimator = null
        Neu.apply(b, dp(16).toFloat(), false, dp(6).toFloat())
        b.setOnTouchListener { v, e ->
            when (e.action) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    Neu.apply(v, dp(16).toFloat(), true, dp(5).toFloat()); (v as Button).setTextColor(Neu.ACCENT)
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    Neu.apply(v, dp(16).toFloat(), false, dp(6).toFloat()); (v as Button).setTextColor(Neu.TEXT)
                }
            }
            false
        }
        b.setOnClickListener { onClick() }
        box.addView(b, lp(MATCH, dp(66)).apply { topMargin = dp(4); bottomMargin = dp(4) })
        return b
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    // ---------------- Sahifa ----------------

    private fun build() {
        val title = tv(30f, Neu.TEXT, "sans-serif-medium")
        title.text = "Sozlamalar"
        list.addView(title, lp(WRAP, WRAP).apply { leftMargin = dp(8) })
        val sub = tv(14f, Neu.MUTED)
        sub.text = "Bo'limni ochish uchun ustiga bosing · o'zgarishlar darhol saqlanadi"
        list.addView(sub, lp(WRAP, WRAP).apply { leftMargin = dp(8); topMargin = dp(4); bottomMargin = dp(6) })

        // ---------- 1. Soat ko'rinishi ----------
        val look = section("\uD83D\uDD70", "Soat ko'rinishi", "Rang, soniyalar, 24 soat")
        chips(look, "Soat rangi", Util.colorNames.toList(), prefs.colorIndex, Util.colors) { prefs.colorIndex = it }
        switchRow(look, "Soniyalarni ko'rsatish", prefs.showSeconds) { prefs.showSeconds = it }
        switchRow(look, "24 soatlik format", prefs.use24) { prefs.use24 = it }
        switchRow(look, "Ekranni asrash (soat ozgina siljib turadi)", prefs.shiftOn) { prefs.shiftOn = it }
        subTitle(look, "Jonli fon va bezaklar")
        switchRow(look, "Jonli fon (qor, yomg'ir, tungi osmon — ob-havoga qarab)", prefs.fxOn) { prefs.fxOn = it }
        switchRow(look, "Bayram bezaklari (Yangi yil, Navro'z, Ramazon, hayit)", prefs.decorOn) { prefs.decorOn = it }
        val fxKeys = listOf("snow", "rain", "night", "newyear", "navroz", "ramadan", "hayit")
        chips(look, "30 soniya sinab ko'rish", listOf("Qor", "Yomg'ir", "Tun", "Yangi yil", "Navro'z", "Ramazon", "Hayit"), -1) {
            remoteAct("fx:" + fxKeys[it])
            toast("Soat ekraniga qarang — 30 soniya ko'rinadi")
        }

        // ---------- 2. Ekran yorqinligi ----------
        val br = section("\u2600\uFE0F", "Ekran yorqinligi", "Kunduzi va kechasi")
        seekRow(br, "Kunduzi", 5, 100, prefs.dayBright, "%") { prefs.dayBright = it }
        seekRow(br, "Kechasi", 1, 60, prefs.nightBright, "%") { prefs.nightBright = it }
        timeRow(br, "Kechki rejim boshlanishi", prefs.nightStart) { prefs.nightStart = it }
        timeRow(br, "Kunduzgi rejim boshlanishi", prefs.nightEnd) { prefs.nightEnd = it }
        switchRow(br, "Vaqt o'rniga quyosh botishi/chiqishi bo'yicha", prefs.sunMode) { prefs.sunMode = it }

        // ---------- 3. Ovoz (hammasi bir joyda) ----------
        val snd = section("\uD83D\uDD0A", "Ovoz", "Balandlik, nimalar aytilsin, tungi jimlik")
        seekRow(snd, "Ovoz balandligi", 0, 100, prefs.volume, "%") { prefs.volume = it }
        voiceTv = tv(13f, Neu.MUTED)
        snd.addView(voiceTv, lp(MATCH, WRAP))
        button(snd, "\uD83D\uDD0A  Soatni aytib ko'rish") { ClockService.start(this, ClockService.ACT_TEST_SPEAK) }
        subTitle(snd, "Nimalar aytilsin")
        switchRow(snd, "Har soatni aytish", prefs.hourlyChime) { prefs.hourlyChime = it }
        switchRow(snd, "Ob-havo va tavsiyani aytish", prefs.weatherVoice) { prefs.weatherVoice = it }
        switchRow(snd, "Namoz vaqti kirganini aytish", prefs.prayerVoice) { prefs.prayerVoice = it }
        switchRow(snd, "Zaryadlovchi uzilsa aytish", prefs.chargerOn) { prefs.chargerOn = it }
        subTitle(snd, "Tungi jimlik")
        switchRow(snd, "Tunda jim turish", prefs.quietOn) { prefs.quietOn = it }
        switchRow(snd, "Jimlik bolalar uxlash vaqtidan boshlansin", prefs.quietFromBed) { prefs.quietFromBed = it }
        timeRow(snd, "Jimlik boshlanishi (uxlash vaqti bo'lmasa)", prefs.quietStart) { prefs.quietStart = it }
        timeRow(snd, "Jimlik tugashi", prefs.quietEnd) { prefs.quietEnd = it }
        switchRow(snd, "Bomdod jimlikda ham aytilsin", prefs.prayerInQuiet) { prefs.prayerInQuiet = it }
        switchRow(snd, "Zaryadlovchi jimlikda ham aytilsin", prefs.chargerInQuiet) { prefs.chargerInQuiet = it }
        note(snd, "Jimlik paytida faqat bolalar uxlash vaqti va Telegram'dan yuborilgan ovozli xabarlar eshitiladi. Ekrandagi oynalar baribir chiqadi.")

        // ---------- 4. Bolalar ----------
        val kids = section("\uD83D\uDC76", "Bolalar", "Uxlash va uyg'otish vaqtlari")
        subTitle(kids, "Uxlash vaqti")
        note(kids, "Belgilangan vaqtda ekranda oy chiqadi va 2 marta aytiladi: «Bolalar, uxlash vaqti bo'ldi. Endi uxlang!»")
        bedBox = LinearLayout(this)
        bedBox.orientation = LinearLayout.VERTICAL
        kids.addView(bedBox, lp(MATCH, WRAP))
        refreshBeds()
        button(kids, "+  Uxlash vaqtini qo'shish") {
            pickTime(21 * 60) { m ->
                prefs.bedtimes = prefs.bedtimes + m
                refreshBeds()
            }
        }
        button(kids, "\uD83C\uDF19  Sinab ko'rish") { ClockService.start(this, ClockService.ACT_TEST_BED) }
        subTitle(kids, "Ertalabki uyg'otish")
        switchRow(kids, "Uyg'otish", prefs.wakeOn) { prefs.wakeOn = it }
        timeRow(kids, "Uyg'otish vaqti", prefs.wakeTime) { prefs.wakeTime = it }
        note(kids, "«Xayrli tong, bolajonlar! Turish vaqti bo'ldi.» va bugungi ob-havo aytiladi.")
        button(kids, "\uD83C\uDF05  Sinab ko'rish") { remoteAct("morning") }
        subTitle(kids, "Kun tartibi eslatmalari")
        note(kids, "Belgilangan vaqtda Madina ovozida aytiladi, masalan «Tish yuvish vaqti bo'ldi».")
        remBox = LinearLayout(this)
        remBox.orientation = LinearLayout.VERTICAL
        kids.addView(remBox, lp(MATCH, WRAP))
        refreshReminders()
        button(kids, "+  Eslatma qo'shish") {
            pickTime(19 * 60) { m ->
                @Suppress("DEPRECATION")
                android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
                    .setTitle(Util.hm(m) + " — nima deyilsin?")
                    .setItems(Uz.REMINDERS) { _, which ->
                        prefs.reminders = prefs.reminders + intArrayOf(m, which)
                        refreshReminders()
                    }
                    .show()
            }
        }
        button(kids, "\u23F0  Sinab ko'rish") { remoteAct("reminder") }
        subTitle(kids, "Chaqaloq monitori")
        switchRow(kids, "Chaqaloq monitori", prefs.babyOn) { on ->
            prefs.babyOn = on
            if (on && Build.VERSION.SDK_INT >= 23 &&
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
            ) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 9)
            reload()
        }
        chips(kids, "Sezgirlik", listOf("Past", "O'rta", "Yuqori"), prefs.babySens.coerceIn(0, 2)) { prefs.babySens = it }
        babyTv = tv(14f, Neu.MUTED)
        kids.addView(babyTv, lp(MATCH, WRAP))
        note(kids, "Xonada 2 soniyadan ko'p baland ovoz (yig'i) bo'lsa, Telegram'ga xabar va 10 soniyalik ovoz yozuvi keladi. Soatning o'z ovozi hisobga olinmaydi.")

        // ---------- 5. Ob-havo ----------
        val wb = section("\uD83C\uDF24", "Ob-havo", "Shahar, oyna, ertangi ob-havo")
        val cityTv = tv(16f, Neu.TEXT)
        cityTv.text = "Shahar: " + prefs.cityName
        wb.addView(cityTv, lp(MATCH, WRAP).apply { topMargin = dp(10) })
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val et = EditText(this)
        et.setSingleLine(true)
        et.hint = "Masalan: Xiva"
        et.setTextColor(Neu.TEXT)
        et.setHintTextColor(Neu.MUTED)
        et.setPadding(dp(18), dp(14), dp(18), dp(14))
        Neu.apply(et, dp(14).toFloat(), true, dp(4).toFloat())
        row.addView(et, LinearLayout.LayoutParams(0, WRAP, 1f))
        val find = Button(this)
        find.text = "Topish"
        find.isAllCaps = false
        find.setTextColor(Neu.ACCENT)
        find.stateListAnimator = null
        Neu.apply(find, dp(14).toFloat(), false, dp(5).toFloat())
        row.addView(find, lp(WRAP, dp(60)).apply { leftMargin = dp(6) })
        wb.addView(row, lp(MATCH, WRAP).apply { topMargin = dp(8); bottomMargin = dp(6) })
        find.setOnClickListener {
            val q = et.text.toString().trim()
            if (q.isEmpty()) return@setOnClickListener
            toast("Qidirilmoqda…")
            Thread {
                val r = try { Weather.geocode(q) } catch (e: Exception) { null }
                runOnUiThread {
                    if (r == null) {
                        toast("Topilmadi yoki internet yo'q")
                    } else {
                        prefs.cityName = q.replaceFirstChar { it.uppercaseChar() }
                        prefs.lat = r.second.toFloat()
                        prefs.lon = r.third.toFloat()
                        prefs.useGps = false
                        gpsSwitch?.isChecked = false
                        cityTv.text = "Shahar: " + prefs.cityName
                        toast("Topildi: " + r.first)
                        reload()
                    }
                }
            }.start()
        }
        gpsSwitch = switchRow(wb, "Joylashuvni telefon o'zi aniqlasin", prefs.useGps) { on ->
            if (on && Build.VERSION.SDK_INT >= 23 &&
                checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(
                    arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), 7
                )
            } else {
                prefs.useGps = on
                reload()
            }
        }
        val cardOpts = listOf("O'chiq", "Har 15 daqiqa", "Har 30 daqiqa", "Har soat")
        val cardVals = listOf(0, 15, 30, 60)
        chips(wb, "Ob-havo oynasini ko'rsatish", cardOpts, cardVals.indexOf(prefs.cardEvery).coerceAtLeast(0)) {
            prefs.cardEvery = cardVals[it]
        }
        switchRow(wb, "Dollar kursini ko'rsatish (Markaziy bank)", prefs.usdOn) { prefs.usdOn = it; reload() }
        button(wb, "\u2600\uFE0F  Ob-havoni hozir ko'rsatish") { ClockService.start(this, ClockService.ACT_TEST_WEATHER) }
        subTitle(wb, "Ertangi ob-havo")
        switchRow(wb, "Kechqurun aytish", prefs.tomorrowOn) { prefs.tomorrowOn = it }
        timeRow(wb, "Aytish vaqti", prefs.tomorrowTime) { prefs.tomorrowTime = it }
        button(wb, "\uD83C\uDF24  Sinab ko'rish") { remoteAct("tomorrow") }

        // ---------- 6. Namoz vaqtlari ----------
        val pb = section("\uD83D\uDD4C", "Namoz vaqtlari", "islom.uz taqvimi")
        val ptv = tv(15f, Neu.GREEN)
        val pt = State.prayer
        ptv.text = if (pt != null) "Bugun: " + Prayer.summary(pt) + "\n(" + State.prayerSrc + ")" else "Hisoblanmoqda…"
        pb.addView(ptv, lp(MATCH, WRAP).apply { topMargin = dp(4) })
        switchRow(pb, "Soat tagida ko'rsatish", prefs.prayerOn) { prefs.prayerOn = it }
        switchRow(pb, "islom.uz'dan olish", prefs.prayerOnline) { prefs.prayerOnline = it; reload() }
        val regBtn = button(pb, "Hudud: " + Prayer.display(prefs.prayerRegion)) { }
        regBtn.setOnClickListener {
            val names = Prayer.REGIONS.map { Prayer.display(it) }.toTypedArray()
            @Suppress("DEPRECATION")
            android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
                .setTitle("Hududni tanlang")
                .setItems(names) { _, which ->
                    prefs.prayerRegion = Prayer.REGIONS[which]
                    regBtn.text = "Hudud: " + names[which]
                    reload()
                    toast("islom.uz'dan yuklanmoqda…")
                }
                .show()
        }
        note(pb, "Vaqtlar islom.uz taqvimidan olinadi (oyiga bir marta yuklanib, telefonda saqlanadi). Internet bo'lmasa, shahar bo'yicha hisoblanadi. Ovozda aytish — «Ovoz» bo'limida.")
        switchRow(pb, "Namoz vaqtlarini Telegram'ga yuborish", prefs.prayerTg) { prefs.prayerTg = it }
        button(pb, "\uD83D\uDD4C  Sinab ko'rish") { remoteAct("prayer") }
        subTitle(pb, "Ramazon")
        chips(pb, "Ramazon rejimi", listOf("Avtomatik", "Yoqilgan", "O'chiq"), prefs.ramadanMode.coerceIn(0, 2)) { prefs.ramadanMode = it }
        note(pb, "Ramazonda soat tagida saharlik va iftorlikkacha qolgan vaqt ko'rinadi. Saharlikka 10 daqiqa qolganda, saharlik tugaganda va iftorlik vaqtida Madina aytadi. «Avtomatik» — hijriy taqvimda Ramazon oyi kelganda o'zi yoqiladi.")
        subTitle(pb, "Hijriy sana")
        note(pb, "Hijriy sana ekranda ko'rsatilmaydi — faqat Ramazon va hayitlarni aniqlash uchun ishlatiladi.")
        val adjOpts = listOf(-2, -1, 0, 1, 2)
        chips(pb, "Tuzatish (kun)", adjOpts.map { if (it > 0) "+$it" else it.toString() }, adjOpts.indexOf(prefs.hijriAdj).coerceAtLeast(0)) {
            prefs.hijriAdj = adjOpts[it]
        }
        hijriTv = tv(14f, Neu.MUTED)
        pb.addView(hijriTv, lp(MATCH, WRAP))

        // ---------- Bayramlar va tug'ilgan kunlar ----------
        val hol = section("\uD83C\uDF89", "Bayram va tug'ilgan kunlar", "Ertalab tabriklash")
        switchRow(hol, "Bayramlarda tabriklash", prefs.holidaysOn) { prefs.holidaysOn = it }
        note(hol, "Yangi yil, 8-mart, Navro'z, Mustaqillik, Ramazon va Qurbon hayiti va boshqalar. Tabrik uyg'otish vaqtida (uyg'otish o'chiq bo'lsa 08:00 da) aytiladi.")
        subTitle(hol, "Tug'ilgan kunlar")
        bdayBox = LinearLayout(this)
        bdayBox.orientation = LinearLayout.VERTICAL
        hol.addView(bdayBox, lp(MATCH, WRAP))
        refreshBirthdays()
        button(hol, "+  Tug'ilgan kun qo'shish") { addBirthday() }
        button(hol, "\uD83C\uDF89  Sinab ko'rish") { remoteAct("greeting") }
        note(hol, "Tug'ilgan kun egasining ismi ekranda yoziladi, Madina esa «Bugun oilamizda tug'ilgan kun! Tug'ilgan kuningiz muborak bo'lsin!» deydi.")

        subTitle(hol, "Juma va muborak kunlar")
        switchRow(hol, "Juma, Arafa kuni va Qadr kechasini eslatish", prefs.holyOn) { prefs.holyOn = it }
        note(hol, "Juma kunlari soat 08:00 da «Iltimos, vaqtni qadrlang» o'rniga «Juma muborak!» deyiladi. Arafa kuni va Qadr kechasi ham ertalab 08:00 da eslatiladi.")
        button(hol, "\uD83D\uDD4C  Juma tabrigini sinash") { remoteAct("juma") }

        // ---------- Yulduzchalar ----------
        val st = section("\u2B50", "Yulduzchalar", "Bolalarni rag'batlantirish")
        note(st, "Bolalarni qo'shing. Yaxshi ish qilganda «+1» bosing — soat Madina ovozida maqtaydi, nechta yulduzchasi borligini va nechanchi o'rinda ekanini aytadi. Yakshanba kuni 19:00 da hafta g'olibi tabriklanadi va yangi hafta boshlanadi. Telegram'da: «⭐ Yulduzcha» tugmasi.")
        kidBox = LinearLayout(this)
        kidBox.orientation = LinearLayout.VERTICAL
        st.addView(kidBox, lp(MATCH, WRAP))
        refreshKids()
        button(st, "+  Bola qo'shish") { addKidDialog() }
        button(st, "\uD83C\uDFC6  Hafta g'olibini hozir aytish (sinov)") { remoteAct("weekwin") }

        // ---------- Oila albomi ----------
        val al = section("\uD83D\uDDBC", "Oila albomi va slayd-shou", "Telegram'dan yuborilgan suratlar")
        albumTv = tv(15f, Neu.TEXT)
        al.addView(albumTv, lp(MATCH, WRAP).apply { topMargin = dp(6); bottomMargin = dp(6) })
        note(al, "Suratlarni Telegram botga yuboring — ular albomga qo'shiladi (ko'pi bilan 80 ta). Belgilangan vaqtda soat ekranida suratlar almashinib turadi, burchakda soat ko'rinadi. Ekranga bosilsa, 10 daqiqaga soatga qaytadi.")
        switchRow(al, "Slayd-shou", prefs.slideOn) { prefs.slideOn = it }
        timeRow(al, "Boshlanishi", prefs.slideFrom) { prefs.slideFrom = it }
        timeRow(al, "Tugashi", prefs.slideTo) { prefs.slideTo = it }
        val secs = listOf(10, 15, 30, 60)
        chips(al, "Har bir surat", secs.map { "$it s" }, secs.indexOf(prefs.slideSec).coerceAtLeast(0)) { prefs.slideSec = secs[it] }
        switchRow(al, "Faqat dam olish kunlari (shanba, yakshanba)", prefs.slideWeekend) { prefs.slideWeekend = it }
        button(al, "\uD83D\uDDBC  30 soniya sinab ko'rish") { remoteAct("fx:slide") }
        button(al, "\uD83D\uDDD1  Albomni tozalash") {
            Album.clear(this)
            albumTv?.text = "Albomda 0 ta surat"
        }

        // ---------- Televizor va ovozli yordamchi ----------
        Tv.init(this)
        val tvb = section("\uD83D\uDCFA", "Televizor pulti va «Tivi» yordamchi", "Android TV'ni Wi-Fi orqali boshqarish")
        tvTv = tv(15f, Neu.TEXT)
        tvb.addView(tvTv, lp(MATCH, WRAP).apply { topMargin = dp(6); bottomMargin = dp(6) })
        button(tvb, "\uD83D\uDCFA  Pultni ochish / televizorni ulash") {
            State.openPult = true
            finish()
        }
        note(tvb, "Soat ekranining chap pastidagi pult belgisini bosing. Birinchi marta: «Televizorni qidirish» → televizoringizni tanlang → televizor ekranida chiqqan 6 belgili kodni kiriting.")
        subTitle(tvb, "Ovozli yordamchi")
        switchRow(tvb, "«Hey TV», «TV» yoki «Televizor» deganda «Labbay» desin", prefs.assistOn) { on ->
            prefs.assistOn = on
            if (on && Build.VERSION.SDK_INT >= 23 &&
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
            ) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 9)
            reload()
        }
        switchRow(tvb, "Chaqirganda televizor ovozi vaqtincha o'chsin (buyruq aniq eshitiladi)", prefs.assistMute) { prefs.assistMute = it }
        switchRow(tvb, "Jimlik (uxlash) soatlarida yordamchi o'chiq", prefs.assistQuiet) { prefs.assistQuiet = it; reload() }
        asTv = tv(14f, Neu.MUTED)
        tvb.addView(asTv, lp(MATCH, WRAP))
        note(tvb, "Buyruqlar («Hey TV» deng, «Labbay» degach ayting):\n" +
            "• Kanalni oldinga / orqaga o'tkaz\n" +
            "• YouTube'ni oldinga / orqaga o'tkaz (keyingi / oldingi video)\n" +
            "• YouTube'ni och · Televizorni ko'rsat · Bosh ekranga qayt\n" +
            "• Ovozni balandlat / kamaytir → «Qanchaga?» → masalan «Ellik»\n" +
            "Birinchi yoqilganda o'zbekcha nutq modeli (51 MB) bir marta yuklab olinadi. Nutq telefonning o'zida, internetsiz taniladi.")
        button(tvb, "Televizorni uzish (boshqa televizor ulash uchun)") { remoteAct("tvforget") }

        // ---------- 7. Telegram va kamera ----------
        val tgb = section("\uD83D\uDCF1", "Telegram va kamera", "Internet orqali boshqarish")
        tgStatusTv = tv(15f, Neu.ACCENT, "sans-serif-medium")
        tgb.addView(tgStatusTv, lp(MATCH, WRAP).apply { topMargin = dp(4) })
        note(tgb, "1) Telegram'da @BotFather ga /newbot yozing va botga nom bering.\n" +
            "2) BotFather bergan tokenni shu yerga qo'ying va «Saqlash» ni bosing.\n" +
            "3) «Telegram'ni ulash» ni bosing, keyin 3 daqiqa ichida o'z telefoningizda botni ochib START tugmasini bosing. Tamom!")
        val trow = LinearLayout(this)
        trow.orientation = LinearLayout.HORIZONTAL
        trow.gravity = Gravity.CENTER_VERTICAL
        val tok = EditText(this)
        tok.setSingleLine(true)
        tok.hint = if (prefs.tgToken.isEmpty()) "Bot token" else "Token saqlangan ✓"
        tok.setTextColor(Neu.TEXT)
        tok.setHintTextColor(Neu.MUTED)
        tok.textSize = 14f
        tok.setPadding(dp(18), dp(14), dp(18), dp(14))
        Neu.apply(tok, dp(14).toFloat(), true, dp(4).toFloat())
        trow.addView(tok, LinearLayout.LayoutParams(0, WRAP, 1f))
        val save = Button(this)
        save.text = "Saqlash"
        save.isAllCaps = false
        save.setTextColor(Neu.ACCENT)
        save.stateListAnimator = null
        Neu.apply(save, dp(14).toFloat(), false, dp(5).toFloat())
        save.setOnClickListener {
            val t = tok.text.toString().trim()
            if (!Regex("^\\d+:[A-Za-z0-9_-]{30,}$").matches(t)) {
                toast("Token noto'g'ri ko'rinadi. BotFather bergan tokenni to'liq nusxalang.")
            } else {
                prefs.tgToken = t
                tok.setText("")
                tok.hint = "Token saqlangan ✓"
                reload()
                toast("Saqlandi. Endi «Telegram'ni ulash» tugmasini bosing.")
                if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(Manifest.permission.CAMERA), 8)
                }
            }
        }
        trow.addView(save, lp(WRAP, dp(60)).apply { leftMargin = dp(6) })
        tgb.addView(trow, lp(MATCH, WRAP).apply { topMargin = dp(8); bottomMargin = dp(6) })
        pairTv = tv(17f, Neu.ACCENT, "sans-serif-medium")
        pairTv?.gravity = Gravity.CENTER
        tgb.addView(pairTv, lp(MATCH, WRAP).apply { topMargin = dp(6) })
        button(tgb, "\uD83D\uDD17  Telegram'ni ulash") {
            if (prefs.tgToken.isEmpty()) {
                toast("Avval bot tokenini saqlang")
            } else {
                prefs.startPairing()
                toast("Endi telefoningizda botni oching va START ni bosing")
            }
        }
        note(tgb, "\u2022 Soat ekranining chap pastidagi barmoq izi tugmasi bosilsa — 15 soniyalik video sizga yuboriladi.\n" +
            "\u2022 Ovozli xabar yuborib, izohiga vaqt yozsangiz (masalan 19:00) — xabar o'sha vaqtda uyda eshittiriladi.")
        subTitle(tgb, "Kamera")
        switchRow(tgb, "Old kamera (ekran tomondagi)", prefs.camFront) { prefs.camFront = it; reload() }
        switchRow(tgb, "Harakat sezgich", prefs.motionOn) { prefs.motionOn = it; reload() }
        chips(tgb, "Sezgirlik", listOf("Past", "O'rta", "Yuqori"), prefs.motionSens.coerceIn(0, 2)) { prefs.motionSens = it }
        note(tgb, "Harakat sezilsa, surat Telegram'ga yuboriladi (eng ko'pi bilan daqiqasiga bir marta). Kamera ishlaganda ekranda «● Kamera» belgisi chiqadi.")
        button(tgb, "Kamera ruxsatini berish") {
            if (Build.VERSION.SDK_INT >= 23) requestPermissions(arrayOf(Manifest.permission.CAMERA), 8)
            else toast("Ruxsat bor")
        }
        button(tgb, "Telegram bog'lanishini uzish") {
            prefs.tgOwner = 0L
            toast("Uzildi. Qayta ulash uchun «Telegram'ni ulash» ni bosing")
        }

        // ---------- 8. Wi-Fi orqali ----------
        val rb = section("\uD83D\uDCF6", "Uydagi Wi-Fi orqali", "Boshqa telefondan sozlash")
        note(rb, "Shu Wi-Fi'ga ulangan telefon yoki kompyuter brauzerida quyidagi manzilni aynan shunday oching (http:// va :8080 bilan) va PIN kiriting. 5 marta xato kiritilsa, 15 daqiqaga qulflanadi.")
        val addr = tv(22f, Neu.ACCENT, "sans-serif-medium")
        addr.text = RemoteServer.address()
        val stTv = tv(14f, Neu.MUTED)
        stTv.text = "Server: tekshirilmoqda…"
        Thread {
            val ok = RemoteServer.selfTest()
            runOnUiThread {
                stTv.text = if (ok) "Server: ishlayapti \u2713  (agar boshqa telefon ochmasa — ikkalasi bitta Wi-Fi'da ekanini tekshiring)"
                else "Server: ishlamayapti (" + State.remoteStatus + ")"
                stTv.setTextColor(if (ok) Neu.GREEN else Neu.RED)
            }
        }.start()
        addr.setTextIsSelectable(true)
        rb.addView(addr, lp(MATCH, WRAP).apply { topMargin = dp(6) })
        rb.addView(stTv, lp(MATCH, WRAP).apply { topMargin = dp(4) })
        val pinTv = tv(20f, Neu.TEXT, "sans-serif-medium")
        pinTv.text = "PIN: " + prefs.pin
        rb.addView(pinTv, lp(MATCH, WRAP).apply { topMargin = dp(6); bottomMargin = dp(4) })
        switchRow(rb, "Masofadan sozlashga ruxsat", prefs.remoteOn) {
            prefs.remoteOn = it
            reload()
        }
        button(rb, "Yangi PIN yaratish") {
            prefs.pin = ""
            pinTv.text = "PIN: " + prefs.pin
            toast("Yangi PIN: " + prefs.pin)
        }

        // ---------- 9. Himoya va tizim ----------
        val hb = section("\uD83D\uDEE1", "Himoya va tizim", "Qizib ketish, ruxsatlar")
        tempNow = tv(16f, Neu.ORANGE, "sans-serif-medium")
        hb.addView(tempNow, lp(MATCH, WRAP).apply { topMargin = dp(4) })
        switchRow(hb, "Qizib ketishdan himoya", prefs.heatOn) { prefs.heatOn = it; reload() }
        seekRow(hb, "Yorug'likni kamaytirish", 33, 50, prefs.dimTemp, "°C") { prefs.dimTemp = it; reload() }
        seekRow(hb, "Ekranni bloklash", 36, 55, prefs.blockTemp, "°C") { prefs.blockTemp = it; reload() }
        seekRow(hb, "Blokdan qaytarish", 28, 45, prefs.resumeTemp, "°C") { prefs.resumeTemp = it; reload() }
        subTitle(hb, "Zaryad kam bo'lsa")
        switchRow(hb, "Zaryad kam bo'lsa ekranni bloklash", prefs.battLockOn) { prefs.battLockOn = it; reload() }
        val battOpts = listOf(10, 15, 20, 25, 30)
        chips(hb, "Bloklash chegarasi", battOpts.map { "$it%" }, battOpts.indexOf(prefs.battLockAt).coerceAtLeast(0)) {
            prefs.battLockAt = battOpts[it]
            reload()
        }
        note(hb, "Zaryadlovchi uzilgan va zaryad shu foizga tushsa, ekran bloklanadi. Zaryad olish boshlanishi bilan ekran o'zi yonadi va soat ko'rinadi.")
        adminBtn = button(hb, "Ekranni qulflash ruxsatini berish") { askAdmin() }
        subTitle(hb, "Launcher (asosiy ekran)")
        note(hb, "Nur Soat asosiy ekran bo'lsa, uy tugmasi bosilganda doim soat chiqadi. Boshqa ilovalar — soat ekraniga bir marta bosib «Ilovalar» orqali.")
        button(hb, "\uD83C\uDFE0  Nur Soat'ni asosiy ekran qilish") {
            try {
                startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
            } catch (e: Exception) {
                try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (x: Exception) { }
                toast("Sozlamalar → Ilovalar → Standart ilovalar → Asosiy ekran → Nur Soat")
            }
        }
        button(hb, "\u25A6  Ilovalar ro'yxati") { startActivity(Intent(this, AppsActivity::class.java)) }
        subTitle(hb, "Doimiy ishlashi uchun")
        if (Build.VERSION.SDK_INT >= 23) {
            button(hb, "Batareya tejash cheklovini olib tashlash") {
                try {
                    val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                    if (pm.isIgnoringBatteryOptimizations(packageName)) {
                        toast("Allaqachon olib tashlangan ✓")
                    } else {
                        startActivity(
                            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                        )
                    }
                } catch (e: Exception) { toast("Bu telefonda ochilmadi") }
            }
            button(hb, "Boshqa ilovalar ustida ochilishga ruxsat") {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                } catch (e: Exception) { toast("Bu telefonda ochilmadi") }
            }
        }
        button(hb, "Telefon sozlamalari") {
            try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (e: Exception) { }
        }
        note(hb, "Maslahat: Uy tugmasi bosilganda ham soat chiqishi uchun telefon so'rasa «Nur Soat» ni asosiy ekran qilib tanlang.")
    }

    private fun listRow(box: LinearLayout, text: String, onDel: () -> Unit) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = dp(52)
        val t = tv(16f, Neu.TEXT)
        t.text = text
        row.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        val del = tv(15f, Neu.RED)
        del.text = "O'chirish"
        del.setPadding(dp(12), dp(8), dp(12), dp(8))
        del.setOnClickListener { onDel() }
        row.addView(del, lp(WRAP, WRAP))
        box.addView(row, lp(MATCH, WRAP))
    }

    private fun refreshKids() {
        kidBox.removeAllViews()
        val l = prefs.kids
        if (l.isEmpty()) {
            val t = tv(15f, Neu.MUTED)
            t.text = "Hali bola qo'shilmagan"
            kidBox.addView(t, lp(MATCH, WRAP).apply { topMargin = dp(6); bottomMargin = dp(6) })
            return
        }
        for (k in l) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.minimumHeight = dp(56)
            val t = tv(17f, Neu.TEXT)
            t.text = k.name + "   \u2B50 " + k.week + "   (jami " + k.total + ")"
            row.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
            fun btn(txt: String, col: Int, act: () -> Unit) {
                val b = tv(17f, col, "sans-serif-medium")
                b.text = txt
                b.gravity = Gravity.CENTER
                b.setPadding(dp(12), dp(8), dp(12), dp(8))
                b.background = NeuDrawable(dp(14).toFloat(), false, dp(3).toFloat())
                b.setOnClickListener { act() }
                row.addView(b, lp(WRAP, WRAP).apply { leftMargin = dp(8) })
            }
            btn("+1", 0xFFE0A100.toInt()) {
                remoteAct("star:+:" + k.name)
                h.postDelayed({ refreshKids() }, 500L)
            }
            btn("\u22121", Neu.MUTED) {
                remoteAct("star:-:" + k.name)
                h.postDelayed({ refreshKids() }, 500L)
            }
            btn("\u2715", Neu.RED) {
                @Suppress("DEPRECATION")
                android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
                    .setMessage(k.name + " ro'yxatdan o'chirilsinmi?")
                    .setPositiveButton("O'chirish") { _, _ ->
                        remoteAct("kiddel:" + k.name)
                        h.postDelayed({ refreshKids() }, 500L)
                    }
                    .setNegativeButton("Bekor", null)
                    .show()
            }
            kidBox.addView(row, lp(MATCH, WRAP))
        }
    }

    @Suppress("DEPRECATION")
    private fun addKidDialog() {
        val et = EditText(this)
        et.hint = "Ism (masalan: Ali)"
        et.setSingleLine(true)
        et.setPadding(dp(20), dp(16), dp(20), dp(16))
        android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle("Bolaning ismi")
            .setView(et)
            .setPositiveButton("Qo'shish") { _, _ ->
                val n = et.text.toString().trim()
                if (n.isNotEmpty()) {
                    remoteAct("kidadd:" + n)
                    if (Uz.NAMES.none { it.equals(n, true) }) toast("«$n» ismi Madina ovozida yo'q — ekranda yoziladi, ovozda ismsiz aytiladi")
                    h.postDelayed({ refreshKids() }, 500L)
                }
            }
            .setNegativeButton("Bekor", null)
            .show()
    }

    private fun refreshReminders() {
        remBox.removeAllViews()
        val l = prefs.reminders
        if (l.isEmpty()) {
            val t = tv(15f, Neu.MUTED)
            t.text = "Hali eslatma qo'shilmagan"
            remBox.addView(t, lp(MATCH, WRAP).apply { topMargin = dp(6); bottomMargin = dp(6) })
            return
        }
        for (r in l) {
            listRow(remBox, "\u23F0  " + Util.hm(r[0]) + "  " + Uz.REMINDERS[r[1]]) {
                prefs.reminders = prefs.reminders.filter { !(it[0] == r[0] && it[1] == r[1]) }
                refreshReminders()
            }
        }
    }

    private fun refreshBirthdays() {
        bdayBox.removeAllViews()
        val l = prefs.birthdays
        if (l.isEmpty()) {
            val t = tv(15f, Neu.MUTED)
            t.text = "Hali qo'shilmagan"
            bdayBox.addView(t, lp(MATCH, WRAP).apply { topMargin = dp(6); bottomMargin = dp(6) })
            return
        }
        for (b in l) {
            val md = b.first.split("-")
            val txt = (md.getOrNull(1) ?: "") + "-" + (Uz.months.getOrNull((md.getOrNull(0)?.toIntOrNull() ?: 1) - 1) ?: "")
            listRow(bdayBox, "\uD83C\uDF82  " + b.second + " — " + txt) {
                prefs.birthdays = prefs.birthdays.filter { it != b }
                refreshBirthdays()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun addBirthday() {
        val et = EditText(this)
        et.hint = "Ism (masalan: Ali)"
        et.setSingleLine(true)
        et.setPadding(dp(20), dp(16), dp(20), dp(16))
        android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle("Kimning tug'ilgan kuni?")
            .setView(et)
            .setPositiveButton("Keyingi") { _, _ ->
                val name = et.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                val c = java.util.Calendar.getInstance()
                android.app.DatePickerDialog(this, android.R.style.Theme_Material_Light_Dialog_Alert, { _, _, m, d ->
                    prefs.birthdays = prefs.birthdays + Pair((m + 1).toString() + "-" + d, name)
                    refreshBirthdays()
                }, c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH), c.get(java.util.Calendar.DAY_OF_MONTH)).show()
            }
            .setNegativeButton("Bekor", null)
            .show()
    }

    private fun refreshBeds() {
        bedBox.removeAllViews()
        val beds = prefs.bedtimes
        if (beds.isEmpty()) {
            val t = tv(15f, Neu.MUTED)
            t.text = "Hali vaqt qo'shilmagan"
            bedBox.addView(t, lp(MATCH, WRAP).apply { topMargin = dp(8); bottomMargin = dp(8) })
            return
        }
        for (m in beds) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.minimumHeight = dp(56)
            val t = tv(26f, Neu.TEXT, "sans-serif-light")
            t.text = "🌙  " + Util.hm(m)
            row.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
            val del = tv(15f, Neu.RED)
            del.text = "O'chirish"
            del.setPadding(dp(12), dp(8), dp(12), dp(8))
            del.setOnClickListener {
                prefs.bedtimes = prefs.bedtimes.filter { it != m }
                refreshBeds()
            }
            row.addView(del, lp(WRAP, WRAP))
            bedBox.addView(row, lp(MATCH, WRAP))
        }
    }

    private fun adminComponent() = ComponentName(this, AdminReceiver::class.java)

    private fun updateAdmin() {
        if (!this::adminBtn.isInitialized) return
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        adminBtn.text = if (dpm.isAdminActive(adminComponent())) "Qulflash ruxsati berilgan ✓" else "Ekranni qulflash ruxsatini berish"
    }

    private fun askAdmin() {
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        if (dpm.isAdminActive(adminComponent())) {
            toast("Ruxsat allaqachon berilgan")
            return
        }
        try {
            val i = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent())
            i.putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Telefon qizib ketganda Nur Soat ekranni qulflab, uni sovutadi."
            )
            startActivity(i)
        } catch (e: Exception) {
            toast("Bu telefonda ochilmadi")
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 7) {
            val ok = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            prefs.useGps = ok
            gpsSwitch?.isChecked = ok
            if (!ok) toast("Ruxsat berilmadi — shahar nomi bo'yicha ishlaydi")
            reload()
        }
    }
}
