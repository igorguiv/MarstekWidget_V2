package com.example.marstekwidget

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Єдине «знімок» стану станції з хмари та/або локального API. */
class Reading(
    val ts: Long,
    val reportMs: Long?,
    val soc: Double,
    val energyKwh: Double,
    /** + заряд, − розряд (Вт) */
    val batW: Double,
    /** + береться з мережі, − віддається в мережу/дім (Вт) */
    val gridW: Double?,
    /** потужність на резервному виході (Вт) */
    val backupW: Double?,
    /** споживання за даними сервера (Вт) */
    val loadW: Double?,
    val tempC: Double?,
    val source: String
) {
    val chargeW: Double get() = maxOf(batW, 0.0)
    val dischargeW: Double get() = maxOf(-batW, 0.0)

    fun toJson(): String {
        val o = JSONObject()
        o.put("ts", ts); o.put("soc", soc); o.put("kwh", energyKwh); o.put("bat", batW); o.put("src", source)
        reportMs?.let { o.put("rep", it) }
        gridW?.let { o.put("grid", it) }
        backupW?.let { o.put("backup", it) }
        loadW?.let { o.put("load", it) }
        tempC?.let { o.put("temp", it) }
        return o.toString()
    }

    companion object {
        fun fromJson(s: String): Reading? = try {
            val o = JSONObject(s)
            fun n(k: String): Double? = if (o.has(k)) o.optDouble(k) else null
            Reading(o.getLong("ts"), if (o.has("rep")) o.getLong("rep") else null, o.getDouble("soc"),
                o.getDouble("kwh"), o.getDouble("bat"), n("grid"), n("backup"), n("load"), n("temp"), o.optString("src", ""))
        } catch (e: Exception) { null }

        fun build(p: Prefs, dev: Device?, loc: LocalApi.Local?, ts: Long): Reading? {
            if (dev == null && loc == null) return null
            val soc = loc?.soc ?: dev?.numAny("soc") ?: return null
            val charge = dev?.let { d -> (if (p.mapCharge.isNotBlank()) d.num(p.mapCharge) else d.numAny("charge", "charge_power", "chargepower")) } ?: 0.0
            val dis = dev?.let { d -> (if (p.mapDischarge.isNotBlank()) d.num(p.mapDischarge) else d.numAny("discharge", "discharge_power", "dischargepower")) } ?: 0.0
            val batW = (if (p.mapBat.isNotBlank()) dev?.num(p.mapBat) else null) ?: loc?.batW ?: (charge - dis)
            val grid = (if (p.mapGrid.isNotBlank()) dev?.num(p.mapGrid) else null) ?: loc?.gridW
                ?: dev?.numAny("grid_power", "ongrid_power", "grid", "ct_power", "meter_power")
                ?: (if (charge > 10) charge else null)
            val backup = (if (p.mapBackup.isNotBlank()) dev?.num(p.mapBackup) else null) ?: loc?.backupW
                ?: dev?.numAny("offgrid_power", "backup_power", "eps_power", "output_power")
            val load = (if (p.mapLoad.isNotBlank()) dev?.num(p.mapLoad) else null) ?: dev?.numAny("load", "load_power", "home_power")
            val temp = loc?.tempC ?: dev?.numAny("bat_temp", "temp", "temperature")
            val energy = loc?.energyKwh ?: (soc * p.capacity / 100.0)
            val src = if (loc != null && dev != null) "локально + хмара" else if (loc != null) "локально" else "хмара"
            return Reading(ts, dev?.reportMs(), soc, energy, batW, grid, backup, load, temp, src)
        }
    }
}

object Calc {
    /** kind: 0 очікування, 1 заряджається, 2 від батареї */
    class Eta(val kind: Int, val status: String, val line: String, val minutes: Int?, val watts: Double?)

    fun plan(p: Prefs): Plan? = try {
        if (p.planRaw.isNotEmpty()) Outages.plan(Outages.parse(p.planRaw), Calendar.getInstance()) else null
    } catch (e: Exception) { null }

    fun fact(p: Prefs): Telegram.Fact? = try {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        Telegram.fact(Telegram.deserialize(p.tgEvents), System.currentTimeMillis(), c.timeInMillis)
    } catch (e: Exception) { null }

    /** Поточне споживання, Вт: спершу з даних сервера, лише потім середнє за історією, лише потім запасне значення. */
    fun consumptionW(ctx: Context, p: Prefs, r: Reading): Double? {
        if (r.dischargeW > 10) return r.dischargeW
        r.backupW?.let { if (it > 10) return it }
        r.loadW?.let { if (it > 10) return it }
        History.avgConsumption(ctx, 6)?.let { return it }
        return if (p.avgW > 0) p.avgW else null
    }

    fun durLong(min: Int): String =
        if (min > 99 * 60) "понад 99 год" else Outages.dur(min)

    fun eta(ctx: Context, p: Prefs, r: Reading, plan: Plan?, fact: Telegram.Fact?): Eta {
        val cap = p.capacity
        if (r.chargeW > 10) {
            val mins = ((cap - r.energyKwh).coerceAtLeast(0.0) / (r.chargeW / 1000.0) * 60).toInt()
            val line = if (r.soc >= 99.5) "заряд повний" else "до повного " + durLong(mins)
            return Eta(1, "⚡ Заряджається", line, mins, r.chargeW)
        }
        val w = consumptionW(ctx, p, r)
        val discharging = r.dischargeW > 10
        val outage = fact != null && !fact.onNow
        val status = when {
            discharging && outage -> "Немає напруги"
            discharging -> "Від батареї"
            else -> "Очікування"
        }
        if (w == null || w <= 0) return Eta(if (discharging) 2 else 0, status, "немає даних про споживання", null, null)
        val usableKwh = (r.energyKwh - cap * p.minSoc / 100.0).coerceAtLeast(0.0)
        val mins = (usableKwh / (w / 1000.0) * 60).toInt()
        val c = Calendar.getInstance()
        val nowMin = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        var hint = ""
        if (plan != null && !plan.emergency) {
            val all = plan.all
            val cur = all.firstOrNull { nowMin >= it.s && nowMin < it.e }
            val next = all.firstOrNull { it.s > nowMin }
            hint = when {
                cur != null -> " · " + (if (mins >= cur.e - nowMin) "✓" else "✗") + " до " + Outages.fmtHm(cur.e)
                next != null -> " · наступне " + Outages.fmtHm(next.s) + "–" + Outages.fmtHm(next.e) +
                        (if (mins >= next.e - next.s) " ✓" else " ✗")
                else -> ""
            }
        }
        val line = "вистачить на " + durLong(mins) + " (до " + p.minSoc.toInt() + "%) · ~" + w.toInt() + " Вт" + hint
        return Eta(if (discharging) 2 else 0, status, line, mins, w)
    }
}

object Fmt {
    fun kwh(x: Double): String = String.format(Locale("uk"), "%.2f", x)

    fun w(x: Double?): String {
        val v = x ?: return "—"
        return v.toInt().toString() + " Вт"
    }

    /** + береться з мережі (↓), − віддається в мережу/дім (↑). */
    fun grid(x: Double?): String {
        val v = x ?: return "—"
        return when {
            v > 10 -> "↓" + v.toInt() + " Вт"
            v < -10 -> "↑" + (-v).toInt() + " Вт"
            else -> "0 Вт"
        }
    }

    /** + заряд, − розряд. */
    fun bat(x: Double): String = when {
        x > 10 -> "+" + x.toInt() + " Вт"
        x < -10 -> "−" + (-x).toInt() + " Вт"
        else -> "0 Вт"
    }

    fun hm(ms: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))
}
