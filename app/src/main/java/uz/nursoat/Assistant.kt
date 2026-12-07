package uz.nursoat

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Ovozli yordamchi: «Tivi» deb chaqiriladi, «Labbay» deydi va televizor buyruqlarini bajaradi.
 * Nutq telefonning o'zida, internetsiz taniladi (Vosk, o'zbekcha kichik model).
 */
class Assistant(ctx: Context, private val say: (List<String>) -> Unit) {
    private val app = ctx.applicationContext
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var on = false
    @Volatile private var rec: Recognizer? = null
    private var model: Model? = null
    @Volatile private var loading = false
    private var flushed = true

    // 0 — kutish, 1 — buyruq tinglash, 2 — ovozni qanchaga ko'tarish, 3 — qanchaga kamaytirish
    @Volatile private var mode = 0
    @Volatile private var until = 0L

    private val listener: (ShortArray, Int) -> Unit = { f, n -> onFrame(f, n) }

    companion object {
        const val MODEL_URL = "https://github.com/MRtuzilma/Nur-soat/releases/download/vosk-uz/vosk-uz.zip"
        const val MODEL_URL2 = "https://alphacephei.com/vosk/models/vosk-model-small-uz-0.22.zip"

        /** Chaqiruv so'zlari: TV, Tivi, Televizor (va «televiziya» kabi shakllari) */
        val WAKE = arrayOf("tivi", "tv", "televizor", "televizorga", "televizorni")

        /** Faqat shu so'zlar taniladi — begona gaplar «[unk]» bo'lib qoladi */
        val WORDS = listOf(
            "tivi", "tv", "televizor", "televizorni", "televizorga", "efir", "efirni",
            "kanal", "kanalni", "kanalga", "kanallar",
            "yutub", "youtube", "video", "videoni", "videoga",
            "ovoz", "ovozni", "ovozini", "ovozi",
            "oldinga", "orqaga", "keyingi", "oldingi", "keyingisi", "oldingisi", "keyingisiga", "oldingisiga",
            "o'tkaz", "o'tkazing", "o'tkazib", "qaytar", "qaytaring", "qaytarib", "qayt", "qayting",
            "och", "oching", "ochib", "ko'rsat", "ko'rsating",
            "balandlat", "balandlatib", "baland", "balandroq", "ko'tar", "ko'taring", "ko'tarib", "oshir", "oshiring", "oshirib", "qo'sh", "qo'shing",
            "kamaytiring", "kamaytirib", "pasaytirib", "pasaytirish", "pastroq", "past",
            "tushiring", "tushirib", "sekinroq",
            "o'chir", "o'chiring", "yoq", "yoqing", "qil", "qiling", "gacha",
            "uyga", "uy", "bosh", "asosiy", "ekran", "ekranga", "ekranni", "sahifa", "sahifaga", "menyu", "menyuni", "menyuga",
            "domashni",
            "nol", "bir", "ikki", "uch", "to'rt", "besh", "olti", "yetti", "sakkiz", "to'qqiz",
            "o'n", "yigirma", "o'ttiz", "qirq", "ellik", "oltmish", "yetmish", "sakson", "to'qson", "yuz",
            "birga", "ikkiga", "uchga", "to'rtga", "beshga", "oltiga", "yettiga", "sakkizga", "to'qqizga",
            "o'nga", "yigirmaga", "o'ttizga", "qirqqa", "ellikka", "oltmishga", "yetmishga", "saksonga", "to'qsonga", "yuzga",
            "pauza", "to'xtat", "davom",
            "[unk]"
        )

        private val NUM = mapOf(
            "nol" to 0, "bir" to 1, "ikki" to 2, "uch" to 3, "to'rt" to 4, "besh" to 5, "olti" to 6, "yetti" to 7,
            "sakkiz" to 8, "to'qqiz" to 9, "o'n" to 10, "yigirma" to 20, "o'ttiz" to 30, "qirq" to 40, "ellik" to 50,
            "oltmish" to 60, "yetmish" to 70, "sakson" to 80, "to'qson" to 90, "yuz" to 100
        )

        fun norm(t: String): String = t.lowercase().replace('‘', '\'').replace('’', '\'').replace('ʻ', '\'').replace('`', '\'')

        /** «qirq besh», «ellikka», «yuz» → son */
        fun number(tokens: List<String>): Int? {
            var total = 0
            var any = false
            for (t0 in tokens) {
                var t = t0
                for (suf in arrayOf("gacha", "ga", "ka", "qa")) {
                    if (t.endsWith(suf) && NUM.containsKey(t.dropLast(suf.length))) { t = t.dropLast(suf.length); break }
                }
                // «qirqqa» → «qirq»
                if (!NUM.containsKey(t) && t.endsWith("q") && NUM.containsKey(t.dropLast(1))) t = t.dropLast(1)
                val v = NUM[t] ?: continue
                any = true
                total = if (v == 100) (if (total in 1..9) total * 100 else 100 + total) else total + v
            }
            return if (any) total.coerceIn(0, 100) else null
        }
    }

