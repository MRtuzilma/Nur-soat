package uz.nursoat

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class Hour(val label: String, val code: Int, val day: Boolean, val temp: Int)

class WeatherData(
    val temp: Int,
    val feels: Int,
    val hum: Int,
    val wind: Double,
    val code: Int,
    val isDay: Boolean,
    val tMax: Int,
    val tMin: Int,
    val sunrise: Int,
    val sunset: Int,
    val hours: List<Hour>,
    val fetched: Long,
    val place: String,
    val tmrMax: Int = 0,
    val tmrMin: Int = 0,
    val tmrCode: Int = -1
)

/** Open-Meteo (kalitsiz, bepul) */
object Weather {
    const val K_SUN = 0
    const val K_MOON = 1
    const val K_PARTLY_DAY = 2
    const val K_PARTLY_NIGHT = 3
    const val K_CLOUD = 4
    const val K_FOG = 5
    const val K_RAIN = 6
    const val K_SNOW = 7
    const val K_STORM = 8

    fun desc(code: Int, day: Boolean): String = when (code) {
        0 -> if (day) "Quyoshli, ochiq osmon" else "Ochiq osmon"
        1 -> "Asosan ochiq"
        2 -> "Qisman bulutli"
        3 -> "Bulutli"
        45, 48 -> "Tuman"
        51, 53, 55 -> "Mayda yomg'ir"
        56, 57, 66, 67 -> "Muzli yomg'ir"
        61 -> "Yengil yomg'ir"
        63 -> "Yomg'ir"
        65 -> "Kuchli yomg'ir"
        71 -> "Yengil qor"
        73 -> "Qor yog'moqda"
        75 -> "Kuchli qor"
        77 -> "Mayda qor"
        80, 81 -> "Jala"
        82 -> "Kuchli jala"
        85, 86 -> "Qorli jala"
        95 -> "Momaqaldiroq"
        96, 99 -> "Do'l va momaqaldiroq"
        else -> "Ob-havo"
    }

    fun kind(code: Int, day: Boolean): Int = when (code) {
        0 -> if (day) K_SUN else K_MOON
        1, 2 -> if (day) K_PARTLY_DAY else K_PARTLY_NIGHT
        3 -> K_CLOUD
        45, 48 -> K_FOG
        in 51..67, in 80..82 -> K_RAIN
        in 71..77, 85, 86 -> K_SNOW
        in 95..99 -> K_STORM
        else -> K_CLOUD
    }

