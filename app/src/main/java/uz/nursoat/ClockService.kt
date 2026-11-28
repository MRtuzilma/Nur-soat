package uz.nursoat

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Fonda doim ishlaydi: har soatni aytadi, bolalar uxlash vaqtini eslatadi,
 * ob-havoni yangilaydi va telefon haroratini kuzatadi.
 */
class ClockService : Service() {

    private val h = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs
    private var speaker: Speaker? = null
    private var remote: RemoteServer? = null
    private var lastAttempt = 0L
    private var lastNotifText = ""

    private val batteryRx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            onBattery(i)
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            try { onMinute() } catch (e: Exception) { }
            scheduleTick()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        startForeground(NOTIF_ID, buildNotif("Soat ishlayapti"))
        speaker = Speaker(this)
        loadCachedWeather()
        val sticky = registerReceiver(batteryRx, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (sticky != null) onBattery(sticky)
        scheduleTick()
        refreshWeather(true)
        updateRemote()
        try { prayerTimes(Calendar.getInstance()) } catch (e: Exception) { }
    }

    /** Boshqa telefondan boshqarish serverini yoqish/o'chirish */
    private fun updateRemote() {
        if (prefs.remoteOn) {
            if (remote == null) {
                remote = RemoteServer(this) { a -> onRemote(a) }
                remote?.start()
            }
        } else {
            remote?.stop()
            remote = null
        }
    }

