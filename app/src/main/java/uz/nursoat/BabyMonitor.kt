package uz.nursoat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Chaqaloq monitori: xonada uzoq davom etgan baland ovoz (yig'i) bo'lsa,
 * 10 soniyalik ovoz yozuvi bilan xabar beradi. Soatning o'z ovozi hisobga olinmaydi.
 */
class BabyMonitor(ctx: Context, private val onAlert: (File?) -> Unit) {
    private val app = ctx.applicationContext
    private val prefs = Prefs(app)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var running = false
    @Volatile private var paused = false
    private var thread: Thread? = null
    private val rate = 16000

    fun hasPermission(): Boolean = Build.VERSION.SDK_INT < 23 ||
        app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun setOn(on: Boolean) {
        if (on) start() else stop()
    }

    /** Kamera video yozayotganda mikrofonni bo'shatish */
    fun pause() { paused = true }
    fun resume() { paused = false }

    private fun start() {
        if (running) return
        if (!hasPermission()) {
            State.babyStatus = "Mikrofon ruxsati berilmagan"
            return
        }
        running = true
        val t = Thread { loop() }
        thread = t
        t.start()
    }

    fun stop() {
        running = false
        State.babyStatus = "o'chiq"
    }

    private fun loop() {
        var rec: AudioRecord? = null
        var lastAlert = 0L
        var loudMs = 0L
        try {
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val frame = ShortArray(rate / 10) // 100 ms
            while (running) {
                if (paused) {
                    try { rec?.stop() } catch (e: Exception) { }
                    try { rec?.release() } catch (e: Exception) { }
                    rec = null
                    State.babyStatus = "to'xtatilgan (video yozilmoqda)"
                    Thread.sleep(500)
                    continue
                }
                if (rec == null) {
                    @Suppress("MissingPermission")
                    val r = AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf * 4, rate))
                    if (r.state != AudioRecord.STATE_INITIALIZED) {
                        r.release()
                        State.babyStatus = "Mikrofon band yoki ishlamayapti"
                        Thread.sleep(5000)
                        continue
                    }
                    r.startRecording()
                    rec = r
                    State.babyStatus = "tinglayapti"
                    loudMs = 0
                }
                val r = rec ?: continue
                val n = r.read(frame, 0, frame.size)
                if (n <= 0) continue
                var sum = 0.0
                for (i in 0 until n) sum += frame[i].toDouble() * frame[i]
                val rms = sqrt(sum / n)
                val db = if (rms > 0) 20 * log10(rms / 32768.0) else -100.0
                val now = System.currentTimeMillis()
                // Soatning o'zi gapirayotganda va undan keyin 3 soniya — e'tiborga olinmaydi
                val selfSound = State.speaking || now - State.speakEndAt < 3000
                val threshold = when (prefs.babySens) {
                    0 -> -24.0
                    2 -> -40.0
                    else -> -32.0
                }
                if (!selfSound && db > threshold) loudMs += 100 else loudMs = maxOf(0L, loudMs - 50)
                // 2 soniyadan ortiq baland ovoz — xabar (2 daqiqada ko'pi bilan bir marta)
                if (loudMs >= 2000 && now - lastAlert > 120000L) {
                    lastAlert = now
                    loudMs = 0
                    val pcm = ShortArray(rate * 10)
                    var got = 0
                    while (got < pcm.size && running && !paused) {
                        val k = r.read(pcm, got, minOf(rate / 5, pcm.size - got))
                        if (k <= 0) break
                        got += k
                    }
                    val f = File(app.cacheDir, "chaqaloq.m4a")
                    val ok = got > rate && encodeM4a(pcm, got, f)
                    main.post { onAlert(if (ok) f else null) }
                }
            }
        } catch (e: Throwable) {
            State.babyStatus = "xato: " + (e.message ?: "mikrofon")
        } finally {
            try { rec?.stop() } catch (e: Exception) { }
            try { rec?.release() } catch (e: Exception) { }
            if (!running) State.babyStatus = "o'chiq"
        }
    }

    /** PCM -> AAC (.m4a) — Telegram'da ovozli xabar bo'lib chalinadi */
    private fun encodeM4a(pcm: ShortArray, count: Int, out: File): Boolean {
        var enc: MediaCodec? = null
        var mux: MediaMuxer? = null
        var started = false
        try {
            out.delete()
            val fmt = MediaFormat.createAudioFormat("audio/mp4a-latm", rate, 1)
            fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            fmt.setInteger(MediaFormat.KEY_BIT_RATE, 48000)
            fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            val e = MediaCodec.createEncoderByType("audio/mp4a-latm")
            enc = e
            e.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            e.start()
            val m = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            mux = m
            val bytes = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
            bytes.asShortBuffer().put(pcm, 0, count)
            val arr = bytes.array()
            val total = count * 2
            var pos = 0
            var pts = 0L
            var inputDone = false
            var track = -1
            val info = MediaCodec.BufferInfo()
            var guard = 0
            while (guard++ < 20000) {
                if (!inputDone) {
                    val idx = e.dequeueInputBuffer(10000)
                    if (idx >= 0) {
                        val buf = e.getInputBuffer(idx)!!
                        buf.clear()
                        val nb = minOf(buf.remaining(), total - pos, 8192)
                        if (nb <= 0) {
                            e.queueInputBuffer(idx, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            buf.put(arr, pos, nb)
                            e.queueInputBuffer(idx, 0, nb, pts, 0)
                            pts += (nb / 2) * 1000000L / rate
                            pos += nb
                        }
                    }
                }
                val o = e.dequeueOutputBuffer(info, 10000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = m.addTrack(e.outputFormat)
                    m.start()
                    started = true
                } else if (o >= 0) {
                    val ob = e.getOutputBuffer(o)!!
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && started) {
                        ob.position(info.offset)
                        ob.limit(info.offset + info.size)
                        m.writeSampleData(track, ob, info)
                    }
                    e.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            return started && out.length() > 500
        } catch (t: Throwable) {
            return false
        } finally {
            try { enc?.stop() } catch (t: Throwable) { }
            try { enc?.release() } catch (t: Throwable) { }
            try { if (started) mux?.stop() } catch (t: Throwable) { }
            try { mux?.release() } catch (t: Throwable) { }
        }
    }
}
