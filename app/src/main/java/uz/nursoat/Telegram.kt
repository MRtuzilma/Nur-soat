package uz.nursoat

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Telegram bot: internet orqali istalgan joydan boshqarish.
 * Server kerak emas — telefon o'zi Telegram'dan xabarlarni so'rab turadi (long polling).
 */
class TgBot(
    private val token: String,
    private val onMsg: (Long, String, String) -> Unit,
    private val onVoice: (Long, String, String, String) -> Unit,
    private val onPhoto: (Long, String) -> Unit = { _, _ -> }
) {
    @Volatile private var running = false
    private var offset = 0L
    private val main = Handler(Looper.getMainLooper())
    private val base = "https://api.telegram.org/bot$token/"

    fun start() {
        if (running) return
        running = true
        Thread { loop() }.start()
    }

    fun stop() {
        running = false
    }

    private fun read(c: HttpURLConnection): JSONObject {
        val code = c.responseCode
        val st = if (code in 200..299) c.inputStream else c.errorStream
        val txt = st?.bufferedReader()?.use { it.readText() } ?: ""
        return try { JSONObject(if (txt.isEmpty()) "{}" else txt) } catch (e: Exception) { JSONObject() }
    }

    private fun get(method: String, query: String, timeoutSec: Int): JSONObject {
        val c = URL(base + method + (if (query.isEmpty()) "" else "?$query")).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = (timeoutSec + 20) * 1000
        try {
            return read(c)
        } finally {
            c.disconnect()
        }
    }

    private fun sleep(ms: Long) {
        try { Thread.sleep(ms) } catch (e: Exception) { }
    }

    private fun loop() {
        // Bot to'g'ri ulanganini tekshirish
        while (running) {
            try {
                val me = get("getMe", "", 15)
                if (me.optBoolean("ok")) {
                    State.tgBotName = me.getJSONObject("result").optString("username")
                    State.tgStatus = "Ulangan: @" + State.tgBotName
                    break
                } else if (me.optInt("error_code") == 401 || me.optInt("error_code") == 404) {
                    State.tgStatus = "Token noto'g'ri"
                    running = false
                    return
                }
            } catch (e: Exception) {
                State.tgStatus = "Internet yo'q, qayta urinilmoqda…"
            }
            sleep(15000)
        }
        while (running) {
            try {
                val r = get("getUpdates", "timeout=50&offset=$offset&allowed_updates=" +
                    URLEncoder.encode("[\"message\"]", "UTF-8"), 50)
                if (!r.optBoolean("ok", false)) {
                    if (r.optInt("error_code") == 401) {
                        State.tgStatus = "Token noto'g'ri"
                        running = false
                        return
                    }
                    sleep(10000)
                    continue
                }
                val arr = r.optJSONArray("result") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val u = arr.getJSONObject(i)
                    offset = u.getLong("update_id") + 1
                    val m = u.optJSONObject("message") ?: continue
                    val chat = m.getJSONObject("chat").getLong("id")
                    val text = m.optString("text", "")
                    // Ovozli xabar yoki audio fayl
                    val v = m.optJSONObject("voice") ?: m.optJSONObject("audio")
                    val ph = m.optJSONArray("photo")
                    val doc = m.optJSONObject("document")
                    if (ph != null && ph.length() > 0) {
                        val fid = ph.getJSONObject(ph.length() - 1).optString("file_id", "")
                        if (fid.isNotEmpty()) main.post { onPhoto(chat, fid) }
                    } else if (doc != null && doc.optString("mime_type", "").startsWith("image/")) {
                        val fid = doc.optString("file_id", "")
                        if (fid.isNotEmpty()) main.post { onPhoto(chat, fid) }
                    } else if (v != null) {
                        val fid = v.optString("file_id", "")
                        val mime = v.optString("mime_type", "audio/ogg")
                        val cap = m.optString("caption", "")
                        if (fid.isNotEmpty()) main.post { onVoice(chat, fid, mime, cap) }
                    } else if (text.isNotEmpty()) {
                        val from = m.optJSONObject("from")
                        val name = ((from?.optString("first_name", "") ?: "") + " " + (from?.optString("last_name", "") ?: "")).trim()
                        main.post { onMsg(chat, text, name) }
                    }
                }
            } catch (e: Exception) {
                State.tgStatus = "Internet yo'q, qayta urinilmoqda…"
                sleep(10000)
                if (running && State.tgStatus.startsWith("Internet")) {
                    try {
                        val me = get("getMe", "", 15)
                        if (me.optBoolean("ok")) State.tgStatus = "Ulangan: @" + me.getJSONObject("result").optString("username")
                    } catch (x: Exception) { }
                }
            }
        }
    }

    /** Telegram'dagi faylni yuklab olish (chaqiruvchi oqimda) */
    fun download(fileId: String, dest: java.io.File): Boolean {
        return try {
            val r = get("getFile", "file_id=" + URLEncoder.encode(fileId, "UTF-8"), 15)
            val path = r.optJSONObject("result")?.optString("file_path", "") ?: ""
            if (path.isEmpty()) return false
            val c = URL("https://api.telegram.org/file/bot$token/$path").openConnection() as HttpURLConnection
            c.connectTimeout = 15000
            c.readTimeout = 60000
            try {
                if (c.responseCode != 200) return false
                c.inputStream.use { inp -> dest.outputStream().use { inp.copyTo(it) } }
            } finally {
                c.disconnect()
            }
            dest.length() > 0
        } catch (e: Exception) {
            false
        }
    }

    private fun keyboardJson(): String {
        val kb = JSONArray()
        kb.put(JSONArray().put("📷 Rasm").put("🎥 Video"))
        kb.put(JSONArray().put("📊 Holat").put("👁 Kuzatuv"))
        kb.put(JSONArray().put("🌦 Ob-havo").put("🎉 Bayramlar"))
        kb.put(JSONArray().put("🌙 Ramazon").put("⭐ Yulduzcha"))
        kb.put(JSONArray().put("❓ Yordam"))
        return JSONObject().put("keyboard", kb).put("resize_keyboard", true).toString()
    }

    /** Maxsus tugmalar bilan xabar */
    fun sendKb(chat: Long, text: String, rows: List<List<String>>) {
        val kb = JSONArray()
        for (r in rows) {
            val a = JSONArray()
            for (b in r) a.put(b)
            kb.put(a)
        }
        sendRaw(chat, text, JSONObject().put("keyboard", kb).put("resize_keyboard", true).toString())
    }

    /** Matnli xabar yuborish */
    fun send(chat: Long, text: String, keyboard: Boolean = false) {
        sendRaw(chat, text, if (keyboard) keyboardJson() else null)
    }

    private fun sendRaw(chat: Long, text: String, markup: String?) {
        Thread {
            try {
                val c = URL(base + "sendMessage").openConnection() as HttpURLConnection
                c.connectTimeout = 15000
                c.readTimeout = 30000
                c.doOutput = true
                c.requestMethod = "POST"
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8")
                var body = "chat_id=" + chat + "&text=" + URLEncoder.encode(text, "UTF-8")
                if (markup != null) body += "&reply_markup=" + URLEncoder.encode(markup, "UTF-8")
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                read(c)
                c.disconnect()
            } catch (e: Exception) { }
        }.start()
    }

    /** Fayl yuborish (surat yoki video) */
    fun sendFile(chat: Long, method: String, field: String, name: String, mime: String, data: ByteArray, caption: String) {
        Thread {
            try {
                val b = "----nursoat" + System.currentTimeMillis()
                val c = URL(base + method).openConnection() as HttpURLConnection
                c.connectTimeout = 15000
                c.readTimeout = 180000
                c.doOutput = true
                c.requestMethod = "POST"
                c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$b")
                c.outputStream.use { out: OutputStream ->
                    fun w(s: String) = out.write(s.toByteArray(Charsets.UTF_8))
                    fun fld(n: String, v: String) {
                        w("--$b\r\nContent-Disposition: form-data; name=\"$n\"\r\n\r\n$v\r\n")
                    }
                    fld("chat_id", chat.toString())
                    fld("caption", caption)
                    w("--$b\r\nContent-Disposition: form-data; name=\"$field\"; filename=\"$name\"\r\nContent-Type: $mime\r\n\r\n")
                    out.write(data)
                    w("\r\n--$b--\r\n")
                }
                val r = read(c)
                c.disconnect()
                if (!r.optBoolean("ok", false)) send(chat, "Faylni yuborib bo'lmadi: " + r.optString("description", ""))
            } catch (e: Exception) {
                send(chat, "Faylni yuborib bo'lmadi (internet sekin yoki uzildi)")
            }
        }.start()
    }
}
