package uz.nursoat

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.MotionEvent
import android.webkit.WebView
import java.util.Calendar

/**
 * Bayram bezaklari: qaysi kuni qaysi bezak chiqishi.
 * Bezaklarning o'zi assets/decor/<kalit>.html sahifalarida (jonli SVG).
 */
object Decor {
    /** kalit -> nomi (bot va sozlamalar uchun) */
    val names = linkedMapOf(
        "yangiyil" to "Yangi yil",
        "navroz" to "Navro'z",
        "ayollar" to "8-mart",
        "xotira" to "Xotira va qadrlash kuni",
        "mustaqillik" to "Mustaqillik kuni",
        "ustoz" to "Ustozlar kuni",
        "bayroq" to "Davlat bayrog'i kuni",
        "konstitutsiya" to "Konstitutsiya kuni",
        "ramazon" to "Ramazon oyi",
        "ramazonhayit" to "Ramazon hayiti",
        "qurbonhayit" to "Qurbon hayiti",
        "tugilgan" to "Tug'ilgan kun"
    )

    private val emoji = mapOf(
        "yangiyil" to "\uD83C\uDF84", "navroz" to "\uD83C\uDF38", "ayollar" to "\uD83D\uDC90", "xotira" to "\uD83D\uDD25",
        "mustaqillik" to "\uD83C\uDF86", "ustoz" to "\uD83D\uDCD6", "bayroq" to "\uD83C\uDDFA\uD83C\uDDFF", "konstitutsiya" to "\uD83D\uDCD8",
        "ramazon" to "\uD83C\uDFEE", "ramazonhayit" to "\uD83C\uDF19", "qurbonhayit" to "\uD83D\uDD4C", "tugilgan" to "\uD83C\uDF82")
    fun label(k: String): String = (emoji[k] ?: "") + " " + names[k]

    /** Tugma matnidagi bayram nomi (to'liq mos kelsa): "🎄 Yangi yil", "📌 Har doim tursin: Yangi yil" */
    fun byLabel(text: String): String? {
        val q = Scenes.plain(text.substringAfterLast(": "))
        return names.keys.firstOrNull { Scenes.plain(names[it] ?: "") == q }
    }

    /** Eski Wi-Fi sahifa tugmalari uchun moslik */
    fun alias(k: String): String = when (k) {
        "newyear" -> "yangiyil"
        "ramadan" -> "ramazon"
        "hayit" -> "ramazonhayit"
        else -> k
    }

    /** Bugungi bezak: (kalit, ism) yoki null. Tug'ilgan kun boshqa bayramlardan ustun. */
    fun today(cal: Calendar, prefs: Prefs): Pair<String, String>? {
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        val bd = prefs.birthdays.filter { it.first == "$m-$d" }.map { it.second }
        val off = prefs.decorOff
        if (bd.isNotEmpty() && "tugilgan" !in off) return Pair("tugilgan", bd.joinToString(", "))
        val hj = Hijri.of(cal, prefs.hijriAdj)
        val key = when {
            // Hayitlar — katta bayram: bir necha kun oldin boshlanadi
            hj[1] == 10 && hj[2] <= 3 -> "ramazonhayit"
            hj[1] == 9 && hj[2] >= 28 -> "ramazonhayit"
            hj[1] == 12 && hj[2] in 7..13 -> "qurbonhayit"
            hj[1] == 9 -> "ramazon"
            (m == 12 && d >= 20) || (m == 1 && d <= 10) -> "yangiyil"
            m == 3 && d in 14..25 -> "navroz"
            m == 3 && d == 8 -> "ayollar"
            m == 5 && d == 9 -> "xotira"
            (m == 8 && d >= 28) || (m == 9 && d <= 2) -> "mustaqillik"
            m == 10 && d == 1 -> "ustoz"
            m == 11 && d == 18 -> "bayroq"
            m == 12 && d == 8 -> "konstitutsiya"
            else -> ""
        }
        return if (key.isEmpty() || key in off) null else Pair(key, "")
    }

    /** Bot uchun nom bo'yicha kalit topish ("navroz", "8-mart", "yangi yil"...) */
    fun find(q: String): String? {
        val s = q.lowercase().replace("'", "").replace("‘", "").replace("ʻ", "").replace(" ", "").replace("-", "")
        if (s.isEmpty()) return null
        s.toIntOrNull()?.let { n -> return names.keys.elementAtOrNull(n - 1) }
        for ((k, n) in names) {
            val nn = n.lowercase().replace("'", "").replace(" ", "").replace("-", "")
            if (k == s || nn.startsWith(s) || k.startsWith(s)) return k
        }
        return when {
            s.startsWith("8") || s.startsWith("ayol") -> "ayollar"
            s.startsWith("yangi") || s.startsWith("archa") -> "yangiyil"
            s.startsWith("qurbon") -> "qurbonhayit"
            s.startsWith("hayit") -> "ramazonhayit"
            s.startsWith("tug") -> "tugilgan"
            else -> null
        }
    }
}

/** Bezak sahifasini ko'rsatadigan WebView — bosishlarni o'tkazib yuboradi (soat ekrani ishlayveradi) */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
class DecorWeb(ctx: Context) : WebView(ctx) {
    var current = ""
        private set
    private var paused = false

    init {
        setBackgroundColor(Color.BLACK)
        settings.javaScriptEnabled = true
        settings.allowFileAccess = true
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        isFocusable = false
        isClickable = false
        isLongClickable = false
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun show(key: String, name: String) {
        val id = key + "#" + name
        if (id == current) { resumeAnim(); return }
        current = id
        val hash = if (name.isEmpty()) "" else "#" + android.net.Uri.encode(name)
        loadUrl("file:///android_asset/decor/$key.html$hash")
        resumeAnim()
    }

    fun clear() {
        if (current.isEmpty()) return
        current = ""
        loadUrl("about:blank")
        pauseAnim()
    }

    fun pauseAnim() {
        if (paused) return
        paused = true
        onPause()
    }

    fun resumeAnim() {
        if (!paused) return
        paused = false
        onResume()
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean = false
    override fun onTouchEvent(event: MotionEvent?): Boolean = false
}