    private fun onRemote(a: String) {
        when (a) {
            "speak" -> { speaker?.applyLanguage(); testSpeak() }
            "weather" -> { speaker?.applyLanguage(); testWeather() }
            "bed" -> bedtime()
            "morning" -> { speaker?.applyLanguage(); morning() }
            "tomorrow" -> { speaker?.applyLanguage(); tomorrow(true) }
            "prayer" -> {
                val pt = prayerTimes(Calendar.getInstance())
                showEvent(R.drawable.w_mosque, "Peshin vaqti", Uz.PRAYER_TEXT[2] + "\n" + Prayer.summary(pt), 0xFF7FE3B0.toInt(), 30000L)
                speaker?.announce(listOf(Uz.PRAYER_TEXT[2]), true)
            }
            "charger" -> {
                showEvent(R.drawable.w_plug, "Zaryadlovchi uzildi", "Iltimos, telefonni quvvatga ulang", 0xFFFFC44D.toInt(), 20000L)
                speaker?.announce(listOf(Uz.CHARGER_OFF), true)
            }
            "reload" -> {
                prayFetchAt = 0L
                prayerDay = ""
                try { prayerTimes(Calendar.getInstance()) } catch (e: Exception) { }
                speaker?.applyLanguage()
                refreshWeather(true)
                State.batteryTemp.let { if (it > 0f) evaluateHeat(it) }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACT_TEST_SPEAK -> {
                speaker?.applyLanguage()
                testSpeak()
            }
            ACT_TEST_BED -> bedtime()
            ACT_DO -> onRemote(intent?.getStringExtra("a") ?: "")
            ACT_TEST_WEATHER -> {
                speaker?.applyLanguage()
                testWeather()
            }
            ACT_RELOAD -> {
                updateRemote()
                prayFetchAt = 0L
                prayerDay = ""
                try { prayerTimes(Calendar.getInstance()) } catch (e: Exception) { }
                speaker?.applyLanguage()
                refreshWeather(true)
                State.batteryTemp.let { if (it > 0f) evaluateHeat(it) }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        try { unregisterReceiver(batteryRx) } catch (e: Exception) { }
        speaker?.shutdown()
        remote?.stop()
        super.onDestroy()
    }

    // ---------------- Vaqt ----------------

    private fun scheduleTick() {
        h.removeCallbacks(tick)
        val now = System.currentTimeMillis()
        h.postDelayed(tick, 60000L - now % 60000L + 300L)
    }

    private fun onMinute() {
        val cal = Calendar.getInstance()
        val hh = cal.get(Calendar.HOUR_OF_DAY)
        val mm = cal.get(Calendar.MINUTE)
        val nowMin = hh * 60 + mm
        val dayKey = SimpleDateFormat("yyyyMMdd", Locale.US).format(cal.time)

        val bat = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (bat != null) onBattery(bat)

        val beds = prefs.bedtimes
        val bedNow = beds.contains(nowMin)
        val slotKey = "$dayKey-$nowMin"
        if (prefs.lastChime == slotKey) return
        prefs.lastChime = slotKey

        if (bedNow) {
            bedtime()
            return
        }

        // Jimlik: bolalar uxlash vaqtidan ertalab soat 6:00 gacha (sozlasa bo'ladi)
        val qStart = if (prefs.quietFromBed) (beds.minOrNull() ?: prefs.quietStart) else prefs.quietStart
        val quiet = prefs.quietOn && Util.inRange(nowMin, qStart, prefs.quietEnd)

        // Ertalabki uyg'otish
        if (prefs.wakeOn && nowMin == prefs.wakeTime) {
            morning()
            return
        }

        // Namoz vaqtlari
        val pt = prayerTimes(cal)
        if (prefs.prayerOn) {
            for (i in pt.indices) {
                if (i == 1 || pt[i] != nowMin) continue
                showEvent(R.drawable.w_mosque, Prayer.NAMES[i] + " vaqti",
                    Uz.PRAYER_TEXT[i] + "\n" + Prayer.summary(pt), 0xFF7FE3B0.toInt(), 120000L)
                if (prefs.prayerVoice && (!quiet || prefs.prayerInQuiet)) {
                    speaker?.announce(listOf(Uz.PRAYER_TEXT[i]), true)
                }
                return
            }
        }

        // Ertangi ob-havo
        if (prefs.tomorrowOn && nowMin == prefs.tomorrowTime) {
            tomorrow(!quiet)
            return
        }

        val texts = ArrayList<String>()
        if (mm == 0 && prefs.hourlyChime) {
            texts.add(Uz.hourPhrase(hh))
            texts.add(Uz.VALUE_TIME)
        }
        val every = prefs.cardEvery
        if (every > 0 && nowMin % every == 0) {
            val w = State.weather
            if (w != null && System.currentTimeMillis() - w.fetched < 3 * 3600 * 1000L) {
                showWeatherCard()
                if (prefs.weatherVoice) texts.addAll(Weather.phraseParts(w))
            }
        }
        if (texts.isNotEmpty() && !quiet) speaker?.announce(texts, true)

        // Ob-havo oynasi chiqishidan 5 daqiqa oldin yangilanadi
        val age = System.currentTimeMillis() - prefs.weatherTime
        if (mm % 30 == 25 || age > 35 * 60 * 1000L) refreshWeather(mm % 30 == 25)
    }

    private fun showWeatherCard() {
        if (State.heat == 0 && State.bedtimeUntil < System.currentTimeMillis()) {
            State.cardUntil = System.currentTimeMillis() + 30000L
        }
    }

    private var prayerDay = ""
    private var prayerCache = IntArray(6)

    private var prayFetchAt = 0L

    private fun prayerTimes(cal: Calendar): IntArray {
        val month = cal.get(Calendar.MONTH) + 1
        val dayN = cal.get(Calendar.DAY_OF_MONTH)
        val region = prefs.prayerRegion
        val key = region + "|" + month
        val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(cal.time) + prefs.lat + prefs.lon +
            prefs.prayerOnline + key + prefs.prayKey
        if (day != prayerDay) {
            var online: IntArray? = null
            if (prefs.prayerOnline && prefs.prayKey == key) online = Prayer.parseDay(prefs.prayJson, month, dayN)
            if (online != null) {
                prayerCache = online
                State.prayerSrc = "islom.uz · " + Prayer.display(region)
            } else {
                val loc = if (prefs.useGps) lastLocation() else null
                val lat = loc?.latitude ?: prefs.lat.toDouble()
                val lon = loc?.longitude ?: prefs.lon.toDouble()
                prayerCache = Prayer.times(cal, lat, lon)
                State.prayerSrc = "hisoblangan · " + prefs.cityName
            }
            prayerDay = day
        }
        // islom.uz ma'lumoti yo'q yoki eskirgan bo'lsa — yuklab olamiz (30 daqiqada bir urinish)
        if (prefs.prayerOnline && prefs.prayKey != key) fetchPrayers(region, month)
        State.prayer = prayerCache
        return prayerCache
    }

    private fun fetchPrayers(region: String, month: Int) {
        val now = System.currentTimeMillis()
        if (now - prayFetchAt < 30 * 60 * 1000L) return
        prayFetchAt = now
        Thread {
            try {
                val js = Prayer.fetchMonth(region, month)
                h.post {
                    prefs.prayJson = js
                    prefs.prayKey = region + "|" + month
                    prayerDay = ""
                    try { prayerTimes(Calendar.getInstance()) } catch (e: Exception) { }
                }
            } catch (e: Exception) { }
        }.start()
    }

    private fun showEvent(icon: Int, title: String, sub: String, glow: Int, durMs: Long) {
        State.eventIcon = icon
        State.eventTitle = title
        State.eventSub = sub
        State.eventGlow = glow
        State.eventUntil = System.currentTimeMillis() + durMs
        State.eventSeq++
        State.cardUntil = 0L
        if (State.heat < 2) wakeScreen()
    }

    private fun morning() {
        val w = State.weather
        var sub = "Turish vaqti bo'ldi"
        val texts = ArrayList<String>()
        texts.add(Uz.MORNING)
        if (w != null && System.currentTimeMillis() - w.fetched < 3 * 3600 * 1000L) {
            sub += "\nHozir " + w.temp + "°C, " + Weather.desc(w.code, w.isDay).lowercase(Locale.ROOT)
            texts.addAll(Weather.phraseParts(w))
        }
        showEvent(R.drawable.w_sunrise, "Xayrli tong!", sub, 0xFFFFB347.toInt(), 180000L)
        speaker?.announce(texts, true)
    }

    private fun tomorrow(speak: Boolean) {
        val w = State.weather ?: return
        if (w.tmrCode < 0) return
        val tips = Weather.tomorrowList(w)
        showEvent(
            Weather.image(w.tmrCode, true),
            "Ertaga: " + w.tmrMax + "° / " + w.tmrMin + "°",
            Weather.desc(w.tmrCode, true) + (if (tips.isNotEmpty()) "\n" + tips.joinToString(" ") else ""),
            Weather.palette(w.tmrCode, true)[2], 60000L
        )
        if (speak) speaker?.announce(Weather.tomorrowParts(w), true)
    }

    // ---------------- Zaryadlovchi ----------------
    private var lastCharging: Boolean? = null
    private val chargerCheck = Runnable {
        if (!State.charging && prefs.chargerOn) {
            showEvent(R.drawable.w_plug, "Zaryadlovchi uzildi", "Iltimos, telefonni quvvatga ulang", 0xFFFFC44D.toInt(), 10 * 60000L)
            if (!isQuietNow() || prefs.chargerInQuiet) speaker?.announce(listOf(Uz.CHARGER_OFF), true)
        }
    }

    private fun onChargingChanged(now: Boolean) {
        val prev = lastCharging
        lastCharging = now
        if (prev == null || prev == now) return
        h.removeCallbacks(chargerCheck)
        if (!now) {
            // Qisqa uzilishlarga e'tibor bermaslik uchun 5 soniya kutamiz
            h.postDelayed(chargerCheck, 5000L)
        } else if (State.eventIcon == R.drawable.w_plug && State.eventUntil > System.currentTimeMillis()) {
            State.eventUntil = 0L
            if (prefs.chargerOn && (!isQuietNow() || prefs.chargerInQuiet)) speaker?.announce(listOf(Uz.CHARGER_ON), false)
        }
    }

    private fun isQuietNow(): Boolean {
        val cal = Calendar.getInstance()
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val beds = prefs.bedtimes
        val qStart = if (prefs.quietFromBed) (beds.minOrNull() ?: prefs.quietStart) else prefs.quietStart
        return prefs.quietOn && Util.inRange(nowMin, qStart, prefs.quietEnd)
    }

    private fun bedtime() {
        State.bedtimeUntil = System.currentTimeMillis() + 3 * 60 * 1000L
        State.cardUntil = 0L
        State.eventUntil = 0L
        if (State.heat < 2) wakeScreen()
        speaker?.announce(listOf(Uz.BED_TEXT, Uz.BED_TEXT, Uz.BED_TEXT), true, 1800L)
    }

    private fun testSpeak() {
        val cal = Calendar.getInstance()
        speaker?.announce(listOf(Uz.hourPhrase(cal.get(Calendar.HOUR_OF_DAY)), Uz.VALUE_TIME), true)
    }

    private fun testWeather() {
        val w = State.weather
        if (w == null) {
            refreshWeather(true)
            speaker?.announce(listOf("Ob-havo ma'lumoti hali yuklanmadi. Internetni tekshiring."), false)
            return
        }
        State.cardUntil = System.currentTimeMillis() + 30000L
        wakeScreen()
        speaker?.announce(Weather.phraseParts(w), true)
    }

    // ---------------- Ob-havo ----------------

    private fun loadCachedWeather() {
        val js = prefs.weatherJson
        if (js.isEmpty()) return
        try {
            State.weather = Weather.parse(js, prefs.weatherPlace, prefs.weatherTime)
        } catch (e: Exception) { }
    }

    private fun refreshWeather(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastAttempt < 5 * 60 * 1000L) return
        lastAttempt = now
        val loc = if (prefs.useGps) lastLocation() else null
        val lat = loc?.latitude ?: prefs.lat.toDouble()
        val lon = loc?.longitude ?: prefs.lon.toDouble()
        val place = if (loc != null) "Joriy joy" else prefs.cityName
        Thread {
            try {
                val json = Weather.load(lat, lon)
                val w = Weather.parse(json, place, System.currentTimeMillis())
                h.post {
                    State.weather = w
                    State.weatherError = null
                    prefs.weatherJson = json
                    prefs.weatherPlace = place
                    prefs.weatherTime = w.fetched
                }
            } catch (e: Exception) {
                h.post { State.weatherError = "Internet yo'q" }
            }
        }.start()
    }

    @SuppressLint("MissingPermission")
    private fun lastLocation(): Location? {
        if (Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) return null
        return try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            var best: Location? = null
            for (pr in lm.getProviders(true)) {
                val l = lm.getLastKnownLocation(pr) ?: continue
                val b = best
                if (b == null || l.time > b.time) best = l
            }
            best
        } catch (e: Exception) {
            null
        }
    }

    // ---------------- Harorat himoyasi ----------------

    private fun onBattery(i: Intent) {
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)
        State.charging = if (plugged >= 0) plugged != 0 else
            (status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
        onChargingChanged(State.charging)
        if (level >= 0 && scale > 0) State.batteryLevel = level * 100 / scale
        val t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val present = i.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)
        if (t == Int.MIN_VALUE) {
            State.tempValid = false
            resetHeat()
            return
        }
        val temp = t / 10f
        State.batteryTemp = temp
        // Ba'zi planshet va mashina qurilmalari haroratni noto'g'ri beradi — bunday holda himoya ishlamaydi
        State.tempValid = present && temp > -20f && temp < 70f && t != 0
        if (!State.tempValid) {
            resetHeat()
            return
        }
        evaluateHeat(temp)
    }

