package com.example.marstekwidget

import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest

/** Один пристрій із відповіді хмари: усі поля зберігаються «як є». */
class Device(val raw: JSONObject) {
    val name: String get() = raw.optString("name", "").ifEmpty { "Venus" }
    val sn: String get() = raw.optString("sn", "")
    val type: String get() = raw.optString("type", "")

    fun keys(): List<String> = raw.keys().asSequence().toList().sorted()

    fun str(key: String): String = raw.opt(key)?.toString() ?: ""

    private fun findKey(key: String): String? =
        if (raw.has(key)) key else raw.keys().asSequence().firstOrNull { it.equals(key, ignoreCase = true) }

    fun num(key: String): Double? {
        if (key.isBlank()) return null
        val k = findKey(key) ?: return null
        val v = raw.opt(k)
        return when (v) {
            is Number -> v.toDouble()
            is String -> v.trim().toDoubleOrNull()
            else -> null
        }
    }

    fun numAny(vararg keys: String): Double? {
        for (k in keys) num(k)?.let { return it }
        return null
    }

    fun reportMs(): Long? {
        val v = numAny("report_time", "reporttime", "time") ?: return null
        val l = v.toLong()
        return if (l < 100_000_000_000L) l * 1000 else l
    }
}

object MarstekApi {
    private const val BASE = "https://eu.hamedata.com"

    private fun md5(s: String) =
        MessageDigest.getInstance("MD5").digest(s.toByteArray())
            .joinToString("") { "%02x".format(it) }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    fun login(email: String, password: String): String {
        val url = "$BASE/app/Solar/v2_get_device.php?pwd=${md5(password)}&mailbox=${enc(email)}"
        val j = JSONObject(Http.request("POST", url))
        val token = j.optString("token", "")
        if (token.isEmpty()) error("Вхід не вдався: " + j.optString("msg", j.toString().take(120)))
        return token
    }

    fun fetchDevices(email: String, token: String): List<Device> {
        val url = "$BASE/ems/api/v1/getDeviceList?mailbox=${enc(email)}&token=${enc(token)}"
        val j = JSONObject(Http.request("GET", url))
        val arr = j.optJSONArray("data")
        if (arr == null || arr.length() == 0) error("Немає даних: " + j.optString("msg", j.toString().take(120)))
        val out = mutableListOf<Device>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(Device(it)) }
        return out
    }

    /** Основний пристрій: перший, що не є лічильником HME-3. */
    fun pick(list: List<Device>): Device? = list.firstOrNull { !it.type.equals("HME-3", true) } ?: list.firstOrNull()
}
