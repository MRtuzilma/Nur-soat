package uz.nursoat

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/**
 * Namoz vaqtlarini hisoblash (internetsiz).
 * Usul: Bomdod va Xufton 15°, Asr — Hanafiy (soya 2 baravar). O'zbekistonda keng qo'llanadi.
 * Natija daqiqalarda: [Bomdod, Quyosh, Peshin, Asr, Shom, Xufton]
 */
object Prayer {
    val NAMES = arrayOf("Bomdod", "Quyosh", "Peshin", "Asr", "Shom", "Xufton")

    private fun dtr(d: Double) = d * Math.PI / 180.0
    private fun rtd(r: Double) = r * 180.0 / Math.PI
    private fun dsin(d: Double) = sin(dtr(d))
    private fun dcos(d: Double) = cos(dtr(d))
    private fun dtan(d: Double) = tan(dtr(d))
    private fun darcsin(x: Double) = rtd(asin(x))
    private fun darccos(x: Double) = rtd(acos(x.coerceIn(-1.0, 1.0)))
    private fun darctan2(y: Double, x: Double) = rtd(atan2(y, x))
    private fun darccot(x: Double) = rtd(atan(1.0 / x))
    private fun fix(a: Double, b: Double): Double {
        val r = a - b * floor(a / b)
        return if (r < 0) r + b else r
    }

    private fun julian(y0: Int, m0: Int, d: Int): Double {
        var y = y0
        var m = m0
        if (m <= 2) { y -= 1; m += 12 }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + d + b - 1524.5
    }

    /** (qiyalik, vaqt tenglamasi) */
    private fun sun(jd: Double): DoubleArray {
        val d = jd - 2451545.0
        val g = fix(357.529 + 0.98560028 * d, 360.0)
        val q = fix(280.459 + 0.98564736 * d, 360.0)
        val l = fix(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g), 360.0)
        val e = 23.439 - 0.00000036 * d
        val ra = fix(darctan2(dcos(e) * dsin(l), dcos(l)) / 15.0, 24.0)
        val eqt = q / 15.0 - ra
        val decl = darcsin(dsin(e) * dsin(l))
        return doubleArrayOf(decl, eqt)
    }

    fun times(cal: Calendar, lat: Double, lon: Double): IntArray {
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        val tz = TimeZone.getDefault().getOffset(cal.timeInMillis) / 3600000.0
        val jd = julian(y, m, d) - lon / (15.0 * 24.0)

        fun midDay(t: Double): Double = fix(12 - sun(jd + t)[1], 24.0)
        fun angleTime(angle: Double, t: Double, ccw: Boolean): Double {
            val decl = sun(jd + t)[0]
            val noon = midDay(t)
            val v = (-dsin(angle) - dsin(decl) * dsin(lat)) / (dcos(decl) * dcos(lat))
            val tt = darccos(v) / 15.0
            return noon + if (ccw) -tt else tt
        }
        fun asrTime(factor: Double, t: Double): Double {
            val decl = sun(jd + t)[0]
            val angle = -darccot(factor + dtan(abs(lat - decl)))
            return angleTime(angle, t, false)
        }

        val h = doubleArrayOf(
            angleTime(15.0, 5 / 24.0, true),      // Bomdod
            angleTime(0.833, 6 / 24.0, true),     // Quyosh chiqishi
            midDay(12 / 24.0),                    // Peshin
            asrTime(2.0, 13 / 24.0),              // Asr (Hanafiy)
            angleTime(0.833, 18 / 24.0, false),   // Shom
            angleTime(15.0, 18 / 24.0, false)     // Xufton
        )
        // Ehtiyot uchun odatiy qo'shimchalar (daqiqa)
        val extra = intArrayOf(0, 0, 2, 0, 2, 0)
        val out = IntArray(6)
        for (i in 0 until 6) {
            val hh = h[i] + tz - lon / 15.0
            var mins = Math.round(fix(hh, 24.0) * 60).toInt() + extra[i]
            mins = ((mins % 1440) + 1440) % 1440
            out[i] = mins
        }
        return out
    }

    /** Bugungi vaqtlar qisqa ko'rinishda (Quyoshsiz) */
    fun summary(t: IntArray): String {
        val idx = intArrayOf(0, 2, 3, 4, 5)
        return idx.joinToString("   ") { NAMES[it] + " " + Util.hm(t[it]) }
    }
}
