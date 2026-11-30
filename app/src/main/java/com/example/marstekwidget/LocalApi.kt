package com.example.marstekwidget

import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

/**
 * Локальний Open API станції (UDP JSON-RPC). Працює лише в тій самій мережі Wi-Fi.
 * У застосунку Marstek має бути ввімкнено Open API (порт за замовчуванням 30000).
 */
object LocalApi {
    class Local(
        val soc: Double?, val batW: Double?, val gridW: Double?, val backupW: Double?, val pvW: Double?,
        val tempC: Double?, val energyKwh: Double?, val ratedKwh: Double?, val raw: String
    )

    class Found(val ip: String, val name: String)

    private var nextId = 100

    @Synchronized private fun newId(): Int { nextId += 1; return nextId }

    fun call(ip: String, port: Int, method: String, params: JSONObject, timeoutMs: Int = 2000): JSONObject {
        val sock = DatagramSocket()
        try {
            sock.soTimeout = timeoutMs
            val id = newId()
            val req = JSONObject().put("id", id).put("method", method).put("params", params)
            val data = req.toString().toByteArray()
            sock.send(DatagramPacket(data, data.size, InetAddress.getByName(ip), port))
            val buf = ByteArray(8192)
            val deadline = System.currentTimeMillis() + timeoutMs
            while (true) {
                val left = (deadline - System.currentTimeMillis()).toInt()
                if (left <= 0) throw SocketTimeoutException("Станція не відповіла")
                sock.soTimeout = left
                val pk = DatagramPacket(buf, buf.size)
                sock.receive(pk)
                val j = try { JSONObject(String(pk.data, 0, pk.length)) } catch (e: Exception) { continue }
                if (j.optInt("id", -1) != id) continue
                j.optJSONObject("error")?.let { error("Помилка станції: " + it.optString("message", it.toString())) }
                return j.optJSONObject("result") ?: JSONObject()
            }
        } finally {
            sock.close()
        }
    }

    private fun JSONObject.d(vararg keys: String): Double? {
        for (k in keys) if (has(k) && !isNull(k)) {
            val v = opt(k)
            val x = when (v) { is Number -> v.toDouble(); is String -> v.toDoubleOrNull(); else -> null }
            if (x != null) return x
        }
        return null
    }

    /** Миттєві дані: ES.GetStatus + Bat.GetStatus. */
    fun readAll(ip: String, port: Int): Local {
        val es = call(ip, port, "ES.GetStatus", JSONObject().put("id", 0))
        val bat = try { call(ip, port, "Bat.GetStatus", JSONObject().put("id", 0)) } catch (e: Exception) { null }
        val soc = es.d("bat_soc") ?: bat?.d("soc")
        val capWh = bat?.d("bat_capacity")
        val ratedWh = bat?.d("rated_capacity") ?: es.d("bat_cap")
        val energy = capWh?.takeIf { it in 20.0..20000.0 }?.div(1000.0)
        val rated = ratedWh?.takeIf { it in 20.0..20000.0 }?.div(1000.0)
        val raw = JSONObject().put("ES.GetStatus", es).put("Bat.GetStatus", bat ?: JSONObject()).toString()
        return Local(
            soc = soc, batW = es.d("bat_power"), gridW = es.d("ongrid_power"), backupW = es.d("offgrid_power"),
            pvW = es.d("pv_power"), tempC = bat?.d("bat_temp"), energyKwh = energy, ratedKwh = rated, raw = raw
        )
    }

    fun ledCtrl(ip: String, port: Int, on: Boolean) {
        val r = call(ip, port, "Led.Ctrl", JSONObject().put("state", if (on) 1 else 0), 2500)
        if (r.has("set_result") && !r.optBoolean("set_result", true)) error("Станція відхилила команду")
    }

    fun dodSet(ip: String, port: Int, value: Int) {
        val r = call(ip, port, "DOD.SET", JSONObject().put("value", value), 2500)
        if (r.has("set_result") && !r.optBoolean("set_result", true)) error("Станція відхилила команду")
    }

    /** Пошук станцій у мережі широкомовним запитом. */
    fun discover(port: Int = 30000, timeoutMs: Int = 3000): List<Found> {
        val out = linkedMapOf<String, Found>()
        val sock = DatagramSocket()
        try {
            sock.broadcast = true
            val req = JSONObject().put("id", 0).put("method", "Marstek.GetDevice")
                .put("params", JSONObject().put("ble_mac", "0")).toString().toByteArray()
            sock.send(DatagramPacket(req, req.size, InetAddress.getByName("255.255.255.255"), port))
            val buf = ByteArray(4096)
            val deadline = System.currentTimeMillis() + timeoutMs
            while (true) {
                val left = (deadline - System.currentTimeMillis()).toInt()
                if (left <= 0) break
                sock.soTimeout = left
                val pk = DatagramPacket(buf, buf.size)
                try { sock.receive(pk) } catch (e: SocketTimeoutException) { break }
                val j = try { JSONObject(String(pk.data, 0, pk.length)) } catch (e: Exception) { continue }
                val res = j.optJSONObject("result") ?: continue
                val ip = res.optString("ip", "").ifEmpty { pk.address.hostAddress ?: "" }
                if (ip.isNotEmpty()) out[ip] = Found(ip, res.optString("device", j.optString("src", "Marstek")))
            }
        } finally {
            sock.close()
        }
        return out.values.toList()
    }
}
