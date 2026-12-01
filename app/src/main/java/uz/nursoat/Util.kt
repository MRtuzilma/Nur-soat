package uz.nursoat

import android.content.Context
import android.graphics.Color
import java.util.Locale

/** Ilova bo'ylab umumiy holat (xizmat yozadi, ekran o'qiydi). */
object State {
    @Volatile var weather: WeatherData? = null
    @Volatile var weatherError: String? = null
    /** 0 = normal, 1 = qizigan (yorug'lik kamaytirilgan), 2 = juda qizigan (ekran bloklangan) */
    @Volatile var heat = 0
    @Volatile var batteryTemp = 0f
    /** Harorat ma'lumoti ishonchlimi (planshet/mashina qurilmalarida ko'pincha noto'g'ri) */
    @Volatile var tempValid = true
    @Volatile var batteryLevel = -1
    @Volatile var charging = false
    /** Zaryad kam — ekran bloklangan */
    @Volatile var battLow = false
    @Volatile var usdRate = ""
    @Volatile var speaking = false
    @Volatile var speakEndAt = 0L
    @Volatile var recUntil = 0L
    @Volatile var babyStatus = ""
    @Volatile var bedtimeUntil = 0L
    /** Ob-havo oynasi shu vaqtgacha ko'rinadi */
    @Volatile var cardUntil = 0L
    // Umumiy xabar oynasi (tong, namoz, ertangi ob-havo, zaryadlovchi)
    @Volatile var eventUntil = 0L
    @Volatile var eventIcon = 0
    @Volatile var eventTitle = ""
    @Volatile var eventSub = ""
    @Volatile var eventGlow = 0
    @Volatile var eventSeq = 0
    @Volatile var prayer: IntArray? = null
    @Volatile var prayerSrc = ""
    @Volatile var tgStatus = "sozlanmagan"
    @Volatile var tgBotName = ""
    @Volatile var camActive = false
    @Volatile var camError = ""
    /** Masofadan boshqarish serveri holati */
    @Volatile var remoteStatus = "ishga tushmagan"
    /** Sozlamalar masofadan o'zgarganda oshadi */
    @Volatile var prefsVersion = 0
    @Volatile var voiceName = ""
}

object Util {
    val colors = intArrayOf(
        0xFF39D5FF.toInt(), 0xFF3DFFA8.toInt(), 0xFFFFC44D.toInt(), 0xFFFF6FB5.toInt(),
        0xFFB18CFF.toInt(), 0xFFE8F1FF.toInt(), 0xFFFF6A4D.toInt()
    )
    val colorNames = arrayOf("Moviy", "Yashil", "Oltin", "Pushti", "Binafsha", "Oq", "Qizil")

    fun color(i: Int): Int = colors[if (i in colors.indices) i else 0]

    fun mix(a: Int, b: Int, t: Float): Int {
        val r = (Color.red(a) * (1 - t) + Color.red(b) * t).toInt()
        val g = (Color.green(a) * (1 - t) + Color.green(b) * t).toInt()
        val bl = (Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt()
        return Color.rgb(r, g, bl)
    }

    fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a shl 24)

    /** start..end oralig'ida (yarim tundan o'tishi mumkin), daqiqalarda */
    fun inRange(now: Int, start: Int, end: Int): Boolean {
        if (start == end) return false
        return if (start < end) now >= start && now < end else now >= start || now < end
    }

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun two(n: Int): String = String.format(Locale.US, "%02d", n)

    fun hm(min: Int): String = two(min / 60) + ":" + two(min % 60)
}

/** O'zbekcha so'zlar */
object Uz {
    private val ones = arrayOf("nol", "bir", "ikki", "uch", "to'rt", "besh", "olti", "yetti", "sakkiz", "to'qqiz")
    private val tens = arrayOf("", "o'n", "yigirma", "o'ttiz", "qirq", "ellik", "oltmish", "yetmish", "sakson", "to'qson")

    val days = arrayOf("Yakshanba", "Dushanba", "Seshanba", "Chorshanba", "Payshanba", "Juma", "Shanba")
    val months = arrayOf(
        "yanvar", "fevral", "mart", "aprel", "may", "iyun",
        "iyul", "avgust", "sentabr", "oktabr", "noyabr", "dekabr"
    )

