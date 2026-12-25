package uz.nursoat

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

// ---------------- Kichik protobuf yozuvchi/o'quvchi ----------------

class PB {
    private val out = ByteArrayOutputStream()

    private fun raw(v: Long) {
        var x = v
        while (true) {
            if ((x and 0x7FL.inv()) == 0L) { out.write(x.toInt()); return }
            out.write(((x and 0x7F) or 0x80).toInt())
            x = x ushr 7
        }
    }

    fun int(field: Int, v: Long): PB { raw((field shl 3).toLong()); raw(v); return this }
    fun bytes(field: Int, b: ByteArray): PB { raw(((field shl 3) or 2).toLong()); raw(b.size.toLong()); out.write(b); return this }
    fun str(field: Int, s: String): PB = bytes(field, s.toByteArray(Charsets.UTF_8))
    fun msg(field: Int, m: PB): PB = bytes(field, m.toBytes())
    fun toBytes(): ByteArray = out.toByteArray()

    companion object {
        /** Maydonlar: raqam -> qiymat (Long yoki ByteArray). Takrorlansa — oxirgisi. */
        fun parse(b: ByteArray): Map<Int, Any> {
            val m = HashMap<Int, Any>()
            var i = 0
            fun rv(): Long {
                var r = 0L
                var s = 0
                while (i < b.size) {
                    val c = b[i++].toInt() and 0xFF
                    r = r or ((c and 0x7F).toLong() shl s)
                    if (c and 0x80 == 0) break
                    s += 7
                }
                return r
            }
            try {
                while (i < b.size) {
                    val key = rv()
                    val f = (key ushr 3).toInt()
                    when ((key and 7).toInt()) {
                        0 -> m[f] = rv()
                        2 -> {
                            val n = rv().toInt()
                            m[f] = b.copyOfRange(i, i + n)
                            i += n
                        }
                        1 -> i += 8
                        5 -> i += 4
                        else -> return m
                    }
                }
            } catch (e: Exception) { }
            return m
        }

        fun writeFrame(o: OutputStream, data: ByteArray) {
            val h = ByteArrayOutputStream()
            var x = data.size.toLong()
            while (true) {
                if ((x and 0x7FL.inv()) == 0L) { h.write(x.toInt()); break }
                h.write(((x and 0x7F) or 0x80).toInt())
                x = x ushr 7
            }
            h.write(data)
            o.write(h.toByteArray())
            o.flush()
        }

        fun readFrame(inp: InputStream): ByteArray {
            var len = 0
            var s = 0
            while (true) {
                val c = inp.read()
                if (c < 0) throw java.io.EOFException()
                len = len or ((c and 0x7F) shl s)
                if (c and 0x80 == 0) break
                s += 7
            }
            val b = ByteArray(len)
            var got = 0
            while (got < len) {
                val k = inp.read(b, got, len - got)
                if (k < 0) throw java.io.EOFException()
                got += k
            }
            return b
        }
    }
}

/**
 * Android TV / Google TV pulti (Android TV Remote v2 protokoli, Wi-Fi orqali).
 * Ulash: televizor ekranida chiqqan 6 belgili kod bir marta kiritiladi.
 */
object Tv {
    const val KEY_UP = 19
    const val KEY_DOWN = 20
    const val KEY_LEFT = 21
    const val KEY_RIGHT = 22
    const val KEY_OK = 23
    const val KEY_HOME = 3
    const val KEY_BACK = 4
    const val KEY_MENU = 82
    const val KEY_POWER = 26
    const val KEY_VOL_UP = 24
    const val KEY_VOL_DOWN = 25
    const val KEY_MUTE = 164
    const val KEY_CH_UP = 166
    const val KEY_CH_DOWN = 167
    const val KEY_TV = 170
    const val KEY_NEXT = 87
    const val KEY_PREV = 88
    const val KEY_PLAY_PAUSE = 85
    const val KEY_REWIND = 89
    const val KEY_FFWD = 90

    private const val FEATURES = 1 or 2 or 32 or 64 or 512 // ping, key, power, volume, app link

