package uz.nursoat

import android.content.Context

class Prefs(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("nursoat", Context.MODE_PRIVATE)

    private fun gi(k: String, d: Int): Int = p.getInt(k, d)
    private fun gb(k: String, d: Boolean): Boolean = p.getBoolean(k, d)
    private fun gs(k: String, d: String): String = p.getString(k, d) ?: d
    private fun pi(k: String, v: Int) { p.edit().putInt(k, v).apply() }
    private fun pb(k: String, v: Boolean) { p.edit().putBoolean(k, v).apply() }
    private fun ps(k: String, v: String) { p.edit().putString(k, v).apply() }

    // Ko'rinish
    var colorIndex: Int
        get() = gi("color", 0)
        set(v) = pi("color", v)
    var showSeconds: Boolean
        get() = gb("secs2", false)
        set(v) = pb("secs2", v)
    var use24: Boolean
        get() = gb("h24", true)
        set(v) = pb("h24", v)
    var shiftOn: Boolean
        get() = gb("shift", true)
        set(v) = pb("shift", v)

    // Yorqinlik (foizda)
    var dayBright: Int
        get() = gi("dayB", 50)
        set(v) = pi("dayB", v)
    var nightBright: Int
        get() = gi("nightB", 8)
        set(v) = pi("nightB", v)
    var sunMode: Boolean
        get() = gb("sun", false)
        set(v) = pb("sun", v)
    var nightStart: Int
        get() = gi("nS", 19 * 60)
        set(v) = pi("nS", v)
    var nightEnd: Int
        get() = gi("nE", 7 * 60)
        set(v) = pi("nE", v)

    // Ovoz
    var hourlyChime: Boolean
        get() = gb("chime", true)
        set(v) = pb("chime", v)
    var quietOn: Boolean
        get() = gb("quiet", true)
        set(v) = pb("quiet", v)
    var quietStart: Int
        get() = gi("qS", 22 * 60)
        set(v) = pi("qS", v)
    var quietEnd: Int
        get() = gi("qE2", 6 * 60)
        set(v) = pi("qE2", v)
    var weatherSpeakHours: Int
        get() = gi("wSpeak", 2)
        set(v) = pi("wSpeak", v)
    var quietFromBed: Boolean
        get() = gb("qBed", true)
        set(v) = pb("qBed", v)
    var weatherVoice: Boolean
        get() = gb("wVoice", true)
        set(v) = pb("wVoice", v)
    var volume: Int
        get() = gi("vol", 70)
        set(v) = pi("vol", v)
    var voice: String
        get() = gs("voice", "auto")
        set(v) = ps("voice", v)

    // Ob-havo
    var cityName: String
        get() = gs("city", "Urganch")
        set(v) = ps("city", v)
    var lat: Float
        get() = p.getFloat("lat", 41.5506f)
        set(v) { p.edit().putFloat("lat", v).apply() }
    var lon: Float
        get() = p.getFloat("lon", 60.6317f)
        set(v) { p.edit().putFloat("lon", v).apply() }
    var useGps: Boolean
        get() = gb("gps", false)
        set(v) = pb("gps", v)
    var cardEvery: Int
        get() = gi("card2", 30)
        set(v) = pi("card2", v)
    var weatherJson: String
        get() = gs("wJson", "")
        set(v) = ps("wJson", v)
    var weatherPlace: String
        get() = gs("wPlace", "")
        set(v) = ps("wPlace", v)
    var weatherTime: Long
        get() = p.getLong("wTime", 0L)
        set(v) { p.edit().putLong("wTime", v).apply() }

    // Bolalar uxlash vaqtlari (kun boshidan daqiqalar)
    var bedtimes: List<Int>
        get() = gs("bed", "1260").split(",").mapNotNull { it.trim().toIntOrNull() }.distinct().sorted()
        set(v) = ps("bed", v.distinct().sorted().joinToString(","))

    // Kun tartibi eslatmalari: "daqiqa|eslatma raqami" ro'yxati
    var reminders: List<IntArray>
        get() = gs("rem", "").split(";").mapNotNull {
            val p2 = it.split("|")
            val m = p2.getOrNull(0)?.toIntOrNull()
            val i = p2.getOrNull(1)?.toIntOrNull()
            if (m != null && i != null && i in Uz.REMINDERS.indices) intArrayOf(m, i) else null
        }.sortedBy { it[0] }
        set(v) = ps("rem", v.joinToString(";") { it[0].toString() + "|" + it[1] })

    // Tug'ilgan kunlar: "oy-kun|Ism"
    var birthdays: List<Pair<String, String>>
        get() = gs("bday", "").split(";").mapNotNull {
            val i = it.indexOf('|')
            if (i <= 0) null else Pair(it.substring(0, i), it.substring(i + 1))
        }
        set(v) = ps("bday", v.joinToString(";") { it.first + "|" + it.second.replace(";", " ").replace("|", " ") })
    var holidaysOn: Boolean
        get() = gb("holOn", true)
        set(v) = pb("holOn", v)

    /** Ramazon rejimi: 0 — avtomatik (hijriy oy bo'yicha), 1 — yoqilgan, 2 — o'chiq */
    var ramadanMode: Int
        get() = gi("ramMode", 0)
        set(v) = pi("ramMode", v)
    var hijriAdj: Int
        get() = gi("hijriAdj", 0)
        set(v) = pi("hijriAdj", v)
    var hijriShow: Boolean
        get() = gb("hijriShow", true)
        set(v) = pb("hijriShow", v)

    // Dollar kursi
    var usdOn: Boolean
        get() = gb("usdOn", true)
        set(v) = pb("usdOn", v)

    // Chaqaloq monitori
    var babyOn: Boolean
        get() = gb("babyOn", false)
        set(v) = pb("babyOn", v)
    /** 0 — past, 1 — o'rta, 2 — yuqori sezgirlik */
    var babySens: Int
        get() = gi("babySens", 1)
        set(v) = pi("babySens", v)

    // Namoz vaqtlarini Telegram'ga yuborish
    var prayerTg: Boolean
        get() = gb("prayTg", true)
        set(v) = pb("prayTg", v)

    // Vaqtga qo'yilgan ovozli xabarlar: "vaqt(ms)|fayl nomi"
    var schedVoice: List<Pair<Long, String>>
        get() = gs("sched", "").split(";").mapNotNull {
            val i = it.indexOf('|')
            val t = if (i > 0) it.substring(0, i).toLongOrNull() else null
            if (t == null) null else Pair(t, it.substring(i + 1))
        }.sortedBy { it.first }
        set(v) = ps("sched", v.joinToString(";") { it.first.toString() + "|" + it.second })

    // Zaryad kam bo'lsa bloklash
    // Juma va muborak kunlar
    var holyOn: Boolean
        get() = gb("holyOn", true)
        set(v) = pb("holyOn", v)

    // Bolalar va yulduzchalar: "Ism|hafta|jami;..."
    var kids: List<Kid>
        get() = gs("kids", "").split(";").mapNotNull {
            val a = it.split("|")
            if (a.isEmpty() || a[0].isBlank()) null
            else Kid(a[0], a.getOrNull(1)?.toIntOrNull() ?: 0, a.getOrNull(2)?.toIntOrNull() ?: 0)
        }
        set(v) = ps("kids", v.joinToString(";") { it.name + "|" + it.week + "|" + it.total })
    var starWeekDone: Int
        get() = gi("starWeek", 0)
        set(v) = pi("starWeek", v)

    // Suratlar slayd-shousi
    var slideOn: Boolean
        get() = gb("slideOn", false)
        set(v) = pb("slideOn", v)
    var slideFrom: Int
        get() = gi("slideFrom", 13 * 60)
        set(v) = pi("slideFrom", v)
    var slideTo: Int
        get() = gi("slideTo", 14 * 60)
        set(v) = pi("slideTo", v)
    var slideSec: Int
        get() = gi("slideSec", 15)
        set(v) = pi("slideSec", v)
    var slideWeekend: Boolean
        get() = gb("slideWe", false)
        set(v) = pb("slideWe", v)

    // Jonli fon va bayram bezaklari
    var fxOn: Boolean
        get() = gb("fxOn", true)
        set(v) = pb("fxOn", v)
    /** O'chirib qo'yilgan bayram bezaklari (kalitlar, vergul bilan) */
    var decorOff: Set<String>
        get() = gs("decorOff", "").split(",").filter { it.isNotEmpty() }.toSet()
        set(v) = ps("decorOff", v.joinToString(","))
    var decorOn: Boolean
        get() = gb("decorOn", true)
        set(v) = pb("decorOn", v)
    /** Soat uslubi: 0 — nurli raqamlar, 1 — varaqli kartochkalar («4f») */
    var clockStyle: Int
        get() = gi("clockStyle2", 0)
        set(v) = pi("clockStyle2", v)
    /** Telegram orqali yuborilgan surat soat orqasida fon bo'lib turadi */
    var bgPhoto: Boolean
        get() = gb("bgPhoto", false)
        set(v) = pb("bgPhoto", v)

    // Ramazon: og'iz yopish / ochish
    /** Duo ekrani soat o'rniga chiqsin */
    var duaOn: Boolean
        get() = gb("duaOn", true)
        set(v) = pb("duaOn", v)
    /** Duo ovozda o'qilsin */
    var duaVoice: Boolean
        get() = gb("duaVoice", true)
        set(v) = pb("duaVoice", v)
    /** «Og'iz ochish vaqti bo'ldi» deb aytilsin */
    var duaCall: Boolean
        get() = gb("duaCall", true)
        set(v) = pb("duaCall", v)

    // Ob-havo fonlari
    /** Har tur uchun tanlangan fon kaliti */
    fun scene(cat: String): String = gs("sc_$cat", "")
    fun setScene(cat: String, key: String) = ps("sc_$cat", key)
    /** Har doim turadigan fon (bo'sh — ob-havoga qarab) */
    var scenePin: String
        get() = gs("scenePin", "")
        set(v) = ps("scenePin", v)
    /** Botdagi asosiy menyu tugmalari versiyasi */
    var kbVer: Int
        get() = gi("kbVer", 0)
        set(v) = pi("kbVer", v)

    // Televizor pulti
    var tvHost: String
        get() = gs("tvHost", "")
        set(v) = ps("tvHost", v)
    var tvName: String
        get() = gs("tvName", "")
        set(v) = ps("tvName", v)
    var tvPaired: Boolean
        get() = gb("tvPaired", false)
        set(v) = pb("tvPaired", v)
    var tvKey: String
        get() = gs("tvKey", "")
        set(v) = ps("tvKey", v)
    var tvCert: String
        get() = gs("tvCert", "")
        set(v) = ps("tvCert", v)

    // Ovozli yordamchi («Tivi» deb chaqiriladi)
    var assistOn: Boolean
        get() = gb("assistOn", false)
        set(v) = pb("assistOn", v)
    var assistMute: Boolean
        get() = gb("assistMute", true)
        set(v) = pb("assistMute", v)
    var assistQuiet: Boolean
        get() = gb("assistQuiet", false)
        set(v) = pb("assistQuiet", v)

    var screenLock: Boolean
        get() = gb("screenLock", false)
        set(v) = pb("screenLock", v)

    var battLockOn: Boolean
        get() = gb("battLock", true)
        set(v) = pb("battLock", v)
    var battLockAt: Int
        get() = gi("battAt", 20)
        set(v) = pi("battAt", v)

    // Harorat himoyasi (°C)
    var heatOn: Boolean
        get() = gb("heatOn", true)
        set(v) = pb("heatOn", v)
    var dimTemp: Int
        get() = gi("tDim", 40)
        set(v) = pi("tDim", v)
    var blockTemp: Int
        get() = gi("tBlock", 45)
        set(v) = pi("tBlock", v)
    var resumeTemp: Int
        get() = gi("tResume", 37)
        set(v) = pi("tResume", v)

    // Kundalik
    var wakeOn: Boolean
        get() = gb("wakeOn", true)
        set(v) = pb("wakeOn", v)
    var wakeTime: Int
        get() = gi("wakeT", 7 * 60)
        set(v) = pi("wakeT", v)
    var prayerOn: Boolean
        get() = gb("prayOn", true)
        set(v) = pb("prayOn", v)
    var prayerOnline: Boolean
        get() = gb("prayOnline", true)
        set(v) = pb("prayOnline", v)
    var prayerRegion: String
        get() = gs("prayRegion", "Urganch")
        set(v) = ps("prayRegion", v)
    var prayJson: String
        get() = gs("prayJson", "")
        set(v) = ps("prayJson", v)
    var prayKey: String
        get() = gs("prayKey", "")
        set(v) = ps("prayKey", v)
    var prayerVoice: Boolean
        get() = gb("prayVoice", true)
        set(v) = pb("prayVoice", v)
    var prayerInQuiet: Boolean
        get() = gb("prayQuiet", false)
        set(v) = pb("prayQuiet", v)
    var tomorrowOn: Boolean
        get() = gb("tmrOn", true)
        set(v) = pb("tmrOn", v)
    var tomorrowTime: Int
        get() = gi("tmrT", 20 * 60)
        set(v) = pi("tmrT", v)
    var chargerOn: Boolean
        get() = gb("chgOn", true)
        set(v) = pb("chgOn", v)
    var chargerInQuiet: Boolean
        get() = gb("chgQuiet", false)
        set(v) = pb("chgQuiet", v)

    // Telegram va kamera
    var tgToken: String
        get() = gs("tgToken", "")
        set(v) = ps("tgToken", v.trim())
    var tgOwner: Long
        get() = p.getLong("tgOwner", 0L)
        set(v) { p.edit().putLong("tgOwner", v).apply() }
    var camFront: Boolean
        get() = gb("camFront", true)
        set(v) = pb("camFront", v)
    var motionOn: Boolean
        get() = gb("motionOn", false)
        set(v) = pb("motionOn", v)
    /** 0 = past, 1 = o'rta, 2 = yuqori */
    var motionSens: Int
        get() = gi("motionSens", 1)
        set(v) = pi("motionSens", v)

    // Masofadan boshqarish
    var remoteOn: Boolean
        get() = gb("remote", true)
        set(v) = pb("remote", v)
    /** Wi-Fi sahifasi uchun 6 xonali PIN (tasodifiy, xavfsiz generator) */
    var pin: String
        get() {
            var v = gs("pin6", "")
            if (v.length != 6) {
                v = (100000 + java.security.SecureRandom().nextInt(900000)).toString()
                ps("pin6", v)
            }
            return v
        }
        set(v) = ps("pin6", v)

    /** Telegram'ga ulanish uchun bir martalik kod (10 daqiqa amal qiladi) */
    var tgPairCode: String
        get() = gs("tgPair", "")
        set(v) = ps("tgPair", v)
    var tgPairUntil: Long
        get() = p.getLong("tgPairUntil", 0L)
        set(v) { p.edit().putLong("tgPairUntil", v).apply() }
    var tgFails: Int
        get() = gi("tgFails", 0)
        set(v) = pi("tgFails", v)
    var tgLockUntil: Long
        get() = p.getLong("tgLock", 0L)
        set(v) { p.edit().putLong("tgLock", v).apply() }

    /** Ulanish oynasini ochish: 3 daqiqa ichida botga START bosgan kishi egasi bo'ladi */
    fun startPairing() {
        tgPairUntil = System.currentTimeMillis() + 3 * 60 * 1000L
        tgFails = 0
        tgLockUntil = 0L
    }

    fun pairingOpen(): Boolean = System.currentTimeMillis() < tgPairUntil

    /** Yangi ulanish kodini yaratish */
    fun newPairCode(): String {
        val c = (100000 + java.security.SecureRandom().nextInt(900000)).toString()
        tgPairCode = c
        tgPairUntil = System.currentTimeMillis() + 10 * 60 * 1000L
        tgFails = 0
        tgLockUntil = 0L
        return c
    }

    /** Amaldagi ulanish kodi (bo'lmasa bo'sh) */
    fun activePairCode(): String =
        if (tgPairCode.isNotEmpty() && System.currentTimeMillis() < tgPairUntil) tgPairCode else ""

    // Ichki
    var lastChime: String
        get() = gs("lastChime", "")
        set(v) = ps("lastChime", v)
    var lastBed: String
        get() = gs("lastBed", "")
        set(v) = ps("lastBed", v)
}

class Kid(val name: String, var week: Int, var total: Int)