    fun num(n: Int): String {
        if (n < 0) return "minus " + num(-n)
        if (n < 10) return ones[n]
        if (n < 100) {
            val t = tens[n / 10]
            val o = n % 10
            return if (o == 0) t else t + " " + ones[o]
        }
        if (n < 1000) {
            val hu = n / 100
            val r = n % 100
            val hs = if (hu == 1) "yuz" else ones[hu] + " yuz"
            return if (r == 0) hs else hs + " " + num(r)
        }
        return n.toString()
    }

    fun hourPhrase(h: Int): String = when (h) {
        0 -> "Yarim tun. Soat o'n ikki bo'ldi."
        12 -> "Soat o'n ikki bo'ldi. Tush vaqti."
        else -> "Soat " + num(h) + " bo'ldi."
    }

    const val VALUE_TIME = "Iltimos, vaqtni qadrlang."
    const val MORNING = "Xayrli tong, bolajonlar! Turish vaqti bo'ldi."
    const val CHARGER_OFF = "Zaryadlovchi uzildi. Iltimos, telefonni quvvatga ulang."
    const val CHARGER_ON = "Zaryadlovchi ulandi. Rahmat!"
    const val TOMORROW_DAY = "Ertaga kunduzi havo harorati"
    const val TOMORROW_NIGHT = "Kechasi"
    // Kun tartibi eslatmalari (Madina ovozida yozib olinadi)
    val REMINDERS = arrayOf(
        "Nonushta vaqti bo'ldi.", "Tushlik vaqti bo'ldi.", "Kechki ovqat vaqti bo'ldi.",
        "Tish yuvish vaqti bo'ldi.", "Dars qilish vaqti bo'ldi.", "Uy vazifasini qilish vaqti bo'ldi.",
        "Kitob o'qish vaqti bo'ldi.", "Sayr qilish vaqti bo'ldi.", "Dori ichish vaqti bo'ldi.",
        "Bog'chaga borish vaqti bo'ldi.", "Maktabga borish vaqti bo'ldi.", "Uxlashga tayyorlaning.",
        "Telefon va televizorni o'chirish vaqti bo'ldi.", "Namozga tayyorlaning.", "Suv ichishni unutmang."
    )
    const val SAHAR_10 = "Saharlikka o'n daqiqa qoldi."
    const val SAHAR_END = "Saharlik vaqti tugadi. Ro'zangiz qabul bo'lsin."
    const val IFTOR = "Iftorlik vaqti bo'ldi. Ro'zangiz qabul bo'lsin."
    const val BIRTHDAY = "Bugun oilamizda tug'ilgan kun! Tug'ilgan kuningiz muborak bo'lsin!"
    /** g: — milodiy, h: — hijriy sana; oy-kun|matn */
    val HOLIDAYS = arrayOf(
        "g:1-1|Yangi yil bayramingiz muborak bo'lsin!",
        "g:3-8|Bugun Xalqaro xotin-qizlar kuni. Bayramingiz muborak!",
        "g:3-21|Navro'z bayramingiz muborak bo'lsin!",
        "g:5-9|Bugun Xotira va qadrlash kuni.",
        "g:9-1|Mustaqillik bayramingiz muborak bo'lsin!",
        "g:10-1|Bugun O'qituvchi va murabbiylar kuni. Bayramingiz muborak!",
        "g:12-8|Bugun Konstitutsiya kuni. Bayramingiz muborak!",
        "h:9-1|Ramazon oyi muborak bo'lsin!",
        "h:10-1|Ramazon hayiti muborak bo'lsin!",
        "h:12-10|Qurbon hayiti muborak bo'lsin!"
    )
    val HOLIDAY_TITLES = arrayOf(
        "Yangi yil", "8-mart", "Navro'z", "Xotira kuni", "Mustaqillik kuni",
        "O'qituvchilar kuni", "Konstitutsiya kuni", "Ramazon oyi", "Ramazon hayiti", "Qurbon hayiti"
    )
    val PRAYER_TEXT = arrayOf(
        "Bomdod namozi vaqti kirdi.", "Quyosh chiqdi.", "Peshin namozi vaqti kirdi.",
        "Asr namozi vaqti kirdi.", "Shom namozi vaqti kirdi.", "Xufton namozi vaqti kirdi."
    )
    const val BED_TEXT = "Bolalar, uxlash vaqti bo'ldi. Endi uxlang!"
}
