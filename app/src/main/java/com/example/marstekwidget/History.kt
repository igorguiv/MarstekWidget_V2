package com.example.marstekwidget

import android.content.Context
import java.io.File
import java.util.Calendar
import java.util.Locale

/** Історія вимірювань у файлі: з неї будуються графіки та денна статистика. */
object History {
    class S(
        val ts: Long, val soc: Double, val bat: Double,
        val grid: Double, val backup: Double, val load: Double, val temp: Double
    ) {
        val charge: Double get() = maxOf(bat, 0.0)
        val discharge: Double get() = maxOf(-bat, 0.0)
        val consumptionW: Double get() = consumption
        /** найкраща оцінка споживання в цей момент */
        val consumption: Double get() {
            var m = discharge
            if (!backup.isNaN()) m = maxOf(m, backup)
            if (!load.isNaN()) m = maxOf(m, load)
            return m
        }
    }

    class Day(val startMs: Long, val chargedKwh: Double, val dischargedKwh: Double, val peakW: Double)

    private const val MAX_BYTES = 900_000L
    private const val KEEP_DAYS = 14
    private var lastTs = -1L

    private fun file(ctx: Context) = File(ctx.filesDir, "history.csv")

    private fun num(x: Double) = if (x.isNaN()) "" else String.format(Locale.US, "%.1f", x)

    private fun parse(line: String): S? {
        val a = line.split(",")
        if (a.size < 7) return null
        val ts = a[0].toLongOrNull() ?: return null
        fun d(i: Int) = a[i].toDoubleOrNull() ?: Double.NaN
        return S(ts, d(1), d(2).let { if (it.isNaN()) 0.0 else it }, d(3), d(4), d(5), d(6))
    }

    @Synchronized
    fun append(ctx: Context, r: Reading, minGapMs: Long = 50_000L) {
        val f = file(ctx)
        if (lastTs < 0) lastTs = if (f.exists()) (f.readLines().lastOrNull()?.let { parse(it)?.ts } ?: 0L) else 0L
        if (r.ts - lastTs < minGapMs) return
        val line = r.ts.toString() + "," + num(r.soc) + "," + num(r.batW) + "," + num(r.gridW ?: Double.NaN) + "," +
                num(r.backupW ?: Double.NaN) + "," + num(r.loadW ?: Double.NaN) + "," + num(r.tempC ?: Double.NaN)
        f.appendText(line + "\n")
        lastTs = r.ts
        if (f.length() > MAX_BYTES) trim(f)
    }

    private fun trim(f: File) {
        val cutoff = System.currentTimeMillis() - KEEP_DAYS * 86_400_000L
        var lines = f.readLines().filter { (it.substringBefore(',').toLongOrNull() ?: 0L) >= cutoff }
        if (lines.size > 9000) lines = lines.takeLast(9000)
        f.writeText(lines.joinToString("\n") + "\n")
    }

    @Synchronized
    fun read(ctx: Context, sinceMs: Long): List<S> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return f.readLines().mapNotNull { parse(it) }.filter { it.ts >= sinceMs }.sortedBy { it.ts }
    }

    @Synchronized
    fun clear(ctx: Context) {
        file(ctx).delete()
        lastTs = -1L
    }

    fun avgConsumption(ctx: Context, hours: Int): Double? {
        val list = read(ctx, System.currentTimeMillis() - hours * 3_600_000L).map { it.consumption }.filter { it > 10 }
        return if (list.isEmpty()) null else list.average()
    }

    /** Енергія за добами (кВт·год), інтегрування потужності за часом. */
    fun daily(list: List<S>, days: Int): List<Day> {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        val starts = (days - 1 downTo 0).map { off ->
            val c = cal.clone() as Calendar
            c.add(Calendar.DAY_OF_YEAR, -off)
            c.timeInMillis
        }
        val ch = DoubleArray(days); val di = DoubleArray(days); val pk = DoubleArray(days)
        for (i in 0 until list.size - 1) {
            val a = list[i]; val b = list[i + 1]
            val dt = b.ts - a.ts
            if (dt <= 0 || dt > 40 * 60_000L) continue
            val idx = starts.indexOfLast { a.ts >= it }
            if (idx < 0) continue
            val hours = dt / 3_600_000.0
            val avg = (a.bat + b.bat) / 2.0
            if (avg > 0) ch[idx] += avg * hours / 1000.0 else di[idx] += -avg * hours / 1000.0
            pk[idx] = maxOf(pk[idx], a.consumption)
        }
        return starts.mapIndexed { i, s -> Day(s, ch[i], di[i], pk[i]) }
    }
}