    private fun get(u: String): String {
        val conn = URL(u).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        conn.setRequestProperty("User-Agent", "NurSoat/1.0 (Android)")
        try {
            val code = conn.responseCode
            if (code != 200) throw IOException("HTTP $code")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /** Avval https, eski telefonlarda ishlamasa http */
    private fun getAny(path: String): String = try {
        get("https://$path")
    } catch (e: Exception) {
        get("http://$path")
    }

    fun load(lat: Double, lon: Double): String {
        val path = "api.open-meteo.com/v1/forecast?latitude=" + String.format(Locale.US, "%.4f", lat) +
            "&longitude=" + String.format(Locale.US, "%.4f", lon) +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m,is_day" +
            "&hourly=temperature_2m,weather_code" +
            "&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset,weather_code" +
            "&wind_speed_unit=ms&timezone=auto&forecast_days=2"
        return getAny(path)
    }

    /** Shahar nomi bo'yicha koordinata: (topilgan nom, lat, lon) */
    fun geocode(name: String): Triple<String, Double, Double>? {
        val path = "geocoding-api.open-meteo.com/v1/search?count=1&language=ru&format=json&name=" +
            URLEncoder.encode(name.trim(), "UTF-8")
        val o = JSONObject(getAny(path))
        val arr = o.optJSONArray("results") ?: return null
        if (arr.length() == 0) return null
        val r = arr.getJSONObject(0)
        val country = r.optString("country", "")
        val found = r.optString("name", name) + if (country.isNotEmpty()) ", $country" else ""
        return Triple(found, r.getDouble("latitude"), r.getDouble("longitude"))
    }

    private fun toMin(s: String): Int {
        val i = s.indexOf('T')
        if (i < 0 || s.length < i + 6) return -1
        val hh = s.substring(i + 1, i + 3).toIntOrNull() ?: return -1
        val mm = s.substring(i + 4, i + 6).toIntOrNull() ?: return -1
        return hh * 60 + mm
    }

    fun parse(json: String, place: String, fetched: Long): WeatherData {
        val o = JSONObject(json)
        val c = o.getJSONObject("current")
        val d = o.getJSONObject("daily")
        val sunrise = toMin(d.getJSONArray("sunrise").getString(0))
        val sunset = toMin(d.getJSONArray("sunset").getString(0))

        val hours = ArrayList<Hour>()
        val hr = o.getJSONObject("hourly")
        val times = hr.getJSONArray("time")
        val temps = hr.getJSONArray("temperature_2m")
        val codes = hr.getJSONArray("weather_code")
        val nowKey = SimpleDateFormat("yyyy-MM-dd'T'HH", Locale.US).format(Date())
        var idx = -1
        for (k in 0 until times.length()) {
            if (times.getString(k).startsWith(nowKey)) { idx = k; break }
        }
        if (idx >= 0) {
            for (step in 1..6) {
                val k = idx + step * 2
                if (k >= times.length()) break
                val t = times.getString(k)
                val m = toMin(t)
                val day = sunrise in 0 until sunset && m >= sunrise && m < sunset
                hours.add(Hour(Util.hm(m), codes.optInt(k, 3), day, temps.optDouble(k, 0.0).roundToInt()))
            }
        }

        return WeatherData(
            temp = c.getDouble("temperature_2m").roundToInt(),
            feels = c.optDouble("apparent_temperature", c.getDouble("temperature_2m")).roundToInt(),
            hum = c.optInt("relative_humidity_2m", 0),
            wind = c.optDouble("wind_speed_10m", 0.0),
            code = c.optInt("weather_code", 3),
            isDay = c.optInt("is_day", 1) == 1,
            tMax = d.getJSONArray("temperature_2m_max").getDouble(0).roundToInt(),
            tMin = d.getJSONArray("temperature_2m_min").getDouble(0).roundToInt(),
            sunrise = sunrise,
            sunset = sunset,
            hours = hours,
            fetched = fetched,
            place = place,
            tmrMax = d.getJSONArray("temperature_2m_max").optDouble(1, 0.0).roundToInt(),
            tmrMin = d.getJSONArray("temperature_2m_min").optDouble(1, 0.0).roundToInt(),
            tmrCode = d.optJSONArray("weather_code")?.optInt(1, -1) ?: -1
        )
    }

    fun emoji(code: Int, day: Boolean): String = when (code) {
        0 -> if (day) "\u2600\uFE0F" else "\uD83C\uDF19"
        1 -> if (day) "\uD83C\uDF24\uFE0F" else "\uD83C\uDF19"
        2 -> if (day) "\u26C5" else "\u2601\uFE0F"
        3 -> "\u2601\uFE0F"
        45, 48 -> "\uD83C\uDF2B\uFE0F"
        in 51..67, in 80..82 -> "\uD83C\uDF27\uFE0F"
        in 71..77, 85, 86 -> "\uD83C\uDF28\uFE0F"
        in 95..99 -> "\u26C8\uFE0F"
        else -> "\u2601\uFE0F"
    }

    /** Zamonaviy 3D belgi (Fluent Emoji, MIT litsenziya) */
    fun image(code: Int, day: Boolean): Int = when (code) {
        0 -> if (day) R.drawable.w_sun else R.drawable.w_moon
        1 -> if (day) R.drawable.w_sun_small_cloud else R.drawable.w_moon
        2 -> if (day) R.drawable.w_sun_cloud else R.drawable.w_cloud
        3 -> R.drawable.w_cloud
        45, 48 -> R.drawable.w_fog
        80, 81, 82 -> if (day) R.drawable.w_sun_rain else R.drawable.w_rain
        in 51..67 -> R.drawable.w_rain
        in 71..77, 85, 86 -> R.drawable.w_snow
        in 95..99 -> R.drawable.w_storm
        else -> R.drawable.w_cloud
    }

    /** Ob-havoga mos fon: (yuqori rang, pastki rang, nur rangi) */
    fun palette(code: Int, day: Boolean): IntArray = when (kind(code, day)) {
        K_SUN, K_PARTLY_DAY -> intArrayOf(0xFF0E2A55.toInt(), 0xFF06101F.toInt(), 0xFFFFB347.toInt())
        K_MOON, K_PARTLY_NIGHT -> intArrayOf(0xFF111A42.toInt(), 0xFF05070F.toInt(), 0xFFFFE08A.toInt())
        K_RAIN -> intArrayOf(0xFF15253A.toInt(), 0xFF070C14.toInt(), 0xFF4FC3F7.toInt())
        K_SNOW -> intArrayOf(0xFF1C2C44.toInt(), 0xFF0A111D.toInt(), 0xFFCFE8FF.toInt())
        K_STORM -> intArrayOf(0xFF1E1638.toInt(), 0xFF09070F.toInt(), 0xFFB18CFF.toInt())
        else -> intArrayOf(0xFF1A2232.toInt(), 0xFF090D14.toInt(), 0xFF9FB4D0.toInt())
    }

    /** Ko'chaga chiqish uchun tavsiya */
    fun advice(w: WeatherData): String = adviceList(w).joinToString(" ")

    fun adviceList(w: WeatherData): List<String> {
        val t = w.feels
        val parts = ArrayList<String>()
        parts.add(
            when {
                t <= -5 -> "Bugun havo juda sovuq. Qalin kiyining, shapka va qo'lqopni unutmang."
                t <= 5 -> "Bugun havo sovuq. Issiq kiyinishni unutmang."
                t <= 12 -> "Bugun havo biroz sovuq. Issiq kiyinishni unutmang."
                t <= 19 -> "Havo salqin. Ustingizga yengil kurtka oling."
                t <= 27 -> "Havo iliq va yoqimli."
                t <= 34 -> "Havo issiq. Yengil kiyining va suv ichishni unutmang."
                else -> "Havo juda issiq. Quyosh ostida uzoq turmang, ko'proq suv iching."
            }
        )
        when (kind(w.code, true)) {
            K_RAIN -> parts.add("Yomg'ir yog'moqda, soyabon olishni unutmang.")
            K_SNOW -> parts.add("Qor yog'moqda, yo'llar sirpanchiq bo'lishi mumkin, ehtiyot bo'ling.")
            K_STORM -> parts.add("Momaqaldiroq bor, iloji bo'lsa uyda qoling.")
            K_FOG -> parts.add("Tuman tushgan, yo'lda ehtiyot bo'ling.")
            else -> {
                val soon = w.hours.take(3).map { kind(it.code, true) }
                if (soon.contains(K_RAIN) || soon.contains(K_STORM)) {
                    parts.add("Keyinroq yomg'ir yog'ishi mumkin, soyabon olib chiqing.")
                } else if (soon.contains(K_SNOW)) {
                    parts.add("Keyinroq qor yog'ishi mumkin.")
                }
            }
        }
        if (w.wind >= 10.0) parts.add("Kuchli shamol esmoqda.")
        return parts
    }

    /** Ertangi ob-havo haqida tavsiya gaplari */
    fun tomorrowList(w: WeatherData): List<String> {
        val parts = ArrayList<String>()
        if (w.tmrCode >= 0) when (kind(w.tmrCode, true)) {
            K_SUN -> parts.add("Ertaga havo ochiq va quyoshli bo'ladi.")
            K_PARTLY_DAY -> parts.add("Ertaga havo qisman bulutli bo'ladi.")
            K_CLOUD -> parts.add("Ertaga havo bulutli bo'ladi.")
            K_FOG -> parts.add("Ertaga tuman tushishi mumkin, ehtiyot bo'ling.")
            K_RAIN -> parts.add("Ertaga yomg'ir yog'ishi kutilmoqda, soyabonni unutmang.")
            K_SNOW -> parts.add("Ertaga qor yog'ishi kutilmoqda.")
            K_STORM -> parts.add("Ertaga momaqaldiroq bo'lishi mumkin.")
            else -> { }
        }
        when {
            w.tmrMax <= 0 -> parts.add("Havo juda sovuq bo'ladi, bolalarni qalin kiyintiring.")
            w.tmrMax <= 10 -> parts.add("Havo sovuq bo'ladi, bolalarni issiq kiyintiring.")
            w.tmrMax >= 35 -> parts.add("Havo juda issiq bo'ladi, ko'proq suv iching.")
            else -> { }
        }
        return parts
    }

    /** Ertangi ob-havo — ovozda aytiladigan gaplar */
    fun tomorrowParts(w: WeatherData): List<String> {
        val list = ArrayList<String>()
        list.add(Uz.TOMORROW_DAY + " " + Uz.num(w.tmrMax) + " daraja.")
        list.add(Uz.TOMORROW_NIGHT + " " + Uz.num(w.tmrMin) + " daraja.")
        list.addAll(tomorrowList(w))
        return list
    }

    /** Ovozda aytiladigan gaplar (har biri ilova ichidagi yozuvga mos keladi) */
    fun phraseParts(w: WeatherData): List<String> {
        val list = ArrayList<String>()
        list.add("Hozir havo harorati " + Uz.num(w.temp) + " daraja.")
        list.add(desc(w.code, w.isDay) + ".")
        list.addAll(adviceList(w))
        return list
    }
}
