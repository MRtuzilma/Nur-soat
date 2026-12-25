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
    private var tg: TgBot? = null
    private var tgTokenUsed = ""
    private var cam: Cam? = null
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
        startFg()
        speaker = Speaker(this)
        Tv.init(this)
        Tv.start()
        loadCachedWeather()
        val sticky = registerReceiver(batteryRx, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (sticky != null) onBattery(sticky)
        scheduleTick()
        refreshWeather(true)
        updateRemote()
        try { prayerTimes(Calendar.getInstance()) } catch (e: Exception) { }
        updateTelegram()
        if (prefs.usdOn) refreshUsd()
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
        if (a.startsWith("star:")) {
            // star:+:Ism yoki star:-:Ism
            val p = a.split(":", limit = 3)
            if (p.size == 3) starChange(p[2], if (p[1] == "-") -1 else 1, "web")
            return
        }
        if (a.startsWith("kidadd:")) { addKid(a.substring(7)); return }
        if (a.startsWith("tv:")) {
            val k = a.substring(3).toIntOrNull()
            if (k != null && k in 1..300) Tv.key(k)
            return
        }
        if (a.startsWith("kiddel:")) { delKid(a.substring(7)); return }
        if (a.startsWith("fx:")) {
            State.fxPreview = a.substring(3)
            State.fxPreviewUntil = System.currentTimeMillis() + 30000L
            return
        }
        if (a == "dua1" || a == "dua2") {
            val pt = prayerTimes(Calendar.getInstance())
            duaTime(if (a == "dua1") 1 else 2, if (a == "dua1") pt[0] else pt[4], true)
            return
        }
        if (a == "newyear") { newYear(); return }
        if (a == "bgoff" || a == "bgon") {
            prefs.bgPhoto = a == "bgon" && java.io.File(filesDir, "fon.jpg").exists()
            State.bgVersion++
            return
        }
        when (a) {
            "albumclear" -> Album.clear(this)
            "tvyt" -> Tv.openLink("https://www.youtube.com")
            "tvprev" -> Tv.key(Tv.KEY_PREV, 2, 350L)
            "tvforget" -> Tv.forget()
            "weekwin" -> announceWeek(false)
            "juma" -> {
                val t = listOf(Uz.hourPhrase(8), Uz.JUMA)
                showEvent(R.drawable.w_mosque, "Juma", Uz.JUMA, 0xFF7FE3B0.toInt(), 30000L)
                speaker?.announce(t, true)
            }
            "speak" -> { speaker?.applyLanguage(); testSpeak() }
            "weather" -> { speaker?.applyLanguage(); testWeather() }
            "bed" -> bedtime()
            "morning" -> { speaker?.applyLanguage(); morning() }
            "fpvideo" -> fingerprintVideo()
            "lock" -> setScreenLock(true)
            "unlock" -> setScreenLock(false)
            "reminder" -> {
                val txt = Uz.REMINDERS[0]
                showEvent(R.drawable.w_alarm, "Eslatma", txt, 0xFFFFB347.toInt(), 30000L)
                speaker?.announce(listOf(txt), true)
            }
            "greeting" -> {
                showEvent(R.drawable.w_party, Uz.HOLIDAY_TITLES[2], Uz.HOLIDAYS[2].substringAfter('|'), 0xFFFFC44D.toInt(), 30000L)
                speaker?.announce(listOf(Uz.HOLIDAYS[2].substringAfter('|')), true)
            }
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
                startFg()
                Tv.start()
                evaluateBattery()
                updateTelegram()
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
                startFg()
                Tv.start()
                updateRemote()
                updateTelegram()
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
        tg?.stop()
        Tv.stop()
        cam?.shutdown()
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

        // Vaqtga qo'yilgan ovozli xabarlar
        playDueScheduled()
        // Hafta g'olibi: yakshanba 19:00 dan keyin bir marta
        checkWeekWinner()
        // Dollar kursi (6 soatda bir marta)
        if (prefs.usdOn && System.currentTimeMillis() - usdAt > 6 * 3600 * 1000L) refreshUsd()

        // Yangilanishdan keyin botdagi menyu tugmalarini bir marta yangilash
        if (prefs.kbVer < 3 && prefs.tgOwner != 0L) tg?.let {
            prefs.kbVer = 3
            it.send(prefs.tgOwner, "\uD83C\uDF26 Menyuga «Bayramlar» va «Ramazon» tugmalari qo'shildi: soatda ko'rib, yoqib-o'chirishingiz mumkin.", true)
        }

        val beds = prefs.bedtimes
        val bedNow = beds.contains(nowMin)
        val slotKey = "$dayKey-$nowMin"
        if (prefs.lastChime == slotKey) return
        prefs.lastChime = slotKey

        // Yangi yil kirgan daqiqa: tabrik kuyi, salyut va Madina ovozida tabrik (jimlik vaqtiga qaramay)
        if (cal.get(Calendar.MONTH) == 0 && cal.get(Calendar.DAY_OF_MONTH) == 1 && nowMin == 0) {
            newYear()
            return
        }
        if (bedNow) {
            bedtime()
            return
        }

        // Jimlik: bolalar uxlash vaqtidan ertalab soat 6:00 gacha (sozlasa bo'ladi)
        val qStart = if (prefs.quietFromBed) (beds.minOrNull() ?: prefs.quietStart) else prefs.quietStart
        val quiet = prefs.quietOn && Util.inRange(nowMin, qStart, prefs.quietEnd)

        // Ertalabki uyg'otish (bayram/tug'ilgan kun tabrigi bilan birga)
        if (prefs.wakeOn && nowMin == prefs.wakeTime) {
            morning()
            return
        }
        // Uyg'otish o'chiq bo'lsa — bayram tabrigi soat 08:00 da
        if (!prefs.wakeOn && nowMin == 8 * 60) {
            val g = greeting(cal)
            if (g != null) {
                showEvent(g.first, g.second, g.third, 0xFFFFC44D.toInt(), 60000L)
                speaker?.announce(greetingTexts(cal), true)
                return
            }
        }

        // Kun tartibi eslatmalari
        for (r in prefs.reminders) {
            if (r[0] != nowMin) continue
            val txt = Uz.REMINDERS[r[1]]
            showEvent(R.drawable.w_alarm, "Eslatma", txt, 0xFFFFB347.toInt(), 60000L)
            speaker?.announce(listOf(txt), true)
            return
        }

        val pt = prayerTimes(cal)

        // Ramazon: saharlik va iftorlik
        if (ramadanActive(cal)) {
            if (nowMin == (pt[0] - 10 + 1440) % 1440) {
                showEvent(R.drawable.w_moon, "Saharlik", Uz.SAHAR_10 + "\nSaharlik " + Util.hm(pt[0]) + " gacha", 0xFFFFE08A.toInt(), 60000L)
                speaker?.announce(listOf(Uz.SAHAR_10), true)
                notifyOwner("\uD83C\uDF19 Saharlikka 10 daqiqa qoldi (" + Util.hm(pt[0]) + " gacha)")
                return
            }
            if (nowMin == pt[0]) {
                duaTime(1, pt[0], false)
                if (prefs.prayerTg) notifyOwner("\uD83C\uDF19 Saharlik vaqti tugadi · " + Util.hm(pt[0]) + "\n\uD83D\uDD4C " + Prayer.summary(pt))
                return
            }
            if (nowMin == pt[4]) {
                duaTime(2, pt[4], false)
                notifyOwner("\uD83C\uDF07 Og'iz ochish vaqti bo'ldi · " + Util.hm(pt[4]))
                return
            }
        }

        // Namoz vaqtlari
        if (prefs.prayerOn) {
            for (i in pt.indices) {
                if (i == 1 || pt[i] != nowMin) continue
                showEvent(R.drawable.w_mosque, Prayer.NAMES[i] + " vaqti",
                    Uz.PRAYER_TEXT[i] + "\n" + Prayer.summary(pt), 0xFF7FE3B0.toInt(), 30000L)
                if (prefs.prayerVoice && (!quiet || prefs.prayerInQuiet)) {
                    speaker?.announce(listOf(Uz.PRAYER_TEXT[i]), true)
                }
                if (prefs.prayerTg) {
                    notifyOwner("\uD83D\uDD4C " + Prayer.NAMES[i] + " vaqti kirdi · " + Util.hm(pt[i]) +
                        (if (i == 0) "\n\nBugungi vaqtlar:\n" + Prayer.summary(pt) else ""))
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
        val hourNow = mm == 0 && prefs.hourlyChime
        if (hourNow) texts.add(Uz.hourPhrase(hh))
        val every = prefs.cardEvery
        if (every > 0 && nowMin % every == 0) {
            val w = State.weather
            if (w != null && System.currentTimeMillis() - w.fetched < 3 * 3600 * 1000L) {
                showWeatherCard()
                if (prefs.weatherVoice) texts.addAll(Weather.phraseParts(w))
            }
        }
        if (hourNow) {
            val holy = if (hh == 8) holyTexts(cal) else emptyList()
            if (holy.isNotEmpty()) {
                texts.addAll(holy)
                if (!(every > 0 && nowMin % every == 0)) {
                    showEvent(R.drawable.w_mosque, holyTitle(cal), holy.joinToString("\n"), 0xFF7FE3B0.toInt(), 60000L)
                }
            } else {
                texts.add(Uz.VALUE_TIME)
            }
        }
        if (texts.isNotEmpty() && !quiet) speaker?.announce(texts, true)

        // Ob-havo oynasi chiqishidan 5 daqiqa oldin yangilanadi
        val age = System.currentTimeMillis() - prefs.weatherTime
        if (mm % 30 == 25 || age > 35 * 60 * 1000L) refreshWeather(mm % 30 == 25)
    }

    private fun showWeatherCard() {
        if (State.heat == 0 && State.bedtimeUntil < System.currentTimeMillis()) {
            State.cardUntil = System.currentTimeMillis() + State.CARD_MS
        }
    }

    // ---------------- Ob-havo fonlari menyusi (Telegram) ----------------

    private fun sceneText(): String {
        val pin = Scenes.byKey(prefs.scenePin)
        val sb = StringBuilder("\uD83C\uDF26 Ob-havo fonlari\n\nTugmani bossangiz, fon soatda 1 daqiqa ko'rinadi.\n")
        for ((c, t) in Scenes.cats) sb.append("\n").append(t).append(": ").append(Scenes.chosen(prefs, c).label)
        sb.append("\n\n").append(if (pin != null) "\uD83D\uDCCC Hozir har doim turibdi: " + pin.label
            else "\uD83D\uDD04 Hozir fon ob-havoga qarab o'zi chiqadi.")
        return sb.toString()
    }

    private fun sceneKeyboard(last: Scene?): List<List<String>> {
        val rows = ArrayList<List<String>>()
        if (last != null) {
            if (prefs.scenePin != last.key) rows.add(listOf("\uD83D\uDCCC Har doim tursin: " + last.name))
            if (Scenes.chosen(prefs, last.cat).key != last.key) rows.add(listOf("\u2705 Ob-havoga qarab shu chiqsin: " + last.name))
        }
        if (prefs.scenePin.isNotEmpty()) rows.add(listOf("\uD83D\uDD04 Har doimni o'chirish"))
        for (c in Scenes.cats.keys) rows.add(Scenes.of(c).map { it.label })
        rows.add(listOf("\uD83D\uDD0A Hozirgi havoni aytish", "\u2B05\uFE0F Menyu"))
        return rows
    }

    // ---------------- Bayramlar menyusi (Telegram) ----------------

    private fun holidayText(): String {
        val off = prefs.decorOff
        val pin = prefs.scenePin
        return "\uD83C\uDF89 Bayram fonlari\n\nTugmani bossangiz, fon soatda 1 daqiqa ko'rinadi.\n\n" +
            (if (!prefs.decorOn) "\u26A0\uFE0F Hozir bayram fonlari hammasi o'chiq.\n\n" else "") +
            Decor.names.keys.joinToString("\n") { Decor.label(it) + (if (it in off) " — o'chiq" else "") } +
            (if (pin in Decor.names) "\n\n\uD83D\uDCCC Hozir har doim turibdi: " + Decor.names[pin] else "")
    }

    private fun holidayKeyboard(last: String?): List<List<String>> {
        val rows = ArrayList<List<String>>()
        if (last != null) {
            val n = Decor.names[last]
            if (prefs.scenePin != last) rows.add(listOf("\uD83D\uDCCC Har doim tursin: $n"))
            rows.add(listOf(if (last in prefs.decorOff) "\u2705 Bayramida chiqsin: $n" else "\uD83D\uDEAB Bayramida chiqmasin: $n"))
        }
        if (prefs.scenePin.isNotEmpty()) rows.add(listOf("\uD83D\uDD04 Har doimni o'chirish"))
        val l = Decor.names.keys.map { Decor.label(it) }
        for (i in l.indices step 2) rows.add(l.subList(i, minOf(i + 2, l.size)))
        rows.add(listOf(if (prefs.decorOn) "\uD83D\uDEAB Bayram fonlarini o'chirish" else "\u2705 Bayram fonlarini yoqish", "\u2B05\uFE0F Menyu"))
        return rows
    }

    // ---------------- Ramazon menyusi (Telegram) ----------------

    private fun ramText(): String {
        fun st(b: Boolean) = if (b) "yoqilgan" else "o'chiq"
        val pt = prayerTimes(Calendar.getInstance())
        return "\uD83C\uDF19 Ramazon\n\nBugungi vaqt: og'iz yopish " + Util.hm(pt[0]) + ", og'iz ochish " + Util.hm(pt[4]) +
            "\n\nDuo ekrani: " + st(prefs.duaOn) + "\nDuo o'qilishi: " + st(prefs.duaVoice) +
            "\n«Vaqti bo'ldi» deb aytish: " + st(prefs.duaCall) +
            "\n\nBular Ramazon oyida o'z vaqtida o'zi ishlaydi. Hozir sinab ko'rish uchun tugmani bosing."
    }

    private fun ramKeyboard(): List<List<String>> {
        fun t(b: Boolean, n: String) = if (b) "\uD83D\uDEAB $n: o'chirish" else "\u2705 $n: yoqish"
        return listOf(
            listOf("\uD83C\uDF19 Og'iz yopish duosi", "\uD83C\uDF07 Og'iz ochish duosi"),
            listOf(t(prefs.duaOn, "Duo ekrani")),
            listOf(t(prefs.duaVoice, "Duo o'qilishi")),
            listOf(t(prefs.duaCall, "Vaqti bo'ldi ovozi")),
            listOf("\u23F9 To'xtatish", "\u2B05\uFE0F Menyu"))
    }

    /** Bayramlar va Ramazon menyusi tugmalari. Tegishli bo'lmasa — false */
    private fun onHolidayButton(bot: TgBot, chat: Long, text: String): Boolean {
        if (text.startsWith("/")) return false
        val q = Scenes.plain(text)
        val hol = Decor.byLabel(text)
        val on = text.startsWith("\u2705")
        when {
            q == "bayramlar" -> bot.sendKb(chat, holidayText(), holidayKeyboard(null))
            q == "ramazon" -> bot.sendKb(chat, ramText(), ramKeyboard())
            q == "ogizyopishduosi" || q == "ogizochishduosi" -> {
                val k = if (q.contains("yopish")) 1 else 2
                val pt = prayerTimes(Calendar.getInstance())
                duaTime(k, if (k == 1) pt[0] else pt[4], true)
                bot.sendKb(chat, "\uD83C\uDF19 Duo soatda 40 soniya ko'rinadi va o'qiladi." +
                    (if (prefs.volume <= 0) "\n\u26A0\uFE0F Ovoz 0 ga qo'yilgan, eshitilmaydi." else ""), ramKeyboard())
            }
            q == "toxtatish" -> {
                State.duaUntil = 0L
                speaker?.silence()
                bot.sendKb(chat, "To'xtatildi.", ramKeyboard())
            }
            q.startsWith("duoekrani") -> { prefs.duaOn = on; bot.sendKb(chat, ramText(), ramKeyboard()) }
            q.startsWith("duooqilishi") -> { prefs.duaVoice = on; bot.sendKb(chat, ramText(), ramKeyboard()) }
            q.startsWith("vaqtiboldiovozi") -> { prefs.duaCall = on; bot.sendKb(chat, ramText(), ramKeyboard()) }
            q.startsWith("bayramfonlarini") -> { prefs.decorOn = on; bot.sendKb(chat, holidayText(), holidayKeyboard(null)) }
            q == "hardoimniochirish" && prefs.scenePin in Decor.names -> {
                prefs.scenePin = ""
                State.fxPreviewUntil = 0L
                bot.sendKb(chat, "\uD83D\uDD04 O'chirildi. Endi bayram foni faqat o'z kunida chiqadi.", holidayKeyboard(null))
            }
            hol == null -> return false
            q.startsWith("hardoimtursin") -> {
                prefs.scenePin = hol
                State.fxPreviewUntil = 0L
                bot.sendKb(chat, "\uD83D\uDCCC " + Decor.names[hol] + " foni endi har doim turadi.\nO'chirish: «\uD83D\uDD04 Har doimni o'chirish».", holidayKeyboard(null))
            }
            q.startsWith("bayramidachiq") -> {
                prefs.decorOff = if (on) prefs.decorOff - hol else prefs.decorOff + hol
                bot.sendKb(chat, Decor.label(hol) + (if (on) " foni bayramida chiqadi." else " foni endi bayramida chiqmaydi."), holidayKeyboard(hol))
            }
            q == Scenes.plain(Decor.names[hol] ?: "") -> {
                State.cardUntil = 0L
                State.nyPartyUntil = 0L
                State.fxPreview = hol
                State.fxPreviewUntil = System.currentTimeMillis() + 60000L
                if (State.heat < 2) wakeScreen()
                bot.sendKb(chat, Decor.label(hol) + " foni soatda 1 daqiqa ko'rinadi." +
                    (if (State.heat != 0 || prefs.screenLock) "\n\u26A0\uFE0F Hozir telefon qizigan yoki ekran bloklangan, fon ko'rinmasligi mumkin." else ""),
                    holidayKeyboard(hol))
            }
            else -> return false
        }
        return true
    }

    /** Ob-havo menyusi tugmalari. Tegishli bo'lmasa — false */
    private fun onSceneButton(bot: TgBot, chat: Long, text: String): Boolean {
        val sc = Scenes.find(text)
        when {
            text.startsWith("\uD83C\uDF26") -> bot.sendKb(chat, sceneText(), sceneKeyboard(Scenes.byKey(State.lastScene)))
            text.startsWith("\uD83D\uDD0A") -> testWeather()
            text.startsWith("\uD83D\uDD04") -> {
                prefs.scenePin = ""
                State.fxPreviewUntil = 0L
                bot.sendKb(chat, "\uD83D\uDD04 O'chirildi. Endi fon ob-havoga qarab o'zi chiqadi.", sceneKeyboard(null))
            }
            text.startsWith("\uD83D\uDCCC") && sc != null -> {
                prefs.scenePin = sc.key
                State.fxPreviewUntil = 0L
                bot.sendKb(chat, "\uD83D\uDCCC " + sc.label + " endi har doim turadi.\nO'chirish: «\uD83D\uDD04 Har doimni o'chirish».", sceneKeyboard(null))
            }
            text.startsWith("\u2705") && sc != null -> {
                prefs.setScene(sc.cat, sc.key)
                bot.sendKb(chat, "\u2705 " + Scenes.cats[sc.cat] + ", " + sc.label + " chiqadi.", sceneKeyboard(sc))
            }
            sc != null && !text.startsWith("/") && Scenes.plain(text) == sc.key -> {
                State.lastScene = sc.key
                State.cardUntil = 0L
                State.fxPreview = sc.key
                State.fxPreviewUntil = System.currentTimeMillis() + 60000L
                if (State.heat < 2) wakeScreen()
                bot.sendKb(chat, sc.label + " — " + sc.desc + ". Soatda 1 daqiqa ko'rinadi." +
                    (if (State.heat != 0 || prefs.screenLock) "\n\u26A0\uFE0F Hozir telefon qizigan yoki ekran bloklangan, fon ko'rinmasligi mumkin." else ""),
                    sceneKeyboard(sc))
            }
            else -> return false
        }
        return true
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

    /** Og'iz yopish (1) / ochish (2) vaqti: ekran va ovoz sozlamaga qarab. test — hammasi ko'rsatiladi */
    private fun duaTime(kind: Int, at: Int, test: Boolean) {
        val call = if (kind == 1) Uz.SAHAR_END else Uz.IFTOR
        if (test || prefs.duaOn) showDua(kind, at)
        else showEvent(if (kind == 1) R.drawable.w_moon else R.drawable.w_sunset,
            if (kind == 1) "Og'iz yopish vaqti" else "Og'iz ochish vaqti", Util.hm(at), 0xFFFFE08A.toInt(), 60000L)
        val say = ArrayList<String>()
        if (test || prefs.duaCall) say.add(call)
        if (test || prefs.duaVoice) say.add("dua$kind")
        if (say.isNotEmpty()) speaker?.announce(say, true, 900L)
    }

    /** Duo ekrani: soat o'rniga ~35 soniya duo ko'rinadi */
    private fun showDua(kind: Int, at: Int) {
        State.duaKind = kind
        State.duaTime = Util.hm(at)
        State.duaUntil = System.currentTimeMillis() + 40000L
        State.cardUntil = 0L
        State.eventUntil = 0L
        if (State.heat < 2) wakeScreen()
    }

    private fun newYear() {
        val y = Calendar.getInstance().get(Calendar.YEAR)
        showEvent(R.drawable.w_party, "Yangi yil muborak!", y.toString() + "-yil kirib keldi!", 0xFFFFD36E.toInt(), 20000L)
        State.fxPreview = "yangiyil"
        State.fxPreviewUntil = System.currentTimeMillis() + 40 * 60000L
        State.nyPartyUntil = State.fxPreviewUntil
        speaker?.celebrate(listOf(Uz.NEWYEAR))
        notifyOwner("\uD83C\uDF84 " + y + "-yil kirib keldi! Yangi yilingiz muborak!")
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
        if (prefs.usdOn && State.usdRate.isNotEmpty()) sub += "\n\uD83D\uDCB5 1 $ = " + State.usdRate + " so'm"
        val cal = Calendar.getInstance()
        if (prefs.wakeTime == 8 * 60) texts.addAll(holyTexts(cal))
        val g = greeting(cal)
        if (g != null) {
            texts.addAll(greetingTexts(cal))
            showEvent(g.first, g.second, g.third + "\n" + sub.replace("\n", " · "), 0xFFFFC44D.toInt(), 60000L)
        } else {
            showEvent(R.drawable.w_sunrise, "Xayrli tong!", sub, 0xFFFFB347.toInt(), 30000L)
        }
        speaker?.announce(texts, true)
    }

    // ---------------- Bayramlar, tug'ilgan kunlar, Ramazon ----------------

    private fun hijri(cal: Calendar): IntArray = Hijri.of(cal, prefs.hijriAdj)

    fun ramadanActive(cal: Calendar): Boolean = when (prefs.ramadanMode) {
        1 -> true
        2 -> false
        else -> hijri(cal)[1] == 9
    }

    /** Bugungi bayram matnlari (indeks ro'yxati) */
    private fun todayHolidays(cal: Calendar): List<Int> {
        if (!prefs.holidaysOn) return emptyList()
        val gm = cal.get(Calendar.MONTH) + 1
        val gd = cal.get(Calendar.DAY_OF_MONTH)
        val h = hijri(cal)
        val out = ArrayList<Int>()
        for (i in Uz.HOLIDAYS.indices) {
            val e = Uz.HOLIDAYS[i]
            val md = e.substring(2, e.indexOf('|')).split("-")
            val m = md[0].toInt()
            val d = md[1].toInt()
            val hit = if (e.startsWith("g:")) (m == gm && d == gd) else (m == h[1] && d == h[2])
            if (hit) out.add(i)
        }
        return out
    }

    private fun todayBirthdays(cal: Calendar): List<String> {
        val key = (cal.get(Calendar.MONTH) + 1).toString() + "-" + cal.get(Calendar.DAY_OF_MONTH)
        return prefs.birthdays.filter { it.first == key }.map { it.second }
    }

    /** (belgi, sarlavha, matn) — bugun tabrik bo'lsa */
    private fun greeting(cal: Calendar): Triple<Int, String, String>? {
        val bd = todayBirthdays(cal)
        val hol = todayHolidays(cal)
        if (bd.isNotEmpty()) {
            return Triple(R.drawable.w_cake, "\uD83C\uDF82 " + bd.joinToString(", "),
                "Tug'ilgan kuningiz muborak bo'lsin!" + (if (hol.isNotEmpty()) "\n" + Uz.HOLIDAYS[hol[0]].substringAfter('|') else ""))
        }
        if (hol.isNotEmpty()) {
            val i = hol[0]
            return Triple(if (Uz.HOLIDAYS[i].startsWith("h:")) R.drawable.w_moon else R.drawable.w_party,
                Uz.HOLIDAY_TITLES[i], Uz.HOLIDAYS[i].substringAfter('|'))
        }
        return null
    }

    private fun greetingTexts(cal: Calendar): List<String> {
        val t = ArrayList<String>()
        for (i in todayHolidays(cal)) t.add(Uz.HOLIDAYS[i].substringAfter('|'))
        if (todayBirthdays(cal).isNotEmpty()) t.add(Uz.BIRTHDAY)
        return t
    }

    // ---------------- Dollar kursi (O'zbekiston Markaziy banki) ----------------

    private var usdAt = 0L

    private fun refreshUsd() {
        usdAt = System.currentTimeMillis()
        Thread {
            try {
                val js = Weather.get("https://cbu.uz/uz/arkhiv-kursov-valyut/json/USD/")
                val o = org.json.JSONArray(js).getJSONObject(0)
                val rate = o.getString("Rate").toDouble()
                val txt = String.format(Locale.US, "%,.0f", rate).replace(",", " ")
                h.post { State.usdRate = txt }
            } catch (e: Exception) {
                h.post { usdAt = System.currentTimeMillis() - 5 * 3600 * 1000L }
            }
        }.start()
    }

    // ---------------- Vaqtga qo'yilgan ovozli xabarlar ----------------

    private fun schedDir(): java.io.File {
        val d = java.io.File(filesDir, "rejalar")
        d.mkdirs()
        return d
    }

    private fun playDueScheduled() {
        val now = System.currentTimeMillis()
        val list = prefs.schedVoice
        val due = list.firstOrNull { it.first <= now } ?: return
        prefs.schedVoice = list.filter { it !== due }
        val f = java.io.File(schedDir(), due.second)
        if (!f.exists()) return
        showEvent(R.drawable.w_mic, "Ovozli xabar", "Rejalashtirilgan xabar · " + nowHm(), 0xFF8FA8FF.toInt(), 60000L)
        speaker?.playFile(f) { ok ->
            State.eventUntil = 0L
            notifyOwner(if (ok) "\u2705 Rejalashtirilgan ovozli xabar eshittirildi (" + nowHm() + ")" else "\u26A0\uFE0F Rejalashtirilgan xabarni eshittirib bo'lmadi")
            f.delete()
        }
    }

    /** "19:00" kabi vaqtdan keyingi shu vaqtni topish */
    private fun nextTime(min: Int): Long {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, min / 60)
        c.set(Calendar.MINUTE, min % 60)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        if (c.timeInMillis <= System.currentTimeMillis() + 30000L) c.add(Calendar.DAY_OF_MONTH, 1)
        return c.timeInMillis
    }

    // ---------------- Juma va muborak kunlar ----------------

    private fun holyTexts(cal: Calendar): List<String> {
        if (!prefs.holyOn) return emptyList()
        val t = ArrayList<String>()
        val h = hijri(cal)
        if (h[1] == 12 && h[2] == 9) t.add(Uz.ARAFA)
        if (h[1] == 9 && h[2] == 26) t.add(Uz.QADR)
        if (cal.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY) t.add(Uz.JUMA)
        return t
    }

    private fun holyTitle(cal: Calendar): String {
        val h = hijri(cal)
        return when {
            h[1] == 12 && h[2] == 9 -> "Arafa kuni"
            h[1] == 9 && h[2] == 26 -> "Qadr kechasi"
            else -> "Juma muborak!"
        }
    }

    // ---------------- Bolalar va yulduzchalar ----------------

    private val rnd = java.util.Random()

    private fun cleanName(n: String): String =
        n.replace(";", " ").replace("|", " ").replace(":", " ").trim().replace(Regex("\\s+"), " ").take(20)
            .replaceFirstChar { it.uppercaseChar() }

    fun addKid(n0: String): String {
        val n = cleanName(n0)
        if (n.isEmpty()) return "Ism bo'sh"
        val l = prefs.kids
        if (l.any { it.name.equals(n, true) }) return n + " allaqachon bor"
        if (l.size >= 8) return "Ko'pi bilan 8 ta bola qo'shish mumkin"
        prefs.kids = l + Kid(n, 0, 0)
        State.prefsVersion++
        return n + " qo'shildi \u2705" + (if (hasNameVoice(n)) "" else "\n(Bu ism Madina ovozida yo'q — ekranda yoziladi, ovozda ismsiz aytiladi)")
    }

    fun delKid(n0: String): String {
        val n = n0.trim()
        val l = prefs.kids
        if (l.none { it.name.equals(n, true) }) return n + " topilmadi"
        prefs.kids = l.filter { !it.name.equals(n, true) }
        State.prefsVersion++
        return n + " o'chirildi"
    }

    private fun hasNameVoice(n: String): Boolean = Uz.NAMES.any { it.equals(n, true) }

    fun leaderboard(): String {
        val l = prefs.kids.sortedByDescending { it.week }
        if (l.isEmpty()) return "Bolalar qo'shilmagan"
        val medals = arrayOf("\uD83E\uDD47", "\uD83E\uDD48", "\uD83E\uDD49")
        val sb = StringBuilder()
        var place = 0
        var prev = -1
        for ((i, k) in l.withIndex()) {
            if (k.week != prev) { place = i; prev = k.week }
            val m = if (k.week > 0 && place < 3) medals[place] else "\u2022"
            sb.append(m).append(" ").append(k.name).append(" — ").append(k.week).append(" \u2B50\n")
        }
        return sb.toString().trimEnd()
    }

    /** Yulduzcha qo'shish/olish: ekranda ko'rsatish, Madina ovozida aytish */
    fun starChange(n0: String, delta: Int, from: String): String {
        val l = prefs.kids
        val k = l.firstOrNull { it.name.equals(n0.trim(), true) } ?: return n0 + " topilmadi"
        if (delta < 0 && k.week <= 0) return k.name + "da yulduzcha yo'q"
        k.week += delta
        k.total = maxOf(0, k.total + delta)
        prefs.kids = l
        State.prefsVersion++
        val others = l.filter { it !== k }
        val best = others.maxOfOrNull { it.week } ?: -1
        val texts = ArrayList<String>()
        texts.add(k.name + "!")
        val sub: String
        if (delta > 0) {
            texts.add(Uz.STAR_ADD)
            texts.add(Uz.starCount(k.week))
            when {
                others.isEmpty() -> texts.add(Uz.STAR_PRAISE[rnd.nextInt(Uz.STAR_PRAISE.size)])
                k.week > best -> texts.add(Uz.STAR_FIRST[rnd.nextInt(Uz.STAR_FIRST.size)])
                k.week == best -> texts.add(Uz.STAR_TIE)
                else -> {
                    texts.add(Uz.STAR_PRAISE[rnd.nextInt(Uz.STAR_PRAISE.size)])
                    val need = best - k.week + 1
                    if (need <= 30) texts.add(Uz.starNeed(need))
                }
            }
            sub = "+1 \u2B50  Endi " + k.week + " ta yulduzcha!\n\n" + leaderboard()
            showEvent(R.drawable.w_star, k.name + ", barakalla!", sub, 0xFFFFD34D.toInt(), 30000L)
        } else {
            texts.add(Uz.STAR_DEL)
            texts.add(Uz.starCount(k.week))
            texts.add(Uz.STAR_SAD)
            sub = "\u22121 \u2B50  Endi " + k.week + " ta yulduzcha\n\n" + leaderboard()
            showEvent(R.drawable.w_star, k.name, sub, 0xFFFFB347.toInt(), 30000L)
        }
        speaker?.announce(texts, true)
        val msg = (if (delta > 0) "\u2B50 " + k.name + " +1 → " else "\u2796 " + k.name + " −1 → ") + k.week + " ta\n\n" + leaderboard()
        if (from != "tg") notifyOwner(msg)
        return msg
    }

    private fun weekId(cal: Calendar): Int = cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)

    private fun checkWeekWinner() {
        val cal = Calendar.getInstance()
        if (cal.get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY) return
        if (cal.get(Calendar.HOUR_OF_DAY) < 19) return
        val id = weekId(cal)
        if (prefs.starWeekDone == id) return
        prefs.starWeekDone = id
        announceWeek(true)
    }

    /** Hafta g'olibini e'lon qilish; reset=true bo'lsa yulduzchalar yangi haftaga 0 dan boshlanadi */
    private fun announceWeek(reset: Boolean) {
        val l = prefs.kids
        val best = l.maxOfOrNull { it.week } ?: 0
        if (l.isEmpty() || best <= 0) {
            if (!reset) notifyOwner("Bu hafta hali yulduzcha yig'ilmagan.")
            return
        }
        val win = l.filter { it.week == best }
        val board = leaderboard()
        val texts = ArrayList<String>()
        texts.add(if (win.size == 1) Uz.WEEK_WIN else Uz.WEEK_WIN2)
        for (k in win) texts.add(k.name + "!")
        texts.add(if (win.size == 1) Uz.WEEK_CONG else Uz.WEEK_CONG2)
        if (l.size > win.size) texts.add(Uz.WEEK_OTHERS)
        if (reset) texts.add(Uz.WEEK_NEW)
        showEvent(R.drawable.w_trophy, "\uD83C\uDFC6 Hafta g'olibi: " + win.joinToString(", ") { it.name },
            best.toString() + " ta yulduzcha!\n\n" + board, 0xFFFFD34D.toInt(), 120000L)
        speaker?.announce(texts, true)
        notifyOwner("\uD83C\uDFC6 Hafta g'olibi: " + win.joinToString(", ") { it.name } + " (" + best + " \u2B50)\n\n" + board +
            (if (reset) "\n\nYangi hafta boshlandi, yulduzchalar 0 dan yig'iladi." else ""))
        if (reset) {
            for (k in l) k.week = 0
            prefs.kids = l
            State.prefsVersion++
        }
    }

    private fun starKeyboard(): List<List<String>> {
        val rows = ArrayList<List<String>>()
        for (k in prefs.kids) rows.add(listOf("\u2B50 " + k.name + " +1", "\u2796 " + k.name + " -1"))
        rows.add(listOf("\uD83C\uDFC6 Reyting", "\u2B05\uFE0F Menyu"))
        return rows
    }

    // ---------------- Oila albomi (Telegram suratlari) ----------------

    private fun onTgPhoto(chat: Long, fileId: String) {
        val bot = tg ?: return
        if (prefs.tgOwner == 0L || chat != prefs.tgOwner) return
        Thread {
            val tmp = java.io.File(cacheDir, "tg_rasm.jpg")
            val ok = bot.download(fileId, tmp) && Album.add(this, tmp)
            tmp.delete()
            val n = Album.count(this)
            // Oxirgi surat — soat orqasida fon bo'ladi (o'chirilguncha)
            var fon = false
            if (ok) {
                val last = Album.list(this).lastOrNull()
                if (last != null) try {
                    last.copyTo(java.io.File(filesDir, "fon.jpg"), true)
                    fon = true
                } catch (e: Exception) { }
            }
            h.post {
                if (fon) {
                    prefs.bgPhoto = true
                    State.bgVersion++
                }
                if (!ok) bot.send(chat, "\u26A0\uFE0F Suratni saqlab bo'lmadi, qayta yuboring.")
                else bot.send(chat, "\uD83D\uDDBC Surat soat orqasiga fon qilib qo'yildi va albomga qo'shildi (" + n + " ta).\n" +
                    "Fonni olib tashlash: /fon_ochir\n" +
                    (if (prefs.slideOn) "Slayd-shou: " + Util.hm(prefs.slideFrom) + "–" + Util.hm(prefs.slideTo) + (if (prefs.slideWeekend) ", dam olish kunlari" else "")
                    else "Slayd-shou o'chiq — /slayd buyrug'i bilan yoqing.") + "\nAlbomni tozalash: /albom_tozala")
            }
        }.start()
    }

    // ---------------- Foreground xizmat ----------------

    private fun startFg() {
        val n = buildNotif("Soat ishlayapti")
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, n)
            }
        } catch (e: Exception) {
            try { startForeground(NOTIF_ID, n) } catch (x: Exception) { }
        }
    }

    // ---------------- Barmoq izi tugmasi: 15 soniyalik video ----------------

    private var fpBusy = false

    private fun fingerprintVideo() {
        val owner = prefs.tgOwner
        val bot = tg
        if (owner == 0L || bot == null) {
            State.recUntil = 0L
            return
        }
        if (fpBusy) return
        fpBusy = true
        State.recUntil = System.currentTimeMillis() + 17000L
        bot.send(owner, "\uD83C\uDFA5 Barmoq izi bosildi — 15 soniyalik video yozilmoqda…")
        h.postDelayed({
            camera().recordVideo(15, true) { f, err ->
                h.post {
                    fpBusy = false
                    State.recUntil = 0L
                    if (f != null) bot.sendFile(owner, "sendVideo", "video", "soat_video.mp4", "video/mp4", f.readBytes(),
                        "\uD83D\uDCF9 Soatdan video xabar · " + nowHm())
                    else bot.send(owner, "\u26A0\uFE0F Video yozilmadi: " + err)
                }
            }
        }, 800L)
        // Biror sabab bilan javob kelmasa — 60 soniyadan keyin qulfni bo'shatish
        h.postDelayed({ if (fpBusy) { fpBusy = false; State.recUntil = 0L } }, 60000L)
    }

    private fun tomorrow(speak: Boolean) {
        val w = State.weather ?: return
        if (w.tmrCode < 0) return
        val tips = Weather.tomorrowList(w)
        showEvent(
            Weather.image(w.tmrCode, true),
            "Ertaga: " + w.tmrMax + "° / " + w.tmrMin + "°",
            Weather.desc(w.tmrCode, true) + (if (tips.isNotEmpty()) "\n" + tips.joinToString(" ") else ""),
            Weather.palette(w.tmrCode, true)[2], 30000L
        )
        if (speak) speaker?.announce(Weather.tomorrowParts(w), true)
    }

    // ---------------- Zaryadlovchi ----------------
    private var lastCharging: Boolean? = null
    private val chargerCheck = Runnable {
        if (!State.charging && prefs.chargerOn) {
            showEvent(R.drawable.w_plug, "Zaryadlovchi uzildi", "Iltimos, telefonni quvvatga ulang", 0xFFFFC44D.toInt(), 30000L)
            if (!isQuietNow() || prefs.chargerInQuiet) speaker?.announce(listOf(Uz.CHARGER_OFF), true)
            notifyOwner("\uD83D\uDD0C Soat telefoni zaryadlovchidan uzildi (" + nowHm() + "). Elektr o'chgan bo'lishi mumkin.")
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

    // ---------------- Telegram va kamera ----------------

    private fun camera(): Cam {
        var c = cam
        if (c == null) {
            c = Cam(this)
            c.onMotion = { jpg -> onMotion(jpg) }
            cam = c
        }
        return c
    }

    private fun updateTelegram() {
        val token = prefs.tgToken
        if (token.isEmpty()) {
            tg?.stop()
            tg = null
            tgTokenUsed = ""
            State.tgStatus = "sozlanmagan"
        } else if (tg == null || token != tgTokenUsed) {
            tg?.stop()
            State.tgStatus = "Ulanmoqda…"
            val b = TgBot(token, { chat, text, name -> onTg(chat, text, name) }, { chat, fid, mime, cap -> onTgVoice(chat, fid, mime, cap) }, { chat, fid -> onTgPhoto(chat, fid) })
            tg = b
            tgTokenUsed = token
            b.start()
        }
        camera().setMonitoring(prefs.motionOn)
    }

    private fun notifyOwner(text: String) {
        val owner = prefs.tgOwner
        if (owner != 0L) tg?.send(owner, text)
    }

    private fun onMotion(jpg: ByteArray) {
        val owner = prefs.tgOwner
        if (!prefs.motionOn || owner == 0L) return
        tg?.sendFile(owner, "sendPhoto", "photo", "harakat.jpg", "image/jpeg", jpg,
            "\uD83D\uDEB6 Uyda harakat sezildi · " + nowHm())
    }

    private fun nowHm(): String {
        val c = Calendar.getInstance()
        return Util.hm(c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE))
    }

    private fun parseHm(s: String): Int? {
        val m = Regex("(\\d{1,2})[:.](\\d{2})").find(s) ?: return null
        val hh = m.groupValues[1].toInt()
        val mm = m.groupValues[2].toInt()
        if (hh > 23 || mm > 59) return null
        return hh * 60 + mm
    }

    private fun statusText(): String {
        val sb = StringBuilder()
        sb.append("\uD83D\uDD70 Soat: ").append(nowHm()).append("\n")
        val w = State.weather
        if (w != null) sb.append("\uD83C\uDF24 Ob-havo: ").append(w.temp).append("°C, ")
            .append(Weather.desc(w.code, w.isDay)).append(" (").append(w.place).append(")\n")
        if (State.batteryLevel >= 0) sb.append("\uD83D\uDD0B Zaryad: ").append(State.batteryLevel).append("%")
            .append(if (State.charging) " (quvvatga ulangan)" else " (quvvatga ulanmagan!)").append("\n")
        if (State.tempValid && State.batteryTemp > 0f) sb.append("\uD83C\uDF21 Telefon harorati: ")
            .append(String.format(Locale.US, "%.0f", State.batteryTemp)).append("°C\n")
        val pt = State.prayer
        if (pt != null) sb.append("\uD83D\uDD4C ").append(Prayer.summary(pt)).append("\n")
        val beds = prefs.bedtimes
        if (beds.isNotEmpty()) sb.append("\uD83C\uDF19 Uxlash vaqti: ").append(beds.joinToString(", ") { Util.hm(it) }).append("\n")
        if (prefs.wakeOn) sb.append("\uD83C\uDF05 Uyg'otish: ").append(Util.hm(prefs.wakeTime)).append("\n")
        sb.append("\uD83D\uDC41 Harakat sezgich: ").append(if (prefs.motionOn) "yoqilgan" else "o'chiq").append("\n")
        if (prefs.screenLock) sb.append("\uD83D\uDD12 Ekran bloklangan (/ochish)\n")
        if (State.usdRate.isNotEmpty()) sb.append("\uD83D\uDCB5 Dollar kursi: ").append(State.usdRate).append(" so'm\n")
        sb.append("\uD83D\uDCC5 Hijriy: ").append(Hijri.text(Hijri.of(Calendar.getInstance(), prefs.hijriAdj))).append("\n")
        sb.append("\uD83D\uDD0A Ovoz: ").append(prefs.volume).append("%")
        return sb.toString()
    }

    private val helpText = "Buyruqlar:\n" +
        "\uD83D\uDCF7 /rasm — uydan surat\n" +
        "\uD83C\uDFA5 /video — 10 soniyalik video\n" +
        "\uD83D\uDCCA /holat — soat, ob-havo, zaryad, namoz\n" +
        "\uD83D\uDC41 /kuzatuv — harakat sezgichni yoqish/o'chirish\n" +
        "\u2B50 /yulduz — yulduzchalar, /bola Ism — bola qo'shish, /bolalar, /reyting\n" +
        "\uD83D\uDDBC Surat yuboring — soat orqasida fon bo'ladi va albomga qo'shiladi; /fon_ochir, /albom, /slayd\n" +
        "\uD83C\uDF89 /bayram — bayram bezaklarini sinab ko'rish, /yangiyil — Yangi yil tabrigini sinash\n" +
        "\uD83C\uDF19 /duo — og'iz ochish/yopish duosini sinash\n" +
        "\uD83D\uDD12 /blok — ekranni bloklash, /ochish — blokdan ochish\n" +
        "\u23F0 Ovozli xabar + izohda vaqt (19:00) — o'sha vaqtda eshittiriladi; /rejalar, /bekor\n" +
        "\uD83C\uDF99 Ovozli xabar yuboring — soatdan sizning ovozingiz eshitiladi\n" +
        "\uD83D\uDCAC /ayt Matn — yozuvni soat ekranida ko'rsatish\n" +
        "\uD83D\uDD0A /ovoz 70 — ovoz balandligi (0–100)\n" +
        "\uD83C\uDF19 /uxlash 21:00 — bolalar uxlash vaqti\n" +
        "\uD83C\uDF05 /uygotish 07:00 — ertalabki uyg'otish\n" +
        "\uD83C\uDF26 Ob-havo — ob-havo fonlarini soatda ko'rish va tanlash\n" +
        "\u2600\uFE0F /obhavo — ob-havoni soatda ko'rsatib aytish"

    /** Egasining ovozli xabarini soat telefonidan eshittirish */
    private fun onTgVoice(chat: Long, fileId: String, mime: String, caption: String = "") {
        val bot = tg ?: return
        if (prefs.tgOwner == 0L || chat != prefs.tgOwner) {
            return
        }
        // Izohda vaqt bo'lsa (masalan «19:00») — o'sha vaqtda eshittiriladi
        val at = parseHm(caption)
        if (at != null) {
            val ext0 = if (mime.contains("mpeg") || mime.contains("mp3")) ".mp3" else if (mime.contains("mp4") || mime.contains("m4a")) ".m4a" else ".ogg"
            val name = "x" + System.currentTimeMillis() + ext0
            val dest = java.io.File(schedDir(), name)
            Thread {
                val ok = bot.download(fileId, dest)
                h.post {
                    if (!ok) {
                        bot.send(chat, "\u26A0\uFE0F Xabarni yuklab bo'lmadi, qayta yuboring.")
                    } else {
                        val t = nextTime(at)
                        prefs.schedVoice = prefs.schedVoice + Pair(t, name)
                        val c = Calendar.getInstance()
                        c.timeInMillis = t
                        val today = c.get(Calendar.DAY_OF_YEAR) == Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
                        bot.send(chat, "\u23F0 Ovozli xabar " + (if (today) "bugun" else "ertaga") + " " + Util.hm(at) +
                            " da eshittiriladi.\nBarcha rejalar: /rejalar · bekor qilish: /bekor")
                    }
                }
            }.start()
            return
        }
        bot.send(chat, "\uD83C\uDF99 Ovozli xabar qabul qilindi, eshittirilmoqda…")
        val ext = if (mime.contains("mpeg") || mime.contains("mp3")) ".mp3" else if (mime.contains("mp4") || mime.contains("m4a")) ".m4a" else ".ogg"
        val f = java.io.File(cacheDir, "ovozli_xabar$ext")
        Thread {
            val ok = bot.download(fileId, f)
            h.post {
                if (!ok) {
                    bot.send(chat, "\u26A0\uFE0F Xabarni yuklab bo'lmadi, qayta yuboring.")
                } else {
                    showEvent(R.drawable.w_mic, "Ovozli xabar", "Telegram orqali keldi · " + nowHm(), 0xFF8FA8FF.toInt(), 30000L)
                    speaker?.playFile(f) { played ->
                        if (played) bot.send(chat, "\u2705 Eshittirildi")
                        else bot.send(chat, "\u26A0\uFE0F Bu telefon ovozli xabarni o'qiy olmadi. Audio fayl (mp3) qilib yuborib ko'ring.")
                        State.eventUntil = 0L
                    }
                }
            }
        }.start()
    }

    private fun onTg(chat: Long, raw: String, name: String = "") {
        val bot = tg ?: return
        val text = raw.trim()
        val owner = prefs.tgOwner
        // Ulanish: soat telefonida «Telegram'ni ulash» bosilgandan keyin 3 daqiqa ichida
        // botga yozgan (START bosgan) birinchi kishi egasi bo'ladi. Boshqa paytda begonalarga javob yo'q.
        if (owner == 0L || chat != owner) {
            if (prefs.pairingOpen()) {
                prefs.tgOwner = chat
                prefs.tgPairUntil = 0L
                State.prefsVersion++
                val who = if (name.isEmpty()) "Telegram foydalanuvchisi" else name
                showEvent(R.drawable.w_mic, "Telegram ulandi", "Egasi: " + who, 0xFF7FE3B0.toInt(), 30000L)
                bot.send(chat, "Assalomu alaykum" + (if (name.isNotEmpty()) ", $name" else "") +
                    "! \uD83D\uDC4B\nNur Soat sizga ulandi \u2705\n\n" + helpText, true)
            }
            return
        }
        if (text.startsWith("/start")) {
            bot.send(chat, "Siz ulangansiz \u2705\n\n" + helpText, true)
            return
        }
        // Begona odamlarga hech qanday javob berilmaydi
        if (owner == 0L || chat != owner) return
        val low = text.lowercase(Locale.ROOT)
        // Yulduzcha tugmalari: «⭐ Ali +1» / «➖ Ali -1»
        if (text.startsWith("\u2B50 ") && text.endsWith(" +1")) {
            bot.sendKb(chat, starChange(text.substring(2, text.length - 3), 1, "tg"), starKeyboard())
            return
        }
        if (text.startsWith("\u2796 ") && text.endsWith(" -1")) {
            bot.sendKb(chat, starChange(text.substring(2, text.length - 3), -1, "tg"), starKeyboard())
            return
        }
        if (low.startsWith("/fonlar")) {
            bot.sendKb(chat, sceneText(), sceneKeyboard(null))
            return
        }
        if (onHolidayButton(bot, chat, text) || onSceneButton(bot, chat, text)) return
        when {
            low.startsWith("/fon_ochir") || low.startsWith("/fonochir") -> {
                prefs.bgPhoto = false
                State.bgVersion++
                bot.send(chat, "Surat foni olib tashlandi. Qayta qo'yish: /fon")
            }
            low.startsWith("/fon") -> {
                if (java.io.File(filesDir, "fon.jpg").exists()) {
                    prefs.bgPhoto = true
                    State.bgVersion++
                    bot.send(chat, "\uD83D\uDDBC Oxirgi surat yana fon qilindi. Olib tashlash: /fon_ochir")
                } else bot.send(chat, "Hali surat yo'q. Suratni shu botga yuboring — soat orqasida fon bo'ladi.")
            }
            low.startsWith("/duo") -> {
                val q = text.substringAfter(' ', "").lowercase(Locale.ROOT)
                val k = if (q.contains("och") || q.contains("iftor")) 2 else if (q.contains("yop") || q.contains("sahar")) 1 else 0
                if (k == 0) bot.send(chat, "\uD83C\uDF19 Duo ekranini sinash:\n/duo yopish — og'iz yopish (saharlik)\n/duo ochish — og'iz ochish (iftorlik)\n\nRamazonda bular o'z vaqtida o'zi chiqadi va ovozda aytiladi.")
                else {
                    val pt = prayerTimes(Calendar.getInstance())
                    duaTime(k, if (k == 1) pt[0] else pt[4], true)
                    bot.send(chat, "\uD83C\uDF19 Duo soat ekranida ko'rinadi va o'qiladi.")
                }
            }
            low.startsWith("/yangiyil") -> {
                newYear()
                bot.send(chat, "\uD83C\uDF84 Yangi yil tabrigi sinab ko'rilmoqda: kuy, salyut va tabrik.")
            }
            low.startsWith("/bayram") -> {
                val q = text.substringAfter(' ', "").trim()
                val k = Decor.find(q)
                if (q.isEmpty() || k == null) {
                    var i = 0
                    bot.send(chat, "\uD83C\uDF89 Bayram bezagini 1 daqiqa sinab ko'rish:\n" +
                        Decor.names.entries.joinToString("\n") { (++i).toString() + ". " + it.value + " — /bayram " + it.key } +
                        "\n\nYoki raqam bilan: /bayram 3" +
                        (if (prefs.bgPhoto) "\n\n(Surat foni turibdi — sinov paytida bezak ko'rinadi.)" else ""))
                } else {
                    State.fxPreview = k
                    State.fxPreviewUntil = System.currentTimeMillis() + 60000L
                    bot.send(chat, "\uD83C\uDF89 " + Decor.names[k] + " bezagi soat ekranida 1 daqiqa ko'rinadi.")
                }
            }
            low.startsWith("/yulduz") || low.contains("yulduzcha") -> {
                if (prefs.kids.isEmpty()) bot.send(chat, "Avval bolalarni qo'shing:\n/bola Ali\n/bola Madina")
                else bot.sendKb(chat, "\u2B50 Yulduzchalar (shu hafta):\n\n" + leaderboard() +
                    "\n\nPastdagi tugmalar bilan qo'shing yoki oling.", starKeyboard())
            }
            low.startsWith("/reyting") || low.contains("reyting") -> bot.sendKb(chat, "\uD83C\uDFC6 Shu hafta:\n\n" + leaderboard() +
                "\n\nJami (barcha vaqt):\n" + prefs.kids.sortedByDescending { it.total }.joinToString("\n") { "\u2022 " + it.name + " — " + it.total + " \u2B50" }, starKeyboard())
            low.contains("menyu") -> bot.send(chat, "Asosiy menyu", true)
            low.startsWith("/bola_ochir") -> bot.send(chat, delKid(text.substringAfter(' ', "")))
            low.startsWith("/bolalar") -> bot.send(chat, if (prefs.kids.isEmpty()) "Bolalar qo'shilmagan.\nQo'shish: /bola Ali"
                else "\uD83D\uDC67\uD83D\uDC66 Bolalar:\n" + prefs.kids.joinToString("\n") { "\u2022 " + it.name } + "\n\nQo'shish: /bola Ism\nO'chirish: /bola_ochir Ism")
            low.startsWith("/bola ") || low == "/bola" -> {
                val n = text.substringAfter(' ', "").trim()
                if (n.isEmpty()) bot.send(chat, "Masalan: /bola Ali")
                else bot.sendKb(chat, addKid(n), starKeyboard())
            }
            low.startsWith("/hafta") -> announceWeek(false)
            low.startsWith("/albom_tozala") -> {
                Album.clear(this)
                bot.send(chat, "Albom tozalandi.")
            }
            low.startsWith("/albom") -> bot.send(chat, "\uD83D\uDDBC Albomda " + Album.count(this) + " ta surat.\n" +
                "Suratni shu botga yuboring — albomga qo'shiladi.\nTozalash: /albom_tozala")
            low.startsWith("/slayd") -> {
                prefs.slideOn = !prefs.slideOn
                State.prefsVersion++
                bot.send(chat, if (prefs.slideOn) "\uD83D\uDDBC Slayd-shou yoqildi: " + Util.hm(prefs.slideFrom) + "–" + Util.hm(prefs.slideTo) +
                    "\nVaqtini soat sozlamalarida yoki Wi-Fi sahifasida o'zgartiring." else "Slayd-shou o'chirildi.")
            }
            low.startsWith("/ayt") -> {
                val msg = text.removePrefix("/ayt").trim()
                if (msg.isEmpty()) bot.send(chat, "Masalan: /ayt Bolalar, ovqat tayyor!")
                else {
                    Chime.play()
                    showEvent(R.drawable.w_mic, "Xabar", msg, 0xFF8FA8FF.toInt(), 60000L)
                    bot.send(chat, "\uD83D\uDCAC Ekranda ko'rsatildi. O'z ovozingiz eshitilishi uchun ovozli xabar yuboring \uD83C\uDF99")
                }
            }
            low.startsWith("/rasm") || low.contains("rasm") -> {
                bot.send(chat, "\uD83D\uDCF7 Rasm olinmoqda…")
                camera().takePhoto { jpg, err ->
                    if (jpg != null) bot.sendFile(chat, "sendPhoto", "photo", "uy.jpg", "image/jpeg", jpg, "\uD83C\uDFE0 Uy · " + nowHm())
                    else bot.send(chat, "\u26A0\uFE0F Kamera: " + err)
                }
            }
            low.startsWith("/video") || low.contains("video") -> {
                bot.send(chat, "\uD83C\uDFA5 10 soniyalik video yozilmoqda…")
                camera().recordVideo(10, true) { f, err ->
                    if (f != null) bot.sendFile(chat, "sendVideo", "video", "uy.mp4", "video/mp4", f.readBytes(), "\uD83C\uDFE0 Uy · " + nowHm())
                    else bot.send(chat, "\u26A0\uFE0F Video: " + err)
                }
            }
            low.startsWith("/holat") || low.contains("holat") -> bot.send(chat, statusText(), true)
            low.startsWith("/kuzatuv") || low.contains("kuzatuv") -> {
                prefs.motionOn = !prefs.motionOn
                camera().setMonitoring(prefs.motionOn)
                State.prefsVersion++
                bot.send(chat, if (prefs.motionOn) "\uD83D\uDC41 Harakat sezgich YOQILDI. Uyda harakat bo'lsa, surat yuboraman." else "Harakat sezgich o'chirildi.", true)
                if (prefs.motionOn) h.postDelayed({
                    if (State.camError.isNotEmpty()) bot.send(chat, "\u26A0\uFE0F Kamera: " + State.camError)
                }, 3000L)
            }
            low.startsWith("/ovoz") -> {
                val n = Regex("\\d+").find(text)?.value?.toIntOrNull()
                if (n == null) bot.send(chat, "Hozirgi ovoz: " + prefs.volume + "%. O'zgartirish: /ovoz 70")
                else {
                    prefs.volume = n.coerceIn(0, 100)
                    State.prefsVersion++
                    bot.send(chat, "\uD83D\uDD0A Ovoz: " + prefs.volume + "%")
                }
            }
            low.startsWith("/uxlash") -> {
                val m = parseHm(text)
                if (m == null) bot.send(chat, "Masalan: /uxlash 21:00")
                else {
                    prefs.bedtimes = listOf(m)
                    State.prefsVersion++
                    bot.send(chat, "\uD83C\uDF19 Bolalar uxlash vaqti: " + Util.hm(m))
                }
            }
            low.startsWith("/uygotish") || low.startsWith("/uyg") -> {
                val m = parseHm(text)
                if (m == null) bot.send(chat, "Masalan: /uygotish 07:00")
                else {
                    prefs.wakeTime = m
                    prefs.wakeOn = true
                    State.prefsVersion++
                    bot.send(chat, "\uD83C\uDF05 Uyg'otish vaqti: " + Util.hm(m))
                }
            }
            low.startsWith("/blok") -> {
                if (prefs.screenLock) bot.send(chat, "Ekran allaqachon bloklangan. Ochish: /ochish") else setScreenLock(true)
            }
            low.startsWith("/ochish") -> {
                if (!prefs.screenLock) bot.send(chat, "Ekran bloklanmagan.") else setScreenLock(false)
            }
            low.startsWith("/rejalar") -> {
                val l = prefs.schedVoice
                bot.send(chat, if (l.isEmpty()) "Rejalashtirilgan ovozli xabar yo'q.\nOvozli xabar yuborib, izohiga vaqt yozing (masalan 19:00)."
                else "\u23F0 Rejalashtirilgan xabarlar:\n" + l.joinToString("\n") {
                    val c = Calendar.getInstance(); c.timeInMillis = it.first
                    "• " + Util.hm(c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE))
                } + "\n\nHammasini bekor qilish: /bekor")
            }
            low.startsWith("/bekor") -> {
                for (it in prefs.schedVoice) java.io.File(schedDir(), it.second).delete()
                prefs.schedVoice = emptyList()
                bot.send(chat, "Barcha rejalashtirilgan xabarlar bekor qilindi.")
            }
            low.startsWith("/obhavo") -> {
                testWeather()
                bot.send(chat, statusText())
            }
            else -> bot.send(chat, helpText, true)
        }
    }

    private fun bedtime() {
        State.bedtimeUntil = System.currentTimeMillis() + 30000L
        State.cardUntil = 0L
        State.eventUntil = 0L
        if (State.heat < 2) wakeScreen()
        speaker?.announce(listOf(Uz.BED_TEXT, Uz.BED_TEXT), true, 2500L)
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
        State.cardUntil = System.currentTimeMillis() + State.CARD_MS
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
        evaluateBattery()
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

    /** Zaryad kam bo'lsa ekranni bloklash, zaryad olish boshlanganda ochish */
    private fun evaluateBattery() {
        val lvl = State.batteryLevel
        val was = State.battLow
        val now = prefs.battLockOn && lvl in 0..100 && !State.charging && lvl <= prefs.battLockAt &&
            System.currentTimeMillis() - startedAt > 60000L
        val keep = was && prefs.battLockOn && !State.charging && lvl < prefs.battLockAt + 10
        val nw = now || keep
        if (nw == was) return
        State.battLow = nw
        if (nw) {
            notifyOwner("\uD83D\uDD0B Soat telefonida zaryad " + lvl + "% qoldi — ekran bloklandi. Quvvatga ulang.")
            h.postDelayed({ if (State.battLow) lockNow() }, 1500L)
        } else {
            wakeScreen()
        }
    }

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
        if (nw == 2) notifyOwner("\uD83D\uDD25 Soat telefoni qizib ketdi (" + String.format(Locale.US, "%.0f", temp) + "°C), ekran xiralashtirildi.")
        if (nw == 2) {
            // Ekran avval qorayadi, so'ng (ruxsat bo'lsa) qulflanadi
            h.postDelayed({ if (State.heat == 2) lockNow() }, 1500L)
        } else if (old == 2) {
            wakeScreen()
        }
        updateNotif()
    }

    private fun setScreenLock(on: Boolean) {
        if (prefs.screenLock == on) return
        prefs.screenLock = on
        State.prefsVersion++
        if (on) {
            notifyOwner("\uD83D\uDD12 Soat ekrani bloklandi. Ochish: /ochish")
            h.postDelayed({ if (prefs.screenLock) lockNow() }, 1500L)
        } else {
            notifyOwner("\uD83D\uDD13 Soat ekrani blokdan ochildi.")
            wakeScreen()
        }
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
