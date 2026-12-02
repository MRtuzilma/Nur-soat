package uz.nursoat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.graphics.YuvImage
import android.hardware.Camera
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import android.view.WindowManager
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs

/**
 * Kamera: surat, qisqa video va harakat sezgich.
 * Hammasi alohida oqimda ishlaydi, asosiy ekranni sekinlashtirmaydi.
 */
@Suppress("DEPRECATION")
class Cam(ctx: Context) {
    private val app = ctx.applicationContext
    private val prefs = Prefs(app)
    private val thread = HandlerThread("nursoat-cam").apply { start() }
    private val h = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())

    private var cam: Camera? = null
    private var texture: SurfaceTexture? = null
    private var monitoring = false
    private var busy = false
    private var pw = 0
    private var ph = 0
    private var prevGrid: IntArray? = null
    private var lastMotion = 0L
    private var monitorStart = 0L
    private var lastCheck = 0L

    /** Harakat sezilganda chaqiriladi (JPEG surat bilan) */
    var onMotion: ((ByteArray) -> Unit)? = null

    fun hasPermission(): Boolean = Build.VERSION.SDK_INT < 23 ||
        app.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun pickId(): Int {
        val want = if (prefs.camFront) Camera.CameraInfo.CAMERA_FACING_FRONT else Camera.CameraInfo.CAMERA_FACING_BACK
        val n = Camera.getNumberOfCameras()
        var any = -1
        val info = Camera.CameraInfo()
        for (i in 0 until n) {
            Camera.getCameraInfo(i, info)
            if (info.facing == want) return i
            if (any < 0) any = i
        }
        return any
    }

    /** Suratni to'g'ri burish uchun burchak */
    private fun angle(id: Int): Int {
        return try {
            val info = Camera.CameraInfo()
            Camera.getCameraInfo(id, info)
            val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val disp = when (wm.defaultDisplay.rotation) {
                Surface.ROTATION_90 -> 90
                Surface.ROTATION_180 -> 180
                Surface.ROTATION_270 -> 270
                else -> 0
            }
            if (info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) (info.orientation + disp) % 360
            else (info.orientation - disp + 360) % 360
        } catch (e: Exception) {
            0
        }
    }

    private var camId = 0

    private fun open(): Camera {
        if (!hasPermission()) throw SecurityException("Kamera ruxsati berilmagan")
        val id = pickId()
        if (id < 0) throw IllegalStateException("Kamera topilmadi")
        camId = id
        return Camera.open(id)
    }

    private fun closest(list: List<Camera.Size>?, w: Int, hgt: Int): Camera.Size? {
        if (list == null || list.isEmpty()) return null
        return list.minByOrNull { abs(it.width - w) + abs(it.height - hgt) }
    }

    private fun rotateJpeg(jpg: ByteArray, deg: Int, maxSide: Int): ByteArray {
        return try {
            var bmp = BitmapFactory.decodeByteArray(jpg, 0, jpg.size) ?: return jpg
            val m = Matrix()
            if (deg != 0) m.postRotate(deg.toFloat())
            val big = maxOf(bmp.width, bmp.height)
            if (big > maxSide) {
                val k = maxSide.toFloat() / big
                m.postScale(k, k)
            }
            if (!m.isIdentity) {
                val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                if (r !== bmp) bmp.recycle()
                bmp = r
            }
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
            bmp.recycle()
            out.toByteArray()
        } catch (e: Throwable) {
            jpg
        }
    }

    private fun updateActive() {
        State.camActive = monitoring || busy
    }

    // ---------------- Harakat sezgich ----------------

    fun setMonitoring(on: Boolean) {
        h.post { if (on) startMon() else stopMon() }
    }

    private fun startMon() {
        if (monitoring || busy) return
        try {
            val c = open()
            val p = c.parameters
            val s = closest(p.supportedPreviewSizes, 640, 480)
            if (s != null) p.setPreviewSize(s.width, s.height)
            val modes = p.supportedFocusModes
            if (modes != null && modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO)) {
                p.focusMode = Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO
            }
            c.parameters = p
            val ps = c.parameters.previewSize
            pw = ps.width
            ph = ps.height
            val st = SurfaceTexture(11)
            texture = st
            c.setPreviewTexture(st)
            val size = pw * ph * 3 / 2
            c.addCallbackBuffer(ByteArray(size))
            c.addCallbackBuffer(ByteArray(size))
            c.setPreviewCallbackWithBuffer { data, cc ->
                try { onFrame(data) } catch (e: Exception) { }
                cc.addCallbackBuffer(data)
            }
            c.startPreview()
            cam = c
            monitoring = true
            monitorStart = System.currentTimeMillis()
            prevGrid = null
            State.camError = ""
        } catch (e: Exception) {
            State.camError = e.message ?: "Kamera ochilmadi"
            releaseCam()
        }
        updateActive()
    }

    private fun stopMon() {
        if (!monitoring) return
        monitoring = false
        releaseCam()
        updateActive()
    }

    private fun releaseCam() {
        try {
            cam?.setPreviewCallbackWithBuffer(null)
            cam?.stopPreview()
        } catch (e: Exception) { }
        try { cam?.release() } catch (e: Exception) { }
        cam = null
        try { texture?.release() } catch (e: Exception) { }
        texture = null
    }

    private fun onFrame(d: ByteArray) {
        val now = System.currentTimeMillis()
        if (now - lastCheck < 500) return
        lastCheck = now
        if (pw <= 0 || ph <= 0 || d.size < pw * ph) return
        // 16x12 katakdagi o'rtacha yorug'lik
        val gw = 16
        val gh = 12
        val grid = IntArray(gw * gh)
        val cw = pw / gw
        val chh = ph / gh
        for (gy in 0 until gh) {
            for (gx in 0 until gw) {
                var sum = 0
                var cnt = 0
                var y = gy * chh + 2
                while (y < (gy + 1) * chh) {
                    var x = gx * cw + 2
                    val row = y * pw
                    while (x < (gx + 1) * cw) {
                        sum += d[row + x].toInt() and 0xFF
                        cnt++
                        x += 6
                    }
                    y += 6
                }
                grid[gy * gw + gx] = if (cnt > 0) sum / cnt else 0
            }
        }
        val prev = prevGrid
        prevGrid = grid
        if (prev == null || now - monitorStart < 6000 || now - lastMotion < 60000) return
        if (State.cardUntil > now || State.eventUntil > now || State.bedtimeUntil > now) return
        var changed = 0
        for (i in grid.indices) if (abs(grid[i] - prev[i]) > 22) changed++
        val total = gw * gh
        val need = when (prefs.motionSens) {
            0 -> 24
            2 -> 5
            else -> 12
        }
        // Butun kadr o'zgarsa — bu chiroq yoqilgani/o'chgani, harakat emas
        if (changed >= need && changed < total * 0.75) {
            lastMotion = now
            val copy = d.copyOf()
            val out = ByteArrayOutputStream()
            YuvImage(copy, ImageFormat.NV21, pw, ph, null).compressToJpeg(Rect(0, 0, pw, ph), 88, out)
            val jpg = rotateJpeg(out.toByteArray(), angle(camId), 1280)
            main.post { onMotion?.invoke(jpg) }
        }
    }

    // ---------------- Surat ----------------

    fun takePhoto(cb: (ByteArray?, String) -> Unit) {
        h.post {
            if (busy) {
                cb(null, "Kamera band, birozdan keyin urinib ko'ring")
                return@post
            }
            val wasMon = monitoring
            stopMon()
            busy = true
            updateActive()
            var c: Camera? = null
            try {
                c = open()
                val p = c.parameters
                val sizes = p.supportedPictureSizes
                val pic = sizes?.filter { it.width <= 1920 }?.maxByOrNull { it.width * it.height } ?: sizes?.firstOrNull()
                if (pic != null) p.setPictureSize(pic.width, pic.height)
                val pre = closest(p.supportedPreviewSizes, 1280, 720)
                if (pre != null) p.setPreviewSize(pre.width, pre.height)
                val modes = p.supportedFocusModes
                if (modes != null && modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                    p.focusMode = Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE
                }
                p.jpegQuality = 90
                c.parameters = p
                val st = SurfaceTexture(12)
                c.setPreviewTexture(st)
                c.startPreview()
                Thread.sleep(1500) // yorug'lik moslashishi uchun
                val deg = angle(camId)
                val cc = c
                cc.takePicture(null, null) { data, _ ->
                    try { cc.stopPreview() } catch (e: Exception) { }
                    try { cc.release() } catch (e: Exception) { }
                    try { st.release() } catch (e: Exception) { }
                    busy = false
                    updateActive()
                    cb(if (data != null) rotateJpeg(data, deg, 1920) else null, if (data == null) "Surat olinmadi" else "")
                    if (wasMon) startMon()
                }
            } catch (e: Exception) {
                try { c?.release() } catch (x: Exception) { }
                busy = false
                updateActive()
                cb(null, e.message ?: "Kamera ishlamadi")
                if (wasMon) startMon()
            }
        }
    }

    // ---------------- Video ----------------

    private fun attempt(f: File, seconds: Int, withAudio: Boolean): String {
        var c: Camera? = null
        var rec: MediaRecorder? = null
        var st: SurfaceTexture? = null
        var err = ""
        try {
            f.delete()
            c = open()
            val p = c.parameters
            val vs = closest(p.supportedVideoSizes ?: p.supportedPreviewSizes, 640, 480)
            val pre = closest(p.supportedPreviewSizes, 640, 480)
            if (pre != null) p.setPreviewSize(pre.width, pre.height)
            c.parameters = p
            st = SurfaceTexture(13)
            c.setPreviewTexture(st)
            c.startPreview()
            c.unlock()
            val r = MediaRecorder()
            rec = r
            r.setCamera(c)
            val audio = withAudio && (Build.VERSION.SDK_INT < 23 ||
                app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            if (audio) r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setVideoSource(MediaRecorder.VideoSource.CAMERA)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            if (audio) {
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioSamplingRate(44100)
                r.setAudioEncodingBitRate(64000)
            }
            r.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            if (vs != null) r.setVideoSize(vs.width, vs.height)
            r.setVideoEncodingBitRate(1_500_000)
            r.setOrientationHint(angle(camId))
            r.setOutputFile(f.absolutePath)
            r.setPreviewDisplay(Surface(st))
            r.prepare()
            r.start()
            Thread.sleep(seconds * 1000L)
            r.stop()
        } catch (e: Exception) {
            err = e.message ?: "Video yozilmadi"
        }
        try { rec?.release() } catch (e: Exception) { }
        try { c?.lock() } catch (e: Exception) { }
        try { c?.stopPreview() } catch (e: Exception) { }
        try { c?.release() } catch (e: Exception) { }
        try { st?.release() } catch (e: Exception) { }
        return if (err.isEmpty() && f.exists() && f.length() > 1000) "" else (if (err.isEmpty()) "Video yozilmadi" else err)
    }

    fun recordVideo(seconds: Int, withAudio: Boolean, cb: (File?, String) -> Unit) {
        h.post {
            if (busy) {
                cb(null, "Kamera band, birozdan keyin urinib ko'ring")
                return@post
            }
            val wasMon = monitoring
            stopMon()
            busy = true
            updateActive()
            val f = File(app.cacheDir, "uy_video.mp4")
            var err = attempt(f, seconds, withAudio)
            if (err.isNotEmpty() && withAudio) {
                // Mikrofon band bo'lsa — ovozsiz qayta urinish
                err = attempt(f, seconds, false)
            }
            busy = false
            updateActive()
            if (err.isEmpty() && f.exists() && f.length() > 1000) cb(f, "") else cb(null, if (err.isEmpty()) "Video yozilmadi" else err)
            if (wasMon) startMon()
        }
    }

    fun shutdown() {
        h.post {
            monitoring = false
            releaseCam()
            updateActive()
            thread.quitSafely()
        }
    }
}