    private val startedAt = System.currentTimeMillis()

    private fun resetHeat() {
        if (State.heat != 0) {
            val was = State.heat
            State.heat = 0
            if (was == 2) wakeScreen()
            updateNotif()
        }
    }

    private fun evaluateHeat(temp: Float) {
        if (!prefs.heatOn || !State.tempValid) {
            resetHeat()
            return
        }
        val dim = prefs.dimTemp
        val block = prefs.blockTemp
        val resume = prefs.resumeTemp
        val old = State.heat
        val nw = when (old) {
            2 -> if (temp <= resume) (if (temp >= dim) 1 else 0) else 2
            1 -> if (temp >= block) 2 else if (temp <= dim - 2) 0 else 1
            else -> if (temp >= block) 2 else if (temp >= dim) 1 else 0
        }.let {
            // Ilova ochilgandan keyingi 3 daqiqada ekran bloklanmaydi (sozlashga ulgurish uchun)
            if (it == 2 && System.currentTimeMillis() - startedAt < 3 * 60 * 1000L) 1 else it
        }
        if (nw == old) return
        State.heat = nw
        if (nw == 2) {
            // Ekran avval qorayadi, so'ng (ruxsat bo'lsa) qulflanadi
            h.postDelayed({ if (State.heat == 2) lockNow() }, 1500L)
        } else if (old == 2) {
            wakeScreen()
        }
        updateNotif()
    }

