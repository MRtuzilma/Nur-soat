package uz.nursoat

import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Yoqimli "ding-dong" qo'ng'iroq ovozi (fayl kerak emas, o'zi yaratiladi). */
object Chime {
    fun play(): Long {
        return try {
            val sr = 22050
            val dur = 1.9
            val n = (sr * dur).toInt()
            val buf = ShortArray(n)
            val freqs = doubleArrayOf(1318.51, 1046.50)
            val starts = doubleArrayOf(0.0, 0.45)
            for (i in 0 until n) {
                val t = i.toDouble() / sr
                var v = 0.0
                for (k in freqs.indices) {
                    val tt = t - starts[k]
                    if (tt < 0) continue
                    val env = Math.exp(-tt * 3.0) * Math.min(1.0, tt * 200.0)
                    val f = freqs[k]
                    v += env * (Math.sin(2 * Math.PI * f * tt) +
                        0.35 * Math.sin(2 * Math.PI * f * 2.01 * tt) +
                        0.12 * Math.sin(2 * Math.PI * f * 3.0 * tt))
                }
                buf[i] = (v * 0.27 * 32767.0).coerceIn(-32767.0, 32767.0).toInt().toShort()
            }
            @Suppress("DEPRECATION")
            val track = AudioTrack(
                AudioManager.STREAM_MUSIC, sr, AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT, n * 2, AudioTrack.MODE_STATIC
            )
            track.write(buf, 0, n)
            track.setVolume(0.9f)
            track.play()
            Handler(Looper.getMainLooper()).postDelayed({
                try { track.release() } catch (e: Exception) { }
            }, (dur * 1000).toLong() + 500L)
            (dur * 1000).toLong() - 200L
        } catch (e: Exception) {
            0L
        }
    }
}

/**
 * Ovozli aytish. Telefonda o'zbek ovozi bo'lmasa, o'zbekcha matn
 * turk yoki rus ovoziga mos yozuvga o'girib o'qitiladi.
 */
class Speaker(ctx: Context) : TextToSpeech.OnInitListener {
    private val app = ctx.applicationContext
    private val prefs = Prefs(app)
    private val h = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var mode = MODE_UZ
    private val pending = ArrayList<Runnable>()

    init {
        tts = TextToSpeech(app, this)
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            State.voiceName = "Ovoz dvigateli topilmadi"
            return
        }
        ready = true
        applyLanguage()
        val list = ArrayList(pending)
        pending.clear()
        for (r in list) r.run()
    }

    fun applyLanguage() {
        val t = tts ?: return
        if (!ready) return
        val uz = Locale("uz", "UZ")
        val tr = Locale("tr", "TR")
        val ru = Locale("ru", "RU")
        fun ok(l: Locale): Boolean = try {
            t.isLanguageAvailable(l) >= TextToSpeech.LANG_AVAILABLE
        } catch (e: Exception) {
            false
        }
        mode = when (prefs.voice) {
            "uz" -> MODE_UZ
            "tr" -> MODE_TR
            "ru" -> MODE_RU
            else -> if (ok(uz)) MODE_UZ else if (ok(tr)) MODE_TR else if (ok(ru)) MODE_RU else MODE_UZ
        }
        val loc = when (mode) {
            MODE_TR -> tr
            MODE_RU -> ru
            else -> uz
        }
        try { t.setLanguage(loc) } catch (e: Exception) { }
        t.setSpeechRate(0.9f)
        State.voiceName = when (mode) {
            MODE_TR -> "Turk ovozi (o'zbekcha o'qiydi)"
            MODE_RU -> "Rus ovozi (o'zbekcha o'qiydi)"
            else -> if (ok(uz)) "O'zbek ovozi" else "O'zbek (telefonda yo'q bo'lishi mumkin)"
        }
    }

    fun announce(texts: List<String>, chime: Boolean, pauseMs: Long = 600L) {
        val job = Runnable { doAnnounce(texts, chime, pauseMs) }
        if (!ready) {
            pending.add(job)
            return
        }
        job.run()
    }

    private fun setVolume() {
        try {
            val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            var v = max * prefs.volume / 100
            if (prefs.volume > 0 && v < 1) v = 1
            am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
        } catch (e: Exception) { }
    }

    private fun doAnnounce(texts: List<String>, chime: Boolean, pauseMs: Long) {
        if (prefs.volume <= 0) return
        setVolume()
        val delay = if (chime) Chime.play() else 0L
        h.postDelayed({
            val t = tts
            if (t != null) {
                val params = Bundle()
                params.putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
                for (i in texts.indices) {
                    if (i > 0) t.playSilentUtterance(pauseMs, TextToSpeech.QUEUE_ADD, "p$i")
                    val q = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                    t.speak(convert(texts[i]), q, params, "s$i")
                }
            }
        }, delay)
    }

    fun shutdown() {
        try { tts?.shutdown() } catch (e: Exception) { }
        tts = null
    }

    private fun convert(s: String): String = when (mode) {
        MODE_TR -> toTurkish(s)
        MODE_RU -> toRussian(s)
        else -> s
    }

    companion object {
        const val MODE_UZ = 0
        const val MODE_TR = 1
        const val MODE_RU = 2

        private fun norm(s: String): String = s.lowercase(Locale.ROOT)
            .replace('‘', '\'').replace('’', '\'').replace('ʻ', '\'')
            .replace('ʼ', '\'').replace('`', '\'')

        /** O'zbek lotin -> turkcha o'qilishi */
        fun toTurkish(s0: String): String {
            var s = norm(s0)
            s = s.replace("o'", "o").replace("g'", "g")
                .replace("sh", "ş").replace("ch", "ç")
                .replace("q", "k").replace("x", "h").replace("j", "c")
                .replace("'", "")
            return s
        }

        /** O'zbek lotin -> kirill (rus ovozi uchun) */
        fun toRussian(s0: String): String {
            var s = norm(s0)
            val pairs = arrayOf(
                "o'" to "о", "g'" to "г", "sh" to "ш", "ch" to "ч",
                "ya" to "я", "yo" to "ё", "yu" to "ю", "ye" to "е"
            )
            for ((a, b) in pairs) s = s.replace(a, b)
            val sb = StringBuilder()
            for (c in s) {
                sb.append(
                    when (c) {
                        'a' -> "а"; 'b' -> "б"; 'd' -> "д"; 'e' -> "е"; 'f' -> "ф"
                        'g' -> "г"; 'h' -> "х"; 'i' -> "и"; 'j' -> "ж"; 'k' -> "к"
                        'l' -> "л"; 'm' -> "м"; 'n' -> "н"; 'o' -> "о"; 'p' -> "п"
                        'q' -> "к"; 'r' -> "р"; 's' -> "с"; 't' -> "т"; 'u' -> "у"
                        'v' -> "в"; 'x' -> "х"; 'y' -> "й"; 'z' -> "з"; '\'' -> ""
                        else -> c.toString()
                    }
                )
            }
            return sb.toString()
        }
    }
}
