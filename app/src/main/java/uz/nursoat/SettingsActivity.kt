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
    private lateinit var tempNow: TextView
    private lateinit var voiceTv: TextView
    private lateinit var adminBtn: Button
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
            voiceTv.text = "Ishlatilayotgan ovoz: " + (if (State.voiceName.isEmpty()) "aniqlanmoqda…" else State.voiceName)
            h.postDelayed(this, 2000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        accent = Util.color(prefs.colorIndex)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(0xFF05070D.toInt())
        list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(16), dp(20), dp(16), dp(40))
        scroll.addView(list, ViewGroup.LayoutParams(MATCH, WRAP))
        setContentView(scroll)
        build()
    }

    override fun onResume() {
        super.onResume()
        h.post(live)
        updateAdmin()
    }

    override fun onPause() {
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

    // ---------------- Bloklar ----------------

    private fun section(title: String): LinearLayout {
        val t = tv(13f, accent, "sans-serif-medium")
        t.text = title.uppercase(Locale.ROOT)
        t.letterSpacing = 0.1f
        list.addView(t, lp(WRAP, WRAP).apply { topMargin = dp(22); bottomMargin = dp(8); leftMargin = dp(6) })
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(8), dp(16), dp(8))
        box.background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(0xFF101827.toInt())
            setStroke(dp(1), 0x1FFFFFFF)
        }
        list.addView(box, lp(MATCH, WRAP))
        return box
    }

    private fun note(box: LinearLayout, text: String) {
        val t = tv(13f, 0x88FFFFFF.toInt())
        t.text = text
        box.addView(t, lp(MATCH, WRAP).apply { topMargin = dp(4); bottomMargin = dp(8) })
    }

    private fun switchRow(box: LinearLayout, label: String, value: Boolean, onChange: (Boolean) -> Unit): Switch {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = dp(52)
        val t = tv(16f, 0xFFFFFFFF.toInt())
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
        val t = tv(16f, 0xFFFFFFFF.toInt())
        t.text = "$label: $value$suffix"
        box.addView(t, lp(MATCH, WRAP).apply { topMargin = dp(10) })
        val sb = SeekBar(this)
        sb.max = max - min
        sb.progress = (value - min).coerceIn(0, max - min)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                t.text = "$label: ${p + min}$suffix"
                if (fromUser) onChange(p + min)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        box.addView(sb, lp(MATCH, dp(44)))
    }

    private fun chips(box: LinearLayout, label: String?, options: List<String>, selected: Int, colors: IntArray? = null, onSelect: (Int) -> Unit) {
        if (label != null) {
            val t = tv(16f, 0xFFFFFFFF.toInt())
            t.text = label
            box.addView(t, lp(MATCH, WRAP).apply { topMargin = dp(10) })
        }
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        hs.addView(row)
        val views = ArrayList<TextView>()
        var sel = selected
        fun paint() {
            for (i in views.indices) {
                val v = views[i]
                val on = i == sel
                val col = colors?.get(i) ?: accent
                v.background = GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(if (on) Util.withAlpha(col, 0x40) else 0x14FFFFFF)
                    setStroke(dp(if (on) 2 else 1), if (on) col else 0x33FFFFFF)
                }
                v.setTextColor(if (colors != null) col else if (on) 0xFFFFFFFF.toInt() else 0xAAFFFFFF.toInt())
            }
        }
        for (i in options.indices) {
            val v = tv(15f, 0xFFFFFFFF.toInt())
            v.text = options[i]
            v.setPadding(dp(16), dp(9), dp(16), dp(9))
            v.setOnClickListener {
                sel = i
                paint()
                onSelect(i)
            }
            row.addView(v, lp(WRAP, WRAP).apply { rightMargin = dp(8) })
            views.add(v)
        }
        paint()
        box.addView(hs, lp(MATCH, WRAP).apply { topMargin = dp(8); bottomMargin = dp(8) })
    }

    private fun timeRow(box: LinearLayout, label: String, value: Int, onChange: (Int) -> Unit) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = dp(52)
        val t = tv(16f, 0xFFFFFFFF.toInt())
        t.text = label
        row.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        val v = tv(18f, accent, "sans-serif-medium")
        v.text = Util.hm(value)
        v.setPadding(dp(14), dp(8), dp(14), dp(8))
        v.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(0x14FFFFFF)
        }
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
            this, android.R.style.Theme_Material_Dialog_Alert,
            { _, hh, mm -> done(hh * 60 + mm) },
            value / 60, value % 60, true
        ).show()
    }

    private fun button(box: LinearLayout, text: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.isAllCaps = false
        b.textSize = 15f
        b.setTextColor(0xFFFFFFFF.toInt())
        b.background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(Util.withAlpha(accent, 0x38))
            setStroke(dp(1), Util.withAlpha(accent, 0x99))
        }
        b.setOnClickListener { onClick() }
        box.addView(b, lp(MATCH, dp(50)).apply { topMargin = dp(8); bottomMargin = dp(8) })
        return b
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    // ---------------- Sahifa ----------------

    private fun build() {
        val title = tv(28f, 0xFFFFFFFF.toInt(), "sans-serif-light")
        title.text = "Sozlamalar"
        list.addView(title, lp(WRAP, WRAP).apply { leftMargin = dp(6) })
        val sub = tv(14f, 0x88FFFFFF.toInt())
        sub.text = "Nur Soat 1.0 — o'zgarishlar darhol saqlanadi"
        list.addView(sub, lp(WRAP, WRAP).apply { leftMargin = dp(6); topMargin = dp(4) })

        // Ko'rinish
        val look = section("Ko'rinish")
        chips(look, "Soat rangi", Util.colorNames.toList(), prefs.colorIndex, Util.colors) { prefs.colorIndex = it }
        switchRow(look, "Soniyalarni ko'rsatish", prefs.showSeconds) { prefs.showSeconds = it }
        switchRow(look, "24 soatlik format", prefs.use24) { prefs.use24 = it }
        switchRow(look, "Ekranni asrash (soat ozgina siljib turadi)", prefs.shiftOn) { prefs.shiftOn = it }

        // Yorqinlik
        val br = section("Ekran yorqinligi")
        seekRow(br, "Kunduzi", 5, 100, prefs.dayBright, "%") { prefs.dayBright = it }
        seekRow(br, "Kechasi", 1, 60, prefs.nightBright, "%") { prefs.nightBright = it }
        switchRow(br, "Quyosh botishi / chiqishi bo'yicha", prefs.sunMode) { prefs.sunMode = it }
        timeRow(br, "Kechki rejim boshlanishi", prefs.nightStart) { prefs.nightStart = it }
        timeRow(br, "Kunduzgi rejim boshlanishi", prefs.nightEnd) { prefs.nightEnd = it }
        note(br, "Quyosh rejimi yoqilsa, vaqtlar o'rniga shu joydagi quyosh botishi va chiqishi ishlatiladi.")

        // Ovoz
        val snd = section("Ovoz")
        switchRow(snd, "Har soatni ovozda aytish", prefs.hourlyChime) { prefs.hourlyChime = it }
        switchRow(snd, "Tunda jim turish", prefs.quietOn) { prefs.quietOn = it }
        switchRow(snd, "Jimlik bolalar uxlash vaqtidan boshlansin", prefs.quietFromBed) { prefs.quietFromBed = it }
        timeRow(snd, "Jimlik boshlanishi (uxlash vaqti bo'lmasa)", prefs.quietStart) { prefs.quietStart = it }
        timeRow(snd, "Jimlik tugashi", prefs.quietEnd) { prefs.quietEnd = it }
        note(snd, "Jimlik paytida soat ham, ob-havo ham ovoz chiqarmaydi. Faqat bolalar uxlash vaqti eslatmasi aytiladi.")
        switchRow(snd, "Ob-havo va tavsiyani ovozda aytish", prefs.weatherVoice) { prefs.weatherVoice = it }
        seekRow(snd, "Ovoz balandligi", 0, 100, prefs.volume, "%") { prefs.volume = it }
        val voices = listOf("auto", "uz", "tr", "ru")
        chips(snd, "Zaxira ovoz tili", listOf("Avto", "O'zbek", "Turk", "Rus"), voices.indexOf(prefs.voice).coerceAtLeast(0)) {
            prefs.voice = voices[it]
            reload()
        }
        voiceTv = tv(13f, 0x88FFFFFF.toInt())
        snd.addView(voiceTv, lp(MATCH, WRAP))
        note(
            snd,
            "Ilova ichida tayyor o'zbek ovozi bor — telefonga hech narsa o'rnatish shart emas. " +
                "Faqat yozuvi yo'q kamdan-kam gaplar uchun telefonning ovozi (quyidagi til) ishlatiladi."
        )
        button(snd, "\uD83D\uDD0A  Soatni aytib ko'rish") { ClockService.start(this, ClockService.ACT_TEST_SPEAK) }
        button(snd, "\u2600\uFE0F  Ob-havoni hozir ko'rsatish") { ClockService.start(this, ClockService.ACT_TEST_WEATHER) }

        // Bolalar
        val kids = section("Bolalar uxlash vaqti")
        note(kids, "Belgilangan vaqtda ekranda oy chiqadi va 3 marta aytiladi: «Bolalar, uxlash vaqti bo'ldi. Endi uxlang!»")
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
        button(kids, "🌙  Hozir sinab ko'rish") { ClockService.start(this, ClockService.ACT_TEST_BED) }

        // Ertalab
        val mb = section("Ertalabki uyg'otish")
        switchRow(mb, "Uyg'otish", prefs.wakeOn) { prefs.wakeOn = it }
        timeRow(mb, "Uyg'otish vaqti", prefs.wakeTime) { prefs.wakeTime = it }
        note(mb, "«Xayrli tong, bolajonlar! Turish vaqti bo'ldi.» va bugungi ob-havo aytiladi.")
        button(mb, "\uD83C\uDF05  Hozir sinab ko'rish") { remoteAct("morning") }

        // Namoz
        val pb = section("Namoz vaqtlari")
        val ptv = tv(15f, 0xFFB8F5D6.toInt())
        val pt = State.prayer
        ptv.text = if (pt != null) "Bugun: " + Prayer.summary(pt) + "\n(" + State.prayerSrc + ")" else "Hisoblanmoqda…"
        pb.addView(ptv, lp(MATCH, WRAP).apply { topMargin = dp(10) })
        switchRow(pb, "Namoz vaqtini ko'rsatish", prefs.prayerOn) { prefs.prayerOn = it }
        switchRow(pb, "islom.uz'dan olish", prefs.prayerOnline) { prefs.prayerOnline = it; reload() }
        val regBtn = button(pb, "Hudud: " + Prayer.display(prefs.prayerRegion)) { }
        regBtn.setOnClickListener {
            val names = Prayer.REGIONS.map { Prayer.display(it) }.toTypedArray()
            @Suppress("DEPRECATION")
            android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Hududni tanlang")
                .setItems(names) { _, which ->
                    prefs.prayerRegion = Prayer.REGIONS[which]
                    regBtn.text = "Hudud: " + names[which]
                    reload()
                    toast("islom.uz'dan yuklanmoqda…")
                }
                .show()
        }
        switchRow(pb, "Ovozda aytish", prefs.prayerVoice) { prefs.prayerVoice = it }
        switchRow(pb, "Jimlik paytida ham aytish (Bomdod)", prefs.prayerInQuiet) { prefs.prayerInQuiet = it }
        note(pb, "Vaqtlar islom.uz taqvimidan olinadi (oyiga bir marta yuklanib, telefonda saqlanadi). Internet bo'lmasa, shahar bo'yicha hisoblanadi.")
        button(pb, "\uD83D\uDD4C  Sinab ko'rish") { remoteAct("prayer") }

        // Ertangi ob-havo
        val tb = section("Ertangi ob-havo")
        switchRow(tb, "Kechqurun aytish", prefs.tomorrowOn) { prefs.tomorrowOn = it }
        timeRow(tb, "Aytish vaqti", prefs.tomorrowTime) { prefs.tomorrowTime = it }
        button(tb, "\uD83C\uDF24  Hozir sinab ko'rish") { remoteAct("tomorrow") }

        // Zaryadlovchi
        val cb = section("Zaryadlovchi")
        switchRow(cb, "Uzilganda ogohlantirish", prefs.chargerOn) { prefs.chargerOn = it }
        switchRow(cb, "Jimlik paytida ham aytish", prefs.chargerInQuiet) { prefs.chargerInQuiet = it }
        button(cb, "\uD83D\uDD0C  Sinab ko'rish") { remoteAct("charger") }

        // Ob-havo
        val wb = section("Ob-havo")
        val cityTv = tv(16f, 0xFFFFFFFF.toInt())
        cityTv.text = "Shahar: " + prefs.cityName
        wb.addView(cityTv, lp(MATCH, WRAP).apply { topMargin = dp(10) })
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val et = EditText(this)
        et.setSingleLine(true)
        et.hint = "Masalan: Jizzax"
        et.setTextColor(0xFFFFFFFF.toInt())
        et.setHintTextColor(0x66FFFFFF)
        et.setPadding(dp(14), dp(10), dp(14), dp(10))
        et.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(0x14FFFFFF)
        }
        row.addView(et, LinearLayout.LayoutParams(0, WRAP, 1f))
        val find = Button(this)
        find.text = "Topish"
        find.isAllCaps = false
        find.setTextColor(0xFFFFFFFF.toInt())
        find.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(Util.withAlpha(accent, 0x50))
        }
        row.addView(find, lp(WRAP, dp(46)).apply { leftMargin = dp(8) })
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
        note(wb, "Ob-havo oynasi 30 soniya turadi: emoji, katta gradus va ko'chaga chiqish bo'yicha tavsiya. Keyin yana soat ko'rinadi. Oynaga bosilsa darhol yopiladi.")

        // Harorat
        val hb = section("Qizib ketishdan himoya")
        tempNow = tv(16f, 0xFFFFC44D.toInt(), "sans-serif-medium")
        hb.addView(tempNow, lp(MATCH, WRAP).apply { topMargin = dp(10) })
        switchRow(hb, "Himoya yoqilgan", prefs.heatOn) { prefs.heatOn = it; reload() }
        seekRow(hb, "Yorug'likni kamaytirish", 33, 50, prefs.dimTemp, "°C") { prefs.dimTemp = it; reload() }
        seekRow(hb, "Ekranni bloklash", 36, 55, prefs.blockTemp, "°C") { prefs.blockTemp = it; reload() }
        seekRow(hb, "Blokdan qaytarish", 28, 45, prefs.resumeTemp, "°C") { prefs.resumeTemp = it; reload() }
        note(
            hb,
            "Bloklash uchun pastdagi ruxsatni bering — shunda telefon xuddi tugma bosilgandek qulflanadi. " +
                "Ruxsatsiz ham ekran butunlay qorayadi. Harorat tushgach soat o'zi qaytadi."
        )
        adminBtn = button(hb, "Ekranni qulflash ruxsatini berish") { askAdmin() }

        // Masofadan
        val rb = section("Boshqa telefondan sozlash")
        note(rb, "Shu Wi-Fi'ga ulangan istalgan telefon yoki kompyuter brauzerida (Chrome, Safari) quyidagi manzilni aynan shunday yozib oching (http:// va :8080 bilan) va PIN kiriting. Hech narsa o'rnatish shart emas.")
        val addr = tv(22f, accent, "sans-serif-medium")
        addr.text = RemoteServer.address()
        val stTv = tv(14f, 0xAAFFFFFF.toInt())
        stTv.text = "Server: tekshirilmoqda…"
        Thread {
            val ok = RemoteServer.selfTest()
            runOnUiThread {
                stTv.text = if (ok) "Server: ishlayapti \u2713  (agar boshqa telefon ochmasa — ikkalasi bitta Wi-Fi'da ekanini tekshiring)"
                else "Server: ishlamayapti (" + State.remoteStatus + ")"
                stTv.setTextColor(if (ok) 0xFF7FE3B0.toInt() else 0xFFFF8A6B.toInt())
            }
        }.start()
        addr.setTextIsSelectable(true)
        rb.addView(addr, lp(MATCH, WRAP).apply { topMargin = dp(6) })
        rb.addView(stTv, lp(MATCH, WRAP).apply { topMargin = dp(4) })
        val pinTv = tv(20f, 0xFFFFFFFF.toInt(), "sans-serif-medium")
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

        val ob = section("Doimiy ishlashi uchun")
        if (Build.VERSION.SDK_INT >= 23) {
            button(ob, "Batareya tejash cheklovini olib tashlash") {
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
            button(ob, "Boshqa ilovalar ustida ochilishga ruxsat") {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                } catch (e: Exception) { toast("Bu telefonda ochilmadi") }
            }
        }
        button(ob, "Telefon sozlamalari") {
            try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (e: Exception) { }
        }
        note(
            ob,
            "Maslahat: Uy tugmasi bosilganda ham soat chiqishi uchun telefon so'rasa «Nur Soat» ni asosiy ekran qilib tanlang."
        )
    }

    private fun refreshBeds() {
        bedBox.removeAllViews()
        val beds = prefs.bedtimes
        if (beds.isEmpty()) {
            val t = tv(15f, 0x88FFFFFF.toInt())
            t.text = "Hali vaqt qo'shilmagan"
            bedBox.addView(t, lp(MATCH, WRAP).apply { topMargin = dp(8); bottomMargin = dp(8) })
            return
        }
        for (m in beds) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.minimumHeight = dp(56)
            val t = tv(26f, 0xFFFFE7A8.toInt(), "sans-serif-light")
            t.text = "🌙  " + Util.hm(m)
            row.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
            val del = tv(15f, 0xFFFF7A6B.toInt())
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
