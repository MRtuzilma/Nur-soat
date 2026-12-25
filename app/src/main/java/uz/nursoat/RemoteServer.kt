package uz.nursoat

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.Collections
import kotlin.math.min

/**
 * Shu Wi-Fi'dagi boshqa telefon brauzeridan sozlash uchun kichik veb-server.
 * Manzil: http://<telefon IP>:8080  (PIN bilan himoyalangan)
 */
class RemoteServer(ctx: Context, private val onAction: (String) -> Unit) {
    private val app = ctx.applicationContext
    private val prefs = Prefs(app)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var running = false
    @Volatile private var server: ServerSocket? = null
    // Umumiy (barcha ulanishlar uchun) noto'g'ri PIN hisoblagichi va qulf
    private val failLock = Any()
    private var fails = 0
    private var lockedUntil = 0L
    private val slots = java.util.concurrent.Semaphore(6)

    fun start() {
        if (running) return
        running = true
        Thread { loop() }.start()
    }

    fun stop() {
        running = false
        State.remoteStatus = "o'chirilgan"
        try { server?.close() } catch (e: Exception) { }
        server = null
    }

    private fun loop() {
        while (running) {
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress(PORT))
                server = ss
                State.remoteStatus = "ishlayapti"
                while (running) {
                    val s = ss.accept()
                    // Bir vaqtda ko'pi bilan 6 ta so'rov — ko'p parallel urinishlarning oldi olinadi
                    if (!slots.tryAcquire()) {
                        try { s.close() } catch (e: Exception) { }
                        continue
                    }
                    Thread {
                        try { handle(s) } finally { slots.release() }
                    }.start()
                }
            } catch (e: Exception) {
                if (running) State.remoteStatus = "xato: " + (e.message ?: e.javaClass.simpleName)
                try { server?.close() } catch (x: Exception) { }
                server = null
                if (running) try { Thread.sleep(5000) } catch (x: Exception) { }
            }
        }
    }

    private fun readLine(inp: InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val c = inp.read()
            if (c < 0) return if (buf.size() == 0) null else buf.toString("UTF-8")
            if (c == '\n'.code) break
            if (c != '\r'.code) buf.write(c)
            if (buf.size() > 8192) break
        }
        return buf.toString("UTF-8")
    }

    private fun query(q: String): Map<String, String> {
        val m = HashMap<String, String>()
        if (q.isEmpty()) return m
        for (part in q.split("&")) {
            val i = part.indexOf('=')
            if (i <= 0) continue
            try {
                m[URLDecoder.decode(part.substring(0, i), "UTF-8")] = URLDecoder.decode(part.substring(i + 1), "UTF-8")
            } catch (e: Exception) { }
        }
        return m
    }

    private fun send(out: OutputStream, code: Int, type: String, body: ByteArray) {
        val status = when (code) {
            200 -> "OK"
            403 -> "Forbidden"
            404 -> "Not Found"
            else -> "Error"
        }
        val head = "HTTP/1.1 " + code + " " + status + "\r\n" +
            "Content-Type: " + type + "; charset=utf-8\r\n" +
            "Content-Length: " + body.size + "\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.UTF_8))
        out.write(body)
        out.flush()
    }

    private fun json(out: OutputStream, code: Int, o: JSONObject) =
        send(out, code, "application/json", o.toString().toByteArray(Charsets.UTF_8))

    private fun handle(sock: Socket) {
        try {
            sock.soTimeout = 15000
            val inp = sock.getInputStream()
            val req = readLine(inp) ?: return
            var len = 0
            while (true) {
                val l = readLine(inp) ?: break
                if (l.isEmpty()) break
                val i = l.indexOf(':')
                if (i > 0 && l.substring(0, i).trim().equals("Content-Length", true)) {
                    len = l.substring(i + 1).trim().toIntOrNull() ?: 0
                }
            }
            var body = ""
            if (len > 0) {
                val b = ByteArray(min(len, 65536))
                var r = 0
                while (r < b.size) {
                    val n = inp.read(b, r, b.size - r)
                    if (n < 0) break
                    r += n
                }
                body = String(b, 0, r, Charsets.UTF_8)
            }
            val parts = req.split(" ")
            val target = if (parts.size > 1) parts[1] else "/"
            val path = target.substringBefore('?')
            val q = query(target.substringAfter('?', ""))
            val out = sock.getOutputStream()

            if (path == "/ping") {
                send(out, 200, "text/plain", "ok".toByteArray())
                return
            }
            if (path == "/" || path == "/index.html") {
                val html = app.assets.open("remote.html").use { it.readBytes() }
                send(out, 200, "text/html", html)
                return
            }
            if (!path.startsWith("/api/")) {
                send(out, 404, "text/plain", "404".toByteArray())
                return
            }
            val now = System.currentTimeMillis()
            synchronized(failLock) {
                if (now < lockedUntil) {
                    json(out, 403, JSONObject().put("error", "locked").put("minutes", (lockedUntil - now) / 60000 + 1))
                    return
                }
            }
            if (q["pin"] != prefs.pin) {
                synchronized(failLock) {
                    fails++
                    if (fails >= 5) {
                        lockedUntil = now + 15 * 60 * 1000L
                        fails = 0
                    }
                }
                Thread.sleep(1500)
                json(out, 403, JSONObject().put("error", "pin"))
                return
            }
            synchronized(failLock) { fails = 0 }
            when (path) {
                "/api/get" -> json(out, 200, current())
                "/api/set" -> {
                    applyJson(JSONObject(if (body.isEmpty()) "{}" else body))
                    State.prefsVersion++
                    main.post { onAction("reload") }
                    json(out, 200, current())
                }
                "/api/city" -> {
                    val name = JSONObject(if (body.isEmpty()) "{}" else body).optString("name", "").trim()
                    val r = if (name.isEmpty()) null else try { Weather.geocode(name) } catch (e: Exception) { null }
                    if (r == null) {
                        json(out, 200, JSONObject().put("ok", false))
                    } else {
                        prefs.cityName = name.replaceFirstChar { it.uppercaseChar() }
                        prefs.lat = r.second.toFloat()
                        prefs.lon = r.third.toFloat()
                        prefs.useGps = false
                        State.prefsVersion++
                        main.post { onAction("reload") }
                        json(out, 200, JSONObject().put("ok", true).put("found", r.first))
                    }
                }
                "/api/do" -> {
                    val a = JSONObject(if (body.isEmpty()) "{}" else body).optString("a", "")
                    main.post { onAction(a) }
                    json(out, 200, JSONObject().put("ok", true))
                }
                else -> send(out, 404, "text/plain", "404".toByteArray())
            }
        } catch (e: Exception) {
        } finally {
            try { sock.close() } catch (e: Exception) { }
        }
    }

    private fun current(): JSONObject {
        val o = JSONObject()
        o.put("color", prefs.colorIndex)
        o.put("secs", prefs.showSeconds)
        o.put("h24", prefs.use24)
        o.put("shift", prefs.shiftOn)
        o.put("dayB", prefs.dayBright)
        o.put("nightB", prefs.nightBright)
        o.put("sun", prefs.sunMode)
        o.put("nS", prefs.nightStart)
        o.put("nE", prefs.nightEnd)
        o.put("chime", prefs.hourlyChime)
        o.put("quiet", prefs.quietOn)
        o.put("qS", prefs.quietStart)
        o.put("qBed", prefs.quietFromBed)
        o.put("qE", prefs.quietEnd)
        o.put("wVoice", prefs.weatherVoice)
        o.put("vol", prefs.volume)
        o.put("voice", prefs.voice)
        o.put("card", prefs.cardEvery)
        o.put("city", prefs.cityName)
        o.put("gps", prefs.useGps)
        val beds = JSONArray()
        for (b in prefs.bedtimes) beds.put(b)
        o.put("bed", beds)
        o.put("wakeOn", prefs.wakeOn)
        o.put("wakeT", prefs.wakeTime)
        o.put("prayOn", prefs.prayerOn)
        o.put("prayVoice", prefs.prayerVoice)
        o.put("prayQuiet", prefs.prayerInQuiet)
        o.put("tmrOn", prefs.tomorrowOn)
        o.put("tmrT", prefs.tomorrowTime)
        o.put("chgOn", prefs.chargerOn)
        o.put("chgQuiet", prefs.chargerInQuiet)
        o.put("prayOnline", prefs.prayerOnline)
        o.put("prayRegion", prefs.prayerRegion)
        val regs = JSONArray()
        for (r in Prayer.REGIONS) regs.put(JSONArray().put(r).put(Prayer.display(r)))
        o.put("regions", regs)
        val pt = State.prayer
        if (pt != null) o.put("prayer", Prayer.summary(pt) + "  (" + State.prayerSrc + ")")
        o.put("tgHas", prefs.tgToken.isNotEmpty())
        o.put("tgStatus", State.tgStatus)
        o.put("tgOwner", prefs.tgOwner != 0L)
        o.put("camFront", prefs.camFront)
        o.put("motionOn", prefs.motionOn)
        o.put("motionSens", prefs.motionSens)
        o.put("camError", State.camError)
        o.put("battLock", prefs.battLockOn)
        o.put("battAt", prefs.battLockAt)
        o.put("heatOn", prefs.heatOn)
        o.put("prayTg", prefs.prayerTg)
        o.put("holOn", prefs.holidaysOn)
        o.put("ramMode", prefs.ramadanMode)
        o.put("hijriShow", prefs.hijriShow)
        o.put("hijriAdj", prefs.hijriAdj)
        o.put("usdOn", prefs.usdOn)
        o.put("locked", prefs.screenLock)
        val ka = JSONArray()
        for (k in prefs.kids) ka.put(JSONObject().put("name", k.name).put("week", k.week).put("total", k.total))
        o.put("kids", ka)
        o.put("albumCnt", Album.count(app))
        o.put("slideOn", prefs.slideOn)
        o.put("slideFrom", prefs.slideFrom)
        o.put("slideTo", prefs.slideTo)
        o.put("slideSec", prefs.slideSec)
        o.put("slideWe", prefs.slideWeekend)
        o.put("fxOn", prefs.fxOn)
        o.put("decorOn", prefs.decorOn)
        o.put("clockStyle", prefs.clockStyle)
        o.put("scenePin", prefs.scenePin)
        o.put("duaOn", prefs.duaOn)
        o.put("duaVoice", prefs.duaVoice)
        o.put("duaCall", prefs.duaCall)
        o.put("bgPhoto", prefs.bgPhoto)
        o.put("holyOn", prefs.holyOn)
        o.put("tv", if (Tv.paired) "📺 " + Tv.tvName + " · " + Tv.status else "Televizor ulanmagan")
        o.put("tempValid", State.tempValid)
        o.put("tDim", prefs.dimTemp)
        o.put("tBlock", prefs.blockTemp)
        o.put("tResume", prefs.resumeTemp)
        // Ma'lumot uchun
        o.put("temp", State.batteryTemp.toDouble())
        o.put("heat", State.heat)
        o.put("voiceName", State.voiceName)
        val w = State.weather
        if (w != null) {
            o.put("weather", Weather.emoji(w.code, w.isDay) + " " + w.temp + "°C, " + Weather.desc(w.code, w.isDay))
        }
        return o
    }

    private fun applyJson(o: JSONObject) {
        if (o.has("color")) prefs.colorIndex = o.getInt("color").coerceIn(0, Util.colors.size - 1)
        if (o.has("secs")) prefs.showSeconds = o.getBoolean("secs")
        if (o.has("h24")) prefs.use24 = o.getBoolean("h24")
        if (o.has("shift")) prefs.shiftOn = o.getBoolean("shift")
        if (o.has("dayB")) prefs.dayBright = o.getInt("dayB").coerceIn(1, 100)
        if (o.has("nightB")) prefs.nightBright = o.getInt("nightB").coerceIn(1, 100)
        if (o.has("sun")) prefs.sunMode = o.getBoolean("sun")
        if (o.has("nS")) prefs.nightStart = o.getInt("nS").coerceIn(0, 1439)
        if (o.has("nE")) prefs.nightEnd = o.getInt("nE").coerceIn(0, 1439)
        if (o.has("chime")) prefs.hourlyChime = o.getBoolean("chime")
        if (o.has("quiet")) prefs.quietOn = o.getBoolean("quiet")
        if (o.has("qBed")) prefs.quietFromBed = o.getBoolean("qBed")
        if (o.has("qS")) prefs.quietStart = o.getInt("qS").coerceIn(0, 1439)
        if (o.has("qE")) prefs.quietEnd = o.getInt("qE").coerceIn(0, 1439)
        if (o.has("wVoice")) prefs.weatherVoice = o.getBoolean("wVoice")
        if (o.has("vol")) prefs.volume = o.getInt("vol").coerceIn(0, 100)
        if (o.has("voice")) prefs.voice = o.getString("voice")
        if (o.has("card")) prefs.cardEvery = o.getInt("card")
        if (o.has("bed")) {
            val a = o.getJSONArray("bed")
            val list = ArrayList<Int>()
            for (i in 0 until a.length()) list.add(a.getInt(i).coerceIn(0, 1439))
            prefs.bedtimes = list
        }
        if (o.has("wakeOn")) prefs.wakeOn = o.getBoolean("wakeOn")
        if (o.has("wakeT")) prefs.wakeTime = o.getInt("wakeT").coerceIn(0, 1439)
        if (o.has("prayOn")) prefs.prayerOn = o.getBoolean("prayOn")
        if (o.has("prayOnline")) prefs.prayerOnline = o.getBoolean("prayOnline")
        if (o.has("prayRegion") && Prayer.REGIONS.contains(o.getString("prayRegion"))) prefs.prayerRegion = o.getString("prayRegion")
        if (o.has("prayVoice")) prefs.prayerVoice = o.getBoolean("prayVoice")
        if (o.has("prayQuiet")) prefs.prayerInQuiet = o.getBoolean("prayQuiet")
        if (o.has("tmrOn")) prefs.tomorrowOn = o.getBoolean("tmrOn")
        if (o.has("tmrT")) prefs.tomorrowTime = o.getInt("tmrT").coerceIn(0, 1439)
        if (o.has("chgOn")) prefs.chargerOn = o.getBoolean("chgOn")
        if (o.has("chgQuiet")) prefs.chargerInQuiet = o.getBoolean("chgQuiet")
        if (o.has("camFront")) prefs.camFront = o.getBoolean("camFront")
        if (o.has("motionOn")) prefs.motionOn = o.getBoolean("motionOn")
        if (o.has("motionSens")) prefs.motionSens = o.getInt("motionSens").coerceIn(0, 2)
        if (o.has("battLock")) prefs.battLockOn = o.getBoolean("battLock")
        if (o.has("battAt")) prefs.battLockAt = o.getInt("battAt").coerceIn(5, 50)
        if (o.has("heatOn")) prefs.heatOn = o.getBoolean("heatOn")
        if (o.has("prayTg")) prefs.prayerTg = o.getBoolean("prayTg")
        if (o.has("holOn")) prefs.holidaysOn = o.getBoolean("holOn")
        if (o.has("ramMode")) prefs.ramadanMode = o.getInt("ramMode").coerceIn(0, 2)
        if (o.has("hijriShow")) prefs.hijriShow = o.getBoolean("hijriShow")
        if (o.has("hijriAdj")) prefs.hijriAdj = o.getInt("hijriAdj").coerceIn(-2, 2)
        if (o.has("usdOn")) prefs.usdOn = o.getBoolean("usdOn")
        if (o.has("slideOn")) prefs.slideOn = o.getBoolean("slideOn")
        if (o.has("slideFrom")) prefs.slideFrom = o.getInt("slideFrom").coerceIn(0, 1439)
        if (o.has("slideTo")) prefs.slideTo = o.getInt("slideTo").coerceIn(0, 1439)
        if (o.has("slideSec")) prefs.slideSec = o.getInt("slideSec").coerceIn(5, 300)
        if (o.has("slideWe")) prefs.slideWeekend = o.getBoolean("slideWe")
        if (o.has("fxOn")) prefs.fxOn = o.getBoolean("fxOn")
        if (o.has("decorOn")) prefs.decorOn = o.getBoolean("decorOn")
        if (o.has("duaOn")) prefs.duaOn = o.getBoolean("duaOn")
        if (o.has("duaVoice")) prefs.duaVoice = o.getBoolean("duaVoice")
        if (o.has("duaCall")) prefs.duaCall = o.getBoolean("duaCall")
        if (o.has("scenePin")) prefs.scenePin = o.getString("scenePin")
        if (o.has("clockStyle")) prefs.clockStyle = o.getInt("clockStyle").coerceIn(0, 1)
        if (o.has("bgPhoto")) {
            prefs.bgPhoto = o.getBoolean("bgPhoto") && java.io.File(app.filesDir, "fon.jpg").exists()
            State.bgVersion++
        }
        if (o.has("holyOn")) prefs.holyOn = o.getBoolean("holyOn")
        if (o.has("tDim")) prefs.dimTemp = o.getInt("tDim").coerceIn(30, 60)
        if (o.has("tBlock")) prefs.blockTemp = o.getInt("tBlock").coerceIn(30, 60)
        if (o.has("tResume")) prefs.resumeTemp = o.getInt("tResume").coerceIn(25, 55)
    }

    companion object {
        const val PORT = 8080

        /** Telefonning Wi-Fi tarmog'idagi manzili (masalan 192.168.1.5) */
        fun localIp(): String? {
            try {
                var other: String? = null
                for (ni in Collections.list(NetworkInterface.getNetworkInterfaces())) {
                    if (!ni.isUp || ni.isLoopback) continue
                    for (a in Collections.list(ni.inetAddresses)) {
                        if (a is Inet4Address && !a.isLoopbackAddress && a.isSiteLocalAddress) {
                            if (ni.name.startsWith("wlan")) return a.hostAddress
                            if (other == null) other = a.hostAddress
                        }
                    }
                }
                return other
            } catch (e: Exception) {
                return null
            }
        }

        /** Server haqiqatan javob beryaptimi — telefonning o'zidan tekshirish */
        fun selfTest(): Boolean = try {
            val c = java.net.URL("http://127.0.0.1:$PORT/ping").openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 3000
            c.readTimeout = 3000
            val ok = c.responseCode == 200
            c.disconnect()
            ok
        } catch (e: Exception) {
            false
        }

        fun address(): String {
            val ip = localIp() ?: return "Wi-Fi ulanmagan"
            return "http://$ip:$PORT"
        }
    }
}