    // ---------------- Model ----------------

    private fun modelDir() = File(app.filesDir, "vosk-uz")

    fun modelReady(): Boolean = File(modelDir(), "am/final.mdl").exists() && File(modelDir(), "graph/HCLr.fst").exists()

    fun setOn(v: Boolean) {
        if (v == on) return
        on = v
        if (v) {
            MicHub.add(listener)
            ensureModel()
        } else {
            MicHub.remove(listener)
            mode = 0
            State.assistMsg = ""
            State.assistStatus = "o'chiq"
        }
    }

    private fun ensureModel() {
        if (rec != null || loading) {
            if (rec != null) State.assistStatus = "tayyor — «Tivi» deb chaqiring"
            return
        }
        loading = true
        Thread {
            try {
                if (!modelReady()) download()
                State.assistStatus = "Nutq modeli ochilmoqda…"
                try { LibVosk.setLogLevel(LogLevel.WARNINGS) } catch (e: Throwable) { }
                val m = Model(modelDir().absolutePath)
                val r = Recognizer(m, MicHub.RATE.toFloat(), JSONArray(WORDS).toString())
                r.setWords(true)
                model = m
                rec = r
                State.assistStatus = "tayyor — «Tivi» deb chaqiring"
            } catch (e: Throwable) {
                State.assistStatus = "xato: " + (e.message ?: e.javaClass.simpleName)
                // keyinroq qayta urinish
                main.postDelayed({ if (on) ensureModel() }, 120000L)
            } finally {
                loading = false
            }
        }.start()
    }

