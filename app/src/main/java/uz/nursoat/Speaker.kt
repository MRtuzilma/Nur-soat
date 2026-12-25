package uz.nursoat

import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import org.json.JSONObject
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
 * Ovozli aytish. Avval ilova ichidagi o'zbekcha yozuvlar (assets/voice) ijro etiladi.
 * Yozuv topilmasa, telefonning ovoz dvigateli (TTS) ishlatiladi.
 */
class Speaker(ctx: Context) : TextToSpeech.OnInitListener {
    private val app = ctx.applicationContext
    private val prefs = Prefs(app)
    private val h = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var mode = MODE_UZ
    private var player: MediaPlayer? = null
    private var gen = 0
    private var ttsNext: Runnable? = null
    private val clips: Map<String, String> = loadIndex()

    init {
        tts = TextToSpeech(app, this)
    }

    private fun loadIndex(): Map<String, String> {
        val m = HashMap<String, String>()
        try {
            val js = app.assets.open("voice/index.json").bufferedReader().use { it.readText() }
            val o = JSONObject(js)
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                m[k] = o.getString(k)
            }
        } catch (e: Exception) { }
        return m
    }

    fun hasBuiltInVoice(): Boolean = clips.isNotEmpty()

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            if (clips.isEmpty()) State.voiceName = "Ovoz dvigateli topilmadi"
            return
        }
        ready = true
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { fireNext() }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { fireNext() }
        })
        applyLanguage()
    }

    private fun fireNext() {
        h.post {
            val r = ttsNext
            ttsNext = null
            r?.run()
        }
    }

    fun applyLanguage() {
        if (clips.isNotEmpty()) State.voiceName = "O'zbek ovozi (ilova ichida)"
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
        if (clips.isEmpty()) {
            State.voiceName = when (mode) {
                MODE_TR -> "Turk ovozi (o'zbekcha o'qiydi)"
                MODE_RU -> "Rus ovozi (o'zbekcha o'qiydi)"
                else -> if (ok(uz)) "O'zbek ovozi" else "O'zbek (telefonda yo'q bo'lishi mumkin)"
            }
        }
    }

    private fun speakingDone() {
        State.speaking = false
        State.speakEndAt = System.currentTimeMillis()
    }

    fun announce(texts: List<String>, chime: Boolean, pauseMs: Long = 450L) {
        if (prefs.volume <= 0) return
        stop()
        State.speaking = true
        State.speakStartAt = System.currentTimeMillis()
        val my = ++gen
        setVolume()
        val delay = if (chime) Chime.play() else 0L
        h.postDelayed({ playAt(texts, 0, pauseMs, my) }, delay)
    }

    /** Yangi yil: avval bayram kuyi (assets/sound/ny.ogg), keyin tabrik so'zlari */
    @Suppress("DEPRECATION")
    fun celebrate(texts: List<String>) {
        if (prefs.volume <= 0) return
        stop()
        State.speaking = true
        State.speakStartAt = System.currentTimeMillis()
        val my = ++gen
        setVolume()
        try {
            val mp = MediaPlayer()
            val afd = app.assets.openFd("sound/ny.ogg")
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
            mp.setAudioStreamType(AudioManager.STREAM_MUSIC)
            mp.setOnCompletionListener { m ->
                m.release()
                if (player === m) player = null
                if (my == gen) h.postDelayed({ playAt(texts, 0, 450L, my) }, 300L)
            }
            mp.setOnErrorListener { m, _, _ ->
                m.release()
                if (player === m) player = null
                if (my == gen) playAt(texts, 0, 450L, my)
                true
            }
            mp.prepare()
            player = mp
            mp.start()
        } catch (e: Exception) {
            playAt(texts, 0, 450L, my)
        }
    }

    /** Ovozli xabar faylini ijro etish (Telegram'dan kelgan) */
    fun playFile(f: java.io.File, onEnd0: (Boolean) -> Unit) {
        stop()
        State.speaking = true
        State.speakStartAt = System.currentTimeMillis()
        val onEnd: (Boolean) -> Unit = { ok ->
            speakingDone()
            onEnd0(ok)
        }
        val my = ++gen
        setVolume()
        val delay = Chime.play()
        h.postDelayed({
            if (my != gen) return@postDelayed
            var ok = false
            try {
                val mp = MediaPlayer()
                @Suppress("DEPRECATION")
                mp.setAudioStreamType(AudioManager.STREAM_MUSIC)
                mp.setDataSource(f.absolutePath)
                mp.setOnCompletionListener { m ->
                    m.release()
                    if (player === m) player = null
                    onEnd(true)
                }
                mp.setOnErrorListener { m, _, _ ->
                    m.release()
                    if (player === m) player = null
                    onEnd(false)
                    true
                }
                mp.prepare()
                player = mp
                mp.start()
                ok = true
            } catch (e: Exception) { }
            if (!ok) {
                // Eski Android: Ogg Opus'ni o'zimiz dekodlaymiz
                Thread {
                    val r = OpusPlayer.playBlocking(f)
                    h.post { onEnd(r) }
                }.start()
            }
        }, delay)
    }

    /** Aytilayotgan gapni to'xtatish */
    fun silence() = stop()

    private fun stop() {
        OpusPlayer.stop()
        if (State.speaking) speakingDone()
        gen++
        ttsNext = null
        try { player?.release() } catch (e: Exception) { }
        player = null
        try { tts?.stop() } catch (e: Exception) { }
    }

    private fun playAt(texts: List<String>, i: Int, pauseMs: Long, my: Int) {
        if (my != gen) return
        if (i >= texts.size) {
            speakingDone()
            return
        }
        val next = Runnable { h.postDelayed({ playAt(texts, i + 1, pauseMs, my) }, pauseMs) }
        val file = clips[key(texts[i])]
        if (file != null && playClip(file, next, my)) return
        // Faqat bitta ovoz bo'lishi uchun: ilova ichida yozuvlar bo'lsa, telefon ovoziga o'tmaymiz
        if (clips.isNotEmpty()) {
            next.run()
            return
        }
        speakTts(texts[i], next)
    }

    @Suppress("DEPRECATION")
    private fun playClip(file: String, next: Runnable, my: Int): Boolean {
        return try {
            val mp = MediaPlayer()
            val afd = app.assets.openFd("voice/$file")
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
            mp.setAudioStreamType(AudioManager.STREAM_MUSIC)
            mp.setOnCompletionListener { m ->
                m.release()
                if (player === m) player = null
                if (my == gen) next.run()
            }
            mp.setOnErrorListener { m, _, _ ->
                m.release()
                if (player === m) player = null
                if (my == gen) next.run()
                true
            }
            mp.prepare()
            player = mp
            mp.start()
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun speakTts(text: String, next: Runnable) {
        val t = tts
        if (t == null || !ready) {
            next.run()
            return
        }
        ttsNext = next
        val params = Bundle()
        params.putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
        t.speak(convert(text), TextToSpeech.QUEUE_FLUSH, params, "u" + System.nanoTime())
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

    fun shutdown() {
        stop()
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

        /** Gapni yozuv nomiga moslash: kichik harf, faqat harf/raqam/apostrof */
        fun key(s0: String): String {
            val s = norm(s0)
            val sb = StringBuilder()
            var space = false
            for (c in s) {
                if (c.isLetterOrDigit() || c == '\'' || c == '-') {
                    if (space && sb.isNotEmpty()) sb.append(' ')
                    sb.append(c)
                    space = false
                } else {
                    space = true
                }
            }
            return sb.toString()
        }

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
