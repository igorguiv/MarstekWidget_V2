package com.example.marstekwidget

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Графіки ДТЕК Київські регіональні мережі (Київська область) через публічне дзеркало даних. */
object DtekPlan {
    private const val URL = "https://raw.githubusercontent.com/Baskerville42/outage-data-ua/main/data/kyiv-region.json"
    const val SITE = "https://www.dtek-krem.com.ua/ua/shutdowns"

    private fun load(): JSONObject = JSONObject(Http.request("GET", URL, failOnHttpError = true))

    private fun factData(root: JSONObject): JSONObject =
        root.optJSONObject("fact")?.optJSONObject("data") ?: error("У даних ДТЕК немає розкладу (fact.data)")

    fun queues(): List<String> {
        val data = factData(load())
        val keys = linkedSetOf<String>()
        for (ts in data.keys()) {
            val g = data.optJSONObject(ts) ?: continue
            for (k in g.keys()) if (k.startsWith("GPV")) keys.add(k.removePrefix("GPV"))
        }
        if (keys.isEmpty()) error("У даних ДТЕК не знайдено черг")
        return Outages.naturalSort(keys.toList())
    }

    /** Повертає JSON у тому ж форматі, що й для Yasno: {today:{date,status,slots}, tomorrow:{...}} */
    fun fetch(queue: String): String {
        val root = load()
        val data = factData(root)
        val emergency = root.optJSONObject("emergency")?.optBoolean("enabled", false) ?: false
        val key = "GPV" + queue.trim()
        val df = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val todayStr = df.format(Date())
        val tomStr = df.format(Date(System.currentTimeMillis() + 86_400_000L))
        val out = JSONObject()
        var found = false
        for (ts in data.keys()) {
            val sec = ts.toLongOrNull() ?: continue
            val g = data.optJSONObject(ts)?.optJSONObject(key) ?: continue
            found = true
            val date = df.format(Date(sec * 1000L))
            val name = when (date) { todayStr -> "today"; tomStr -> "tomorrow"; else -> continue }
            val cells = BooleanArray(48)
            for (h in 1..24) {
                val a = (h - 1) * 2
                when (g.optString(h.toString(), "yes")) {
                    "no" -> { cells[a] = true; cells[a + 1] = true }
                    "first" -> cells[a] = true
                    "second" -> cells[a + 1] = true
                }
            }
            val slots = JSONArray()
            var i = 0
            while (i < 48) {
                if (cells[i]) {
                    var j = i
                    while (j < 48 && cells[j]) j++
                    slots.put(JSONObject().put("start", i * 30).put("end", j * 30).put("type", "Definite"))
                    i = j
                } else i++
            }
            val day = JSONObject()
                .put("date", date)
                .put("status", if (emergency && name == "today") "EmergencyShutdowns" else "ScheduleApplies")
                .put("slots", slots)
            out.put(name, day)
        }
        if (!found) error("Черги $queue немає в даних ДТЕК")
        if (out.length() == 0) error("Дані ДТЕК застарілі: немає розкладу на сьогодні")
        return out.toString()
    }
}