    private fun download() {
        val tmpZip = File(app.cacheDir, "vosk-uz.zip")
        var ok = false
        for (u in arrayOf(MODEL_URL, MODEL_URL2)) {
            try {
                var url = URL(u)
                var c: HttpURLConnection
                var hops = 0
                while (true) {
                    c = url.openConnection() as HttpURLConnection
                    c.instanceFollowRedirects = false
                    c.connectTimeout = 15000
                    c.readTimeout = 30000
                    val code = c.responseCode
                    if (code in 300..399 && hops < 6) {
                        url = URL(url, c.getHeaderField("Location"))
                        c.disconnect()
                        hops++
                        continue
                    }
                    if (code != 200) throw Exception("HTTP $code")
                    break
                }
                val total = c.contentLength.toLong()
                c.inputStream.use { inp ->
                    tmpZip.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var got = 0L
                        while (true) {
                            val k = inp.read(buf)
                            if (k < 0) break
                            out.write(buf, 0, k)
                            got += k
                            val pct = if (total > 0) (got * 100 / total).toInt() else (got / 1048576).toInt()
                            State.assistStatus = "Nutq modeli yuklanmoqda: " + pct + (if (total > 0) "%" else " MB")
                        }
                    }
                }
                ok = true
                break
            } catch (e: Exception) {
                State.assistStatus = "Yuklab bo'lmadi, boshqa manzildan urinilmoqda…"
            }
        }
        if (!ok) throw Exception("modelni yuklab bo'lmadi (internetni tekshiring)")
        State.assistStatus = "Model ochilmoqda…"
        val dest = modelDir()
        val tmpDir = File(app.filesDir, "vosk-uz.tmp")
        tmpDir.deleteRecursively()
        tmpDir.mkdirs()
        ZipInputStream(tmpZip.inputStream().buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val name = e.name.substringAfter('/', "")
                if (name.isEmpty() || name.contains("..")) continue
                val f = File(tmpDir, name)
                if (e.isDirectory) { f.mkdirs(); continue }
                f.parentFile?.mkdirs()
                f.outputStream().use { z.copyTo(it) }
            }
        }
        tmpZip.delete()
        dest.deleteRecursively()
        if (!tmpDir.renameTo(dest)) throw Exception("model saqlanmadi")
    }

    // ---------------- Tinglash ----------------

    private fun onFrame(frame: ShortArray, n: Int) {
        val r = rec ?: return
        val now = System.currentTimeMillis()
        if (mode != 0 && now > until) {
            mode = 0
            State.assistMsg = ""
        }
        // Soatning o'z ovozi — tinglanmaydi
        if (State.speaking || now - State.speakEndAt < 500) {
            if (!flushed) {
                r.reset()
                flushed = true
            }
            return
        }
        flushed = false
        try {
            if (r.acceptWaveForm(frame, n)) handle(r.result)
        } catch (e: Throwable) { }
    }

    private fun handle(json: String) {
        val o = try { JSONObject(json) } catch (e: Exception) { return }
        val toks = ArrayList<String>()
        val confs = ArrayList<Double>()
        val arr = o.optJSONArray("result")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val w = arr.getJSONObject(i)
                val t = norm(w.optString("word"))
                if (t == "[unk]" || t.isEmpty()) continue
                toks.add(t)
                confs.add(w.optDouble("conf", 1.0))
            }
        } else {
            for (t in o.optString("text").split(" ")) {
                val x = norm(t)
                if (x.isNotEmpty() && x != "[unk]") { toks.add(x); confs.add(1.0) }
            }
        }
        if (toks.isEmpty()) return
        main.post { process(toks, confs) }
    }

    private fun process(toks: List<String>, confs: List<Double>) {
        val now = System.currentTimeMillis()
        if (mode == 2 || mode == 3) {
            val n = number(toks)
            if (n != null) {
                if (!Tv.connected) { say(listOf(Uz.TV_OFF)); idle(); return }
                Tv.setVolume(n)
                flash("🔊 Ovoz → " + n)
                say(listOf(Uz.XOP))
                idle()
                return
            }
        }
        if (mode != 0) {
            val rest = if (WAKE.contains(toks[0]) && toks.size > 1 && !isTvShow(toks)) toks.drop(1) else toks
            if (rest.size == 1 && WAKE.contains(rest[0])) { labbay(); return }
            if (!execute(rest)) {
                say(listOf(Uz.NOT_UNDERSTOOD))
                until = now + 8000L
                mode = 1
                State.assistMsg = "🎙 Tushunmadim — qaytadan ayting"
            }
            return
        }
        // Kutish holati: faqat «Tivi» bilan boshlangan gap
        var wi = -1
        for (i in toks.indices) {
            if (WAKE.contains(toks[i]) && confs[i] >= 0.5) { wi = i; break }
        }
        if (wi < 0) return
        val rest = toks.drop(wi + 1)
        if (rest.isEmpty()) { labbay(); return }
        // «Televizorni ko'rsat» kabi gapda chaqiruv so'zi buyruqning bir qismi bo'lishi mumkin
        if (!execute(rest) && !(toks[wi].startsWith("televizor") && execute(toks.drop(wi)))) labbay()
    }

    private fun labbay() {
        mode = 1
        until = System.currentTimeMillis() + 8000L
        State.assistMsg = "🎙 Labbay — tinglayapman…"
        State.assistUntil = until
        say(listOf(Uz.LABBAY))
    }

    private fun idle() {
        mode = 0
    }

    private fun flash(t: String) {
        State.assistMsg = t
        State.assistUntil = System.currentTimeMillis() + 2500L
    }

    private fun has(t: List<String>, vararg p: String): Boolean = t.any { w -> p.any { w.startsWith(it) } }

    private fun isTvShow(t: List<String>): Boolean =
        has(t, "televizor", "efir", "tivi", "tv") && has(t, "ko'rsat", "qayt", "och")

    /** Buyruqni bajarish; tushunilmasa false */
    private fun execute(t: List<String>): Boolean {
        val up = has(t, "baland", "ko'tar", "oshir", "qo'sh")
        val down = has(t, "kamay", "pasay", "past", "tushir", "ozay", "kichray", "sekin")
        val back = has(t, "orqaga", "oldingi", "qaytar")
        val fwd = has(t, "oldinga", "keyingi")
        val cmd: () -> Unit
        var msg: String
        when {
            has(t, "ovoz") || ((up || down) && !has(t, "kanal", "yutub", "youtube", "video")) -> {
                val n = number(t)
                if (n != null && (up || down || has(t, "ovoz"))) {
                    cmd = { Tv.setVolume(n) }
                    msg = "🔊 Ovoz → $n"
                } else if (up || down) {
                    if (!Tv.connected) { say(listOf(Uz.TV_OFF)); idle(); return true }
                    val cur = Tv.volPercent()
                    mode = if (up) 2 else 3
                    until = System.currentTimeMillis() + 10000L
                    State.assistUntil = until
                    State.assistMsg = "🔊 Hozir " + (if (cur >= 0) cur.toString() else "?") + " — qanchaga?"
                    say(listOf(if (up) Uz.volUpAsk(cur) else Uz.volDownAsk(cur)))
                    return true
                } else if (has(t, "o'chir")) {
                    cmd = { Tv.key(Tv.KEY_MUTE) }
                    msg = "🔇 Ovoz o'chirildi"
                } else return false
            }
            has(t, "yutub", "youtube", "video") -> {
                when {
                    has(t, "och", "ko'rsat") && !fwd && !back -> { cmd = { Tv.openLink("https://www.youtube.com") }; msg = "▶ YouTube ochilmoqda" }
                    fwd -> { cmd = { Tv.key(Tv.KEY_NEXT) }; msg = "⏭ Keyingi video" }
                    back -> { cmd = { Tv.key(Tv.KEY_PREV, 2, 350L) }; msg = "⏮ Oldingi video" }
                    has(t, "pauza", "to'xtat", "davom") -> { cmd = { Tv.key(Tv.KEY_PLAY_PAUSE) }; msg = "⏯" }
                    else -> { cmd = { Tv.openLink("https://www.youtube.com") }; msg = "▶ YouTube ochilmoqda" }
                }
            }
            has(t, "kanal") -> {
                if (back) { cmd = { Tv.key(Tv.KEY_CH_DOWN) }; msg = "📺 Kanal −" }
                else { cmd = { Tv.key(Tv.KEY_CH_UP) }; msg = "📺 Kanal +" }
            }
            has(t, "uy", "bosh", "asosiy", "domashn") -> { cmd = { Tv.key(Tv.KEY_HOME) }; msg = "🏠 Bosh ekran" }
            isTvShow(t) -> { cmd = { Tv.key(Tv.KEY_TV) }; msg = "📺 Televizor" }
            has(t, "menyu") -> { cmd = { Tv.key(Tv.KEY_MENU) }; msg = "☰ Menyu" }
            has(t, "pauza", "to'xtat", "davom") -> { cmd = { Tv.key(Tv.KEY_PLAY_PAUSE) }; msg = "⏯" }
            has(t, "o'chir") && has(t, "tivi", "tv", "televizor") -> { cmd = { Tv.key(Tv.KEY_POWER) }; msg = "⏻ Televizor" }
            back && t.size <= 2 -> { cmd = { Tv.key(Tv.KEY_BACK) }; msg = "↩ Orqaga" }
            else -> return false
        }
        if (!Tv.connected) {
            say(listOf(Uz.TV_OFF))
            idle()
            return true
        }
        cmd()
        flash(msg)
        say(listOf(Uz.XOP))
        idle()
        return true
    }

    fun shutdown() {
        setOn(false)
        try { rec?.close() } catch (e: Throwable) { }
        try { model?.close() } catch (e: Throwable) { }
        rec = null
        model = null
    }
}
