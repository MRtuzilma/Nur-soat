package uz.nursoat

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Telegram ovozli xabarlari (Ogg Opus) uchun ijrochi.
 * Android 10 dan eski qurilmalarda MediaPlayer bu formatni ochmaydi, shuning uchun
 * Ogg sahifalarini o'zimiz o'qib, Opus dekoderiga beramiz va AudioTrack orqali chalamiz.
 */
object OpusPlayer {
    @Volatile private var stopFlag = false

    fun stop() {
        stopFlag = true
    }

    /** Ogg faylidan paketlarni ajratib olish */
    private fun packets(data: ByteArray): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        var cur = java.io.ByteArrayOutputStream()
        var pos = 0
        while (pos + 27 <= data.size) {
            if (data[pos] != 'O'.code.toByte() || data[pos + 1] != 'g'.code.toByte() ||
                data[pos + 2] != 'g'.code.toByte() || data[pos + 3] != 'S'.code.toByte()
            ) {
                pos++
                continue
            }
            val nseg = data[pos + 26].toInt() and 0xFF
            val segStart = pos + 27
            var bodyPos = segStart + nseg
            if (bodyPos > data.size) break
            for (i in 0 until nseg) {
                val len = data[segStart + i].toInt() and 0xFF
                if (bodyPos + len > data.size) return out
                cur.write(data, bodyPos, len)
                bodyPos += len
                if (len < 255) {
                    out.add(cur.toByteArray())
                    cur = java.io.ByteArrayOutputStream()
                }
            }
            pos = bodyPos
        }
        return out
    }

    private fun le64(v: Long): ByteBuffer {
        val b = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        b.putLong(v)
        b.flip()
        return b
    }

    /** Ijro etadi (chaqiruvchi oqimni band qiladi). true — muvaffaqiyatli */
    fun playBlocking(f: File): Boolean {
        stopFlag = false
        var codec: MediaCodec? = null
        var track: AudioTrack? = null
        try {
            val pk = packets(f.readBytes())
            if (pk.size < 3) return false
            val head = pk[0]
            if (head.size < 19 || String(head, 0, 8, Charsets.US_ASCII) != "OpusHead") return false
            val channels = (head[9].toInt() and 0xFF).coerceIn(1, 2)
            val preSkip = (head[10].toInt() and 0xFF) or ((head[11].toInt() and 0xFF) shl 8)
            val rate = 48000

            val fmt = MediaFormat.createAudioFormat("audio/opus", rate, channels)
            fmt.setByteBuffer("csd-0", ByteBuffer.wrap(head))
            fmt.setByteBuffer("csd-1", le64(preSkip * 1000000000L / rate))
            fmt.setByteBuffer("csd-2", le64(80000000L))
            val c = MediaCodec.createDecoderByType("audio/opus")
            codec = c
            c.configure(fmt, null, null, 0)
            c.start()

            val chCfg = if (channels == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
            val minBuf = AudioTrack.getMinBufferSize(rate, chCfg, AudioFormat.ENCODING_PCM_16BIT)
            @Suppress("DEPRECATION")
            val t = AudioTrack(AudioManager.STREAM_MUSIC, rate, chCfg, AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf * 4, 32768), AudioTrack.MODE_STREAM)
            track = t
            t.play()

            val info = MediaCodec.BufferInfo()
            var idx = 2 // 0 — OpusHead, 1 — OpusTags
            var pts = 0L
            var inputDone = false
            var outputDone = false
            var pcm = ByteArray(0)
            while (!outputDone && !stopFlag) {
                if (!inputDone) {
                    val inIdx = c.dequeueInputBuffer(10000)
                    if (inIdx >= 0) {
                        val buf = c.getInputBuffer(inIdx)!!
                        buf.clear()
                        if (idx < pk.size) {
                            val p = pk[idx++]
                            buf.put(p)
                            c.queueInputBuffer(inIdx, 0, p.size, pts, 0)
                            pts += 20000
                        } else {
                            c.queueInputBuffer(inIdx, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        }
                    }
                }
                val outIdx = c.dequeueOutputBuffer(info, 10000)
                if (outIdx >= 0) {
                    if (info.size > 0) {
                        val ob = c.getOutputBuffer(outIdx)!!
                        ob.position(info.offset)
                        ob.limit(info.offset + info.size)
                        if (pcm.size < info.size) pcm = ByteArray(info.size)
                        ob.get(pcm, 0, info.size)
                        t.write(pcm, 0, info.size)
                    }
                    c.releaseOutputBuffer(outIdx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
            // Bufer oxirigacha chalinishini kutish
            try { Thread.sleep(400) } catch (e: Exception) { }
            return true
        } catch (e: Throwable) {
            return false
        } finally {
            try { codec?.stop() } catch (e: Throwable) { }
            try { codec?.release() } catch (e: Throwable) { }
            try { track?.stop() } catch (e: Throwable) { }
            try { track?.release() } catch (e: Throwable) { }
        }
    }
}