    private fun lockNow() {
        try {
            val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val cn = ComponentName(this, AdminReceiver::class.java)
            if (dpm.isAdminActive(cn)) dpm.lockNow()
        } catch (e: Exception) { }
    }

    @Suppress("DEPRECATION")
    private fun wakeScreen() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            val wl = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or
                    PowerManager.ON_AFTER_RELEASE, "nursoat:wake"
            )
            wl.acquire(10000L)
        } catch (e: Exception) { }
        try {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            )
        } catch (e: Exception) { }
    }

    // ---------------- Bildirishnoma ----------------

    private fun updateNotif() {
        val text = when (State.heat) {
            2 -> "Telefon qizib ketdi — ekran bloklandi"
            1 -> "Telefon qizigan — yorug'lik kamaytirildi"
            else -> "Soat ishlayapti"
        }
        if (text == lastNotifText) return
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, buildNotif(text))
        } catch (e: Exception) { }
    }

    private fun buildNotif(text: String): Notification {
        lastNotifText = text
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Nur Soat", NotificationManager.IMPORTANCE_MIN)
            )
        }
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= 23) flags = flags or PendingIntent.FLAG_IMMUTABLE
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flags)
        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else Notification.Builder(this)
        b.setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Nur Soat")
            .setContentText(text)
            .setContentIntent(pi)
            .setOngoing(true)
        return b.build()
    }

    companion object {
        const val ACT_TEST_SPEAK = "uz.nursoat.TEST_SPEAK"
        const val ACT_TEST_BED = "uz.nursoat.TEST_BED"
        const val ACT_TEST_WEATHER = "uz.nursoat.TEST_WEATHER"
        const val ACT_DO = "uz.nursoat.DO"
        const val ACT_RELOAD = "uz.nursoat.RELOAD"
        private const val NOTIF_ID = 7
        private const val CHANNEL = "nursoat"

        fun start(c: Context, action: String?) {
            val i = Intent(c, ClockService::class.java)
            if (action != null) i.setAction(action)
            try {
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
            } catch (e: Exception) { }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        ClockService.start(c, null)
        try {
            c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { }
    }
}

/** Qizib ketganda ekranni haqiqiy qulflash uchun (ixtiyoriy ruxsat). */
class AdminReceiver : DeviceAdminReceiver()
