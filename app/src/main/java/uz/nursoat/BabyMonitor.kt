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
    private val rate = 16000

    fun hasPermission(): Boolean = Build.VERSION.SDK_INT < 23 ||
        app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun setOn(on: Boolean) {
        if (on) start() else stop()
    }

    /** Kamera video yozayotganda mikrofonni bo'shatish */
    fun pause() { MicHub.paused = true }
    fun resume() { MicHub.paused = false }

    private var lastAlert = 0L
    private var loudMs = 0L
    private var clip: ShortArray? = null
    private var clipGot = 0
    private val listener: (ShortArray, Int) -> Unit = { f, n -> onFrame(f, n) }

    private fun start() {
        if (running) return
        if (!hasPermission()) {
            State.babyStatus = "Mikrofon ruxsati berilmagan"
            return
        }
        running = true
        loudMs = 0
        clip = null
        MicHub.add(listener)
        State.babyStatus = "tinglayapti"
    }

    fun stop() {
        if (running) MicHub.remove(listener)
        running = false
        State.babyStatus = "o'chiq"
    }

    private fun onFrame(frame: ShortArray, n: Int) {
        if (!running) return
        State.babyStatus = MicHub.status
        // 10 soniyalik yozuv davom etmoqda
        val c = clip
        if (c != null) {
            val k = minOf(n, c.size - clipGot)
            System.arraycopy(frame, 0, c, clipGot, k)
            clipGot += k
            if (clipGot >= c.size) {
                clip = null
                val got = clipGot
                Thread {
                    val f = File(app.cacheDir, "chaqaloq.m4a")
                    val ok = got > rate && encodeM4a(c, got, f)
                    main.post { onAlert(if (ok) f else null) }
                }.start()
            }
            return
        }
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
            clip = ShortArray(rate * 10)
            clipGot = 0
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