    private lateinit var prefs: Prefs
    private val main = Handler(Looper.getMainLooper())
    private var appCtx: Context? = null

    @Volatile var status = "Ulanmagan"
    @Volatile var connected = false
    @Volatile var volLevel = -1
    @Volatile var volMax = 100
    @Volatile var muted = false
    @Volatile var tvName = ""
    /** Ulash bosqichi: 0 — yo'q, 1 — ulanmoqda, 2 — kod kutilmoqda, 3 — tayyor, 4 — xato */
    @Volatile var pairStage = 0
    @Volatile var pairMsg = ""
    val found = java.util.concurrent.CopyOnWriteArrayList<Pair<String, String>>() // (nom, ip)

    @Volatile private var running = false
    private var thread: Thread? = null
    @Volatile private var sock: SSLSocket? = null
    private val wlock = Any()
    private var pairSock: SSLSocket? = null

    fun init(ctx: Context) {
        if (appCtx != null) return
        appCtx = ctx.applicationContext
        prefs = Prefs(ctx.applicationContext)
        tvName = prefs.tvName
    }

    val paired: Boolean get() = appCtx != null && prefs.tvHost.isNotEmpty() && prefs.tvPaired

    // ---------------- Sertifikat (bir marta yaratiladi) ----------------

    private fun der(tag: Int, content: ByteArray): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(tag)
        val n = content.size
        when {
            n < 128 -> o.write(n)
            n < 256 -> { o.write(0x81); o.write(n) }
            n < 65536 -> { o.write(0x82); o.write(n shr 8); o.write(n and 0xFF) }
            else -> { o.write(0x83); o.write(n shr 16); o.write((n shr 8) and 0xFF); o.write(n and 0xFF) }
        }
        o.write(content)
        return o.toByteArray()
    }

    private fun seq(vararg parts: ByteArray): ByteArray {
        val o = ByteArrayOutputStream()
        for (p in parts) o.write(p)
        return der(0x30, o.toByteArray())
    }

    private fun oid(vararg v: Int): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(v[0] * 40 + v[1])
        for (k in 2 until v.size) {
            var x = v[k]
            val tmp = ArrayList<Int>()
            tmp.add(x and 0x7F)
            x = x shr 7
            while (x > 0) { tmp.add((x and 0x7F) or 0x80); x = x shr 7 }
            for (j in tmp.indices.reversed()) o.write(tmp[j])
        }
        return der(0x06, o.toByteArray())
    }

    private fun ensureCert() {
        if (prefs.tvKey.isNotEmpty() && prefs.tvCert.isNotEmpty()) return
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        val algo = seq(oid(1, 2, 840, 113549, 1, 1, 11), byteArrayOf(0x05, 0x00))
        val name = seq(der(0x31, seq(oid(2, 5, 4, 3), der(0x0C, "atvremote".toByteArray()))))
        val f = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        val now = System.currentTimeMillis()
        val validity = seq(der(0x17, f.format(Date(now - 86400000L)).toByteArray()),
            der(0x17, f.format(Date(now + 20L * 365 * 86400000L)).toByteArray()))
        val serial = der(0x02, BigInteger.valueOf(1000 + (now % 100000)).toByteArray())
        val tbs = seq(serial, algo, name, validity, name, kp.public.encoded)
        val sig = Signature.getInstance("SHA256withRSA")
        sig.initSign(kp.private)
        sig.update(tbs)
        val s = sig.sign()
        val cert = seq(tbs, algo, der(0x03, byteArrayOf(0) + s))
        prefs.tvKey = Base64.encodeToString(kp.private.encoded, Base64.NO_WRAP)
        prefs.tvCert = Base64.encodeToString(cert, Base64.NO_WRAP)
    }

    private fun clientCert(): X509Certificate =
        CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(Base64.decode(prefs.tvCert, Base64.NO_WRAP))) as X509Certificate

    private fun clientKey(): PrivateKey =
        KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.decode(prefs.tvKey, Base64.NO_WRAP)))

    private fun connect(host: String, port: Int): SSLSocket {
        ensureCert()
        val cert = clientCert()
        val key = clientKey()
        val km = object : X509ExtendedKeyManager() {
            override fun getClientAliases(t: String?, i: Array<out Principal>?) = arrayOf("c")
            override fun chooseClientAlias(t: Array<out String>?, i: Array<out Principal>?, s: Socket?) = "c"
            override fun chooseEngineClientAlias(t: Array<out String>?, i: Array<out Principal>?, e: SSLEngine?) = "c"
            override fun getServerAliases(t: String?, i: Array<out Principal>?): Array<String>? = null
            override fun chooseServerAlias(t: String?, i: Array<out Principal>?, s: Socket?): String? = null
            override fun getCertificateChain(a: String?) = arrayOf(cert)
            override fun getPrivateKey(a: String?) = key
        }
        val tm = object : X509TrustManager {
            override fun checkClientTrusted(c: Array<out X509Certificate>?, a: String?) {}
            override fun checkServerTrusted(c: Array<out X509Certificate>?, a: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(arrayOf(km), arrayOf(tm), null)
        val raw = Socket()
        raw.connect(InetSocketAddress(host, port), 5000)
        val s = ctx.socketFactory.createSocket(raw, host, port, true) as SSLSocket
        s.useClientMode = true
        s.startHandshake()
        return s
    }

    private fun stripZero(b: ByteArray): ByteArray {
        var i = 0
        while (i < b.size - 1 && b[i].toInt() == 0) i++
        return b.copyOfRange(i, b.size)
    }

    // ---------------- Topish (Wi-Fi tarmog'ida) ----------------

    fun discover(onDone: () -> Unit) {
        found.clear()
        Thread {
            val l = discoverSync()
            addFound(l)
            main.post(onDone)
        }.start()
    }

    private fun addFound(l: List<Pair<String, String>>) {
        for (x in l) if (found.none { it.second == x.second }) found.add(x)
    }

    private val discLock = Any()

    /** Televizorlarni topish: avval nomi bo'yicha, topilmasa — tarmoqdagi manzillarni birma-bir tekshirib */
    fun discoverSync(): List<Pair<String, String>> = synchronized(discLock) {
        val l = discoverNsd()
        if (l.isNotEmpty()) l else scanLan()
    }

    /** Wi-Fi tarmog'idagi 254 manzildan pult porti (6466) ochig'ini qidirish */
    private fun scanLan(): List<Pair<String, String>> {
        val res = java.util.Collections.synchronizedList(ArrayList<Pair<String, String>>())
        try {
            var own = ""
            for (ni in java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp || ni.isLoopback || !(ni.name.startsWith("wlan") || ni.name.startsWith("eth"))) continue
                for (a in java.util.Collections.list(ni.inetAddresses))
                    if (a is java.net.Inet4Address) own = a.hostAddress ?: own
            }
            if (own.isEmpty()) return emptyList()
            val base = own.substringBeforeLast('.') + "."
            val pool = java.util.concurrent.Executors.newFixedThreadPool(24)
            for (n in 1..254) {
                val ip = base + n
                if (ip == own) continue
                pool.execute {
                    try {
                        Socket().use { it.connect(InetSocketAddress(ip, 6466), 700) }
                        res.add(Pair(if (ip == prefs.tvHost && prefs.tvName.isNotEmpty()) prefs.tvName else "Televizor", ip))
                    } catch (e: Exception) { }
                }
            }
            pool.shutdown()
            pool.awaitTermination(15, java.util.concurrent.TimeUnit.SECONDS)
        } catch (e: Exception) { }
        return ArrayList(res)
    }

    /** Tarmoqdagi Android TV'larni topish (6 soniya, fon oqimida chaqiriladi) */
    private fun discoverNsd(): List<Pair<String, String>> {
        val ctx = appCtx ?: return emptyList()
        val res = ArrayList<Pair<String, String>>()
        val nsd = ctx.getSystemService(Context.NSD_SERVICE) as NsdManager
        val wifi = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = try { wifi.createMulticastLock("tv").apply { setReferenceCounted(false); acquire() } } catch (e: Exception) { null }
        val queue = java.util.concurrent.LinkedBlockingQueue<NsdServiceInfo>()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String?) {}
            override fun onDiscoveryStopped(t: String?) {}
            override fun onStartDiscoveryFailed(t: String?, e: Int) {}
            override fun onStopDiscoveryFailed(t: String?, e: Int) {}
            override fun onServiceLost(i: NsdServiceInfo?) {}
            override fun onServiceFound(i: NsdServiceInfo?) { if (i != null) queue.add(i) }
        }
        try {
            nsd.discoverServices("_androidtvremote2._tcp", NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) { }
        run {
            val end = System.currentTimeMillis() + 6000L
            while (System.currentTimeMillis() < end) {
                val i = queue.poll(300, java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue
                val done = java.util.concurrent.CountDownLatch(1)
                try {
                    nsd.resolveService(i, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(s: NsdServiceInfo?, e: Int) { done.countDown() }
                        override fun onServiceResolved(s: NsdServiceInfo?) {
                            val ip = s?.host?.hostAddress
                            if (ip != null && res.none { it.second == ip }) res.add(Pair(s.serviceName ?: ip, ip))
                            done.countDown()
                        }
                    })
                    done.await(3, java.util.concurrent.TimeUnit.SECONDS)
                } catch (e: Exception) { }
            }
            try { nsd.stopServiceDiscovery(listener) } catch (e: Exception) { }
            try { lock?.release() } catch (e: Exception) { }
        }
        return res
    }

    /**
     * Televizor manzili o'zgargan bo'lsa (yo'riqnoma yangi IP bergan) — tarmoqdan qayta topish.
     * Ulash (sertifikat) saqlanib qoladi, kod qayta so'ralmaydi.
     */
    private fun rediscover(): Boolean {
        status = "Televizor qidirilmoqda…"
        val l = discoverSync()
        if (l.isEmpty()) return false
        addFound(l)
        val name = prefs.tvName
        val pick = l.firstOrNull { it.first == name } ?: (if (l.size == 1) l[0] else l.firstOrNull { it.second == prefs.tvHost })
        if (pick == null) return false
        if (pick.second != prefs.tvHost) prefs.tvHost = pick.second
        if (pick.first != name && name.isEmpty()) { prefs.tvName = pick.first; tvName = pick.first }
        return true
    }

    // ---------------- Ulash (bir marta) ----------------

    private fun outer(): PB = PB().int(1, 2).int(2, 200)

    private fun expect(m: Map<Int, Any>, field: Int) {
        val st = (m[2] as? Long) ?: 0L
        if (st != 200L) throw Exception("Televizor rad etdi (" + st + ")")
        if (!m.containsKey(field)) throw Exception("Kutilmagan javob")
    }

    fun startPairing(host: String, name: String) {
        if (appCtx == null) return
        stop()
        pairStage = 1
        pairMsg = "Televizorga ulanmoqda…"
        Thread {
            try {
                try { pairSock?.close() } catch (e: Exception) { }
                val s = connect(host, 6467)
                pairSock = s
                s.soTimeout = 15000
                val o = s.outputStream
                val i = s.inputStream
                PB.writeFrame(o, outer().msg(10, PB().str(1, "atvremote").str(2, "Nur Soat")).toBytes())
                expect(PB.parse(PB.readFrame(i)), 11)
                val enc = PB().int(1, 3).int(2, 6)
                PB.writeFrame(o, outer().msg(20, PB().msg(1, enc).int(3, 1)).toBytes())
                expect(PB.parse(PB.readFrame(i)), 20)
                PB.writeFrame(o, outer().msg(30, PB().msg(1, PB().int(1, 3).int(2, 6)).int(2, 1)).toBytes())
                expect(PB.parse(PB.readFrame(i)), 31)
                pendHost = host
                pendName = name
                pairStage = 2
                pairMsg = "Televizor ekranidagi 6 belgili kodni kiriting"
            } catch (e: Exception) {
                pairStage = 4
                pairMsg = "Ulanib bo'lmadi: " + (e.message ?: "xato") + ". Televizor yoqilganmi?"
            }
        }.start()
    }

    fun submitCode(code0: String) {
        val code = code0.trim().uppercase(Locale.ROOT).replace(" ", "")
        val s = pairSock
        if (s == null || code.length != 6 || !code.matches(Regex("[0-9A-F]{6}"))) {
            pairMsg = "Kod 6 ta belgidan iborat bo'lishi kerak (0-9, A-F)"
            return
        }
        pairStage = 1
        pairMsg = "Tekshirilmoqda…"
        Thread {
            try {
                val cpub = clientCert().publicKey as RSAPublicKey
                val spub = (s.session.peerCertificates[0] as X509Certificate).publicKey as RSAPublicKey
                val md = MessageDigest.getInstance("SHA-256")
                md.update(stripZero(cpub.modulus.toByteArray()))
                md.update(stripZero(cpub.publicExponent.toByteArray()))
                md.update(stripZero(spub.modulus.toByteArray()))
                md.update(stripZero(spub.publicExponent.toByteArray()))
                val tail = ByteArray(2)
                tail[0] = code.substring(2, 4).toInt(16).toByte()
                tail[1] = code.substring(4, 6).toInt(16).toByte()
                md.update(tail)
                val h = md.digest()
                if ((h[0].toInt() and 0xFF) != code.substring(0, 2).toInt(16)) {
                    pairStage = 2
                    pairMsg = "Kod noto'g'ri. Televizordagi kodni qaytadan kiriting"
                    return@Thread
                }
                PB.writeFrame(s.outputStream, outer().msg(40, PB().bytes(1, h)).toBytes())
                expect(PB.parse(PB.readFrame(s.inputStream)), 41)
                try { s.close() } catch (e: Exception) { }
                pairSock = null
                prefs.tvHost = pendHost
                prefs.tvName = pendName
                tvName = pendName
                prefs.tvPaired = true
                pairStage = 3
                pairMsg = "Televizor ulandi ✓"
                start()
            } catch (e: Exception) {
                pairStage = 4
                pairMsg = "Ulash bajarilmadi: " + (e.message ?: "xato")
            }
        }.start()
    }

    private var pendHost = ""
    private var pendName = ""

    /** Ulash oynasi yopildi: tugallanmagan ulash bekor, eski televizorga ulanish davom etadi */
    fun cancelPairing() {
        if (pairStage == 3) return
        pairStage = 0
        pairMsg = ""
        val s = pairSock
        pairSock = null
        if (s != null) Thread { try { s.close() } catch (e: Exception) { } }.start()
        start()
    }

    fun forget() {
        stop()
        prefs.tvPaired = false
        prefs.tvHost = ""
        prefs.tvName = ""
        tvName = ""
        pairStage = 0
        status = "Ulanmagan"
    }

    // ---------------- Doimiy aloqa va tugmalar ----------------

    fun start() {
        if (!paired || running) return
        running = true
        val my = ++gen
        val t = Thread { loop(my) }
        thread = t
        t.start()
    }

    @Volatile private var gen = 0

    fun stop() {
        running = false
        gen++
        connected = false
        try { sock?.close() } catch (e: Exception) { }
        sock = null
    }

    private fun send(m: PB): Boolean {
        val s = sock ?: return false
        return try {
            synchronized(wlock) { PB.writeFrame(s.outputStream, m.toBytes()) }
            true
        } catch (e: Exception) {
            try { s.close() } catch (x: Exception) { }
            false
        }
    }

    @Volatile private var kick = false
    @Volatile private var forceDisc = false

    /** Darhol qayta urinish (masalan Wi-Fi qayta ulanganda yoki pult ochilganda) */
    fun retryNow() {
        forceDisc = true
        kick = true
        if (paired && !running) start()
    }

    private fun loop(my: Int) {
        var wait = 2000L
        var fails = 0
        var lastDisc = 0L
        while (running && gen == my) {
            try {
                // Bir necha marta ulanmasa yoki har 10 daqiqada — televizorni tarmoqdan qayta qidirish
                val now = System.currentTimeMillis()
                if (fails >= 3 && now - lastDisc > (if (lastDisc == 0L) 0L else 10 * 60 * 1000L)) {
                    lastDisc = now
                    rediscover()
                }
                status = "Ulanmoqda…"
                val s = connect(prefs.tvHost, 6466)
                // Televizor har necha soniyada «ping» yuboradi; 25 soniya jim bo'lsa — aloqa uzilgan
                s.soTimeout = 25000
                if (gen != my) { s.close(); break }
                sock = s
                val inp = s.inputStream
                wait = 2000L
                while (running && gen == my) {
                    val m = PB.parse(PB.readFrame(inp))
                    fails = 0
                    lastDisc = 0L
                    forceDisc = false
                    when {
                        m.containsKey(1) -> {
                            val cfg = PB.parse(m[1] as ByteArray)
                            val sup = ((cfg[1] as? Long) ?: FEATURES.toLong()).toInt()
                            val info = PB().str(1, "Nur Soat").str(2, "Nur Soat").int(3, 1).str(4, "1").str(5, "atvremote").str(6, "1.0.0")
                            send(PB().msg(1, PB().int(1, (FEATURES and sup).toLong()).msg(2, info)))
                        }
                        m.containsKey(2) -> {
                            send(PB().msg(2, PB().int(1, FEATURES.toLong())))
                            connected = true
                            status = "Ulangan ✓"
                        }
                        m.containsKey(8) -> {
                            val p = PB.parse(m[8] as ByteArray)
                            send(PB().msg(9, PB().int(1, (p[1] as? Long) ?: 0L)))
                        }
                        m.containsKey(50) -> {
                            val v = PB.parse(m[50] as ByteArray)
                            volMax = ((v[6] as? Long) ?: 100L).toInt().coerceAtLeast(1)
                            volLevel = ((v[7] as? Long) ?: 0L).toInt()
                            muted = ((v[8] as? Long) ?: 0L) != 0L
                        }
                        m.containsKey(40) -> {
                            connected = true
                            status = "Ulangan ✓"
                        }
                    }
                }
            } catch (e: Exception) {
                if (!running || gen != my) break
                connected = false
                fails++
                status = if (e is javax.net.ssl.SSLException && fails > 6)
                    "Televizor ulanishni rad etdi — pultdan qayta ulang"
                else "Televizor topilmadi (o'chiq bo'lishi mumkin) — qayta urinilmoqda"
            }
            if (gen != my) break
            try { sock?.close() } catch (e: Exception) { }
            sock = null
            connected = false
            // Pult ochilgan bo'lsa — kutmasdan darhol tarmoqdan qidiriladi
            if (forceDisc) {
                forceDisc = false
                fails = maxOf(fails, 3)
                lastDisc = 0L
                continue
            }
            var slept = 0L
            kick = false
            while (running && gen == my && slept < wait && !kick) { Thread.sleep(500); slept += 500 }
            if (kick) { kick = false; wait = 2000L } else wait = minOf(wait * 2, 30000L)
        }
    }

    private val exec = java.util.concurrent.Executors.newSingleThreadExecutor()

    /** Tugmani bosish (navbat bilan, fon oqimida) */
    fun key(code: Int, times: Int = 1, gapMs: Long = 90L) {
        exec.execute {
            for (k in 0 until times) {
                if (!send(PB().msg(10, PB().int(1, code.toLong()).int(2, 3)))) break
                if (k < times - 1) Thread.sleep(gapMs)
            }
        }
    }

    fun openLink(link: String) {
        exec.execute { send(PB().msg(90, PB().str(1, link))) }
    }

    /** Ovozni aniq darajaga o'rnatish (0–100) */
    fun setVolume(target0: Int) {
        val target = target0.coerceIn(0, 100)
        val cur = volLevel
        val max = volMax
        val want = Math.round(target * max / 100f)
        if (cur < 0) return
        val diff = want - cur
        if (diff > 0) key(KEY_VOL_UP, diff, 70L)
        else if (diff < 0) key(KEY_VOL_DOWN, -diff, 70L)
    }

    /** Ovoz 0–100 shkalada */
    fun volPercent(): Int = if (volLevel < 0) -1 else Math.round(volLevel * 100f / volMax)
}
