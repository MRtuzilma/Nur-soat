package uz.nursoat

import java.util.Calendar

/** Hijriy sana (jadval usuli, ±1 kun; sozlamalarda tuzatish mumkin) */
object Hijri {
    val MONTHS = arrayOf(
        "Muharram", "Safar", "Rabiul-avval", "Rabiul-oxir", "Jumodul-avval", "Jumodul-oxir",
        "Rajab", "Sha'bon", "Ramazon", "Shavvol", "Zulqa'da", "Zulhijja"
    )

    /** [yil, oy (1-12), kun] */
    fun of(cal0: Calendar, adjust: Int): IntArray {
        val cal = cal0.clone() as Calendar
        cal.add(Calendar.DAY_OF_MONTH, adjust)
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        val a = (14 - m) / 12
        val yy = y + 4800 - a
        val mm = m + 12 * a - 3
        val jd = d + (153 * mm + 2) / 5 + 365 * yy + yy / 4 - yy / 100 + yy / 400 - 32045
        var l = jd - 1948440 + 10632
        val n = (l - 1) / 10631
        l = l - 10631 * n + 354
        val j = ((10985 - l) / 5316) * ((50 * l) / 17719) + (l / 5670) * ((43 * l) / 15238)
        l = l - ((30 - j) / 15) * ((17719 * j) / 50) - (j / 16) * ((15238 * j) / 43) + 29
        val hm = (24 * l) / 709
        val hd = l - (709 * hm) / 24
        val hy = 30 * n + j - 30
        return intArrayOf(hy, hm, hd)
    }

    fun text(h: IntArray): String = h[2].toString() + "-" + MONTHS[(h[1] - 1).coerceIn(0, 11)] + " " + h[0]
}
