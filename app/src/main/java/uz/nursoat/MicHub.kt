package uz.nursoat

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Yagona mikrofon oqimi (16 kHz, mono, 100 ms bo'laklar).
 * Chaqaloq monitori va ovozli yordamchi bir vaqtda shu oqimdan foydalanadi.
 */
object MicHub {
    const val RATE = 16000
    private val listeners = CopyOnWriteArrayList<(ShortArray, Int) -> Unit>()
    @Volatile private var running = false
    /** Kamera ovozli video yozayotganda mikrofon bo'shatiladi */
    @Volatile var paused = false
    @Volatile var status = ""

    @Synchronized
    fun add(l: (ShortArray, Int) -> Unit) {
        if (!listeners.contains(l)) listeners.add(l)
        if (!running) {
            running = true
            Thread { loop() }.start()
        }
    }

    @Synchronized
    fun remove(l: (ShortArray, Int) -> Unit) {
        listeners.remove(l)
        if (listeners.isEmpty()) running = false
    }

    private fun loop() {
        var rec: AudioRecord? = null
        val frame = ShortArray(RATE / 10)
        try {
            val minBuf = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            while (running) {
                if (paused) {
                    try { rec?.stop() } catch (e: Exception) { }
                    try { rec?.release() } catch (e: Exception) { }
                    rec = null
                    status = "to'xtatilgan (video yozilmoqda)"
                    Thread.sleep(300)
                    continue
                }
                if (rec == null) {
                    // Nutqni tanish uchun moslashtirilgan manba, bo'lmasa oddiy mikrofon
                    var r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf * 4, RATE))
                    if (r.state != AudioRecord.STATE_INITIALIZED) {
                        r.release()
                        r = AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf * 4, RATE))
                    }
                    if (r.state != AudioRecord.STATE_INITIALIZED) {
                        r.release()
                        status = "Mikrofon band yoki ishlamayapti"
                        Thread.sleep(5000)
                        continue
                    }
                    r.startRecording()
                    rec = r
                    status = "tinglayapti"
                }
                val r = rec ?: continue
                val n = r.read(frame, 0, frame.size)
                if (n <= 0) {
                    Thread.sleep(50)
                    continue
                }
                for (l in listeners) {
                    try { l(frame, n) } catch (e: Throwable) { }
                }
            }
        } catch (e: Throwable) {
            status = "xato: " + (e.message ?: "mikrofon")
        } finally {
            try { rec?.stop() } catch (e: Exception) { }
            try { rec?.release() } catch (e: Exception) { }
            running = false
            if (listeners.isNotEmpty()) {
                // kutilmagan to'xtash — qayta urinish
                Thread {
                    Thread.sleep(3000)
                    synchronized(this) {
                        if (!running && listeners.isNotEmpty()) {
                            running = true
                            Thread { loop() }.start()
                        }
                    }
                }.start()
            }
        }
    }
}
