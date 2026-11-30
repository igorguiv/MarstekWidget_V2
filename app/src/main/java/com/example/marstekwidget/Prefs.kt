package com.example.marstekwidget

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("cfg", Context.MODE_PRIVATE)
    private fun s(k: String, d: String = "") = sp.getString(k, d) ?: d
    private fun put(k: String, v: String) = sp.edit().putString(k, v).apply()
    private fun f(k: String, d: Float): Double = try { sp.getFloat(k, d).toDouble() } catch (e: Exception) { d.toDouble() }
    private fun putF(k: String, v: Double) = sp.edit().putFloat(k, v.toFloat()).apply()
    private fun i(k: String, d: Int): Int = try { sp.getInt(k, d) } catch (e: Exception) { d }
    private fun putI(k: String, v: Int) = sp.edit().putInt(k, v).apply()
    private fun b(k: String, d: Boolean): Boolean = try { sp.getBoolean(k, d) } catch (e: Exception) { d }
    private fun putB(k: String, v: Boolean) = sp.edit().putBoolean(k, v).apply()
    private fun l(k: String): Long = try { sp.getLong(k, 0L) } catch (e: Exception) { 0L }
    private fun putL(k: String, v: Long) = sp.edit().putLong(k, v).apply()

    // ---- акаунт Marstek (хмара) ----
    var email: String get() = s("email"); set(v) = put("email", v)
    var password: String get() = s("password"); set(v) = put("password", v)
    var token: String get() = s("token"); set(v) = put("token", v)

    // ---- станція ----
    var capacity: Double get() = f("capacity", 2.0f); set(v) = putF("capacity", v)
    /** Резерв: до якого відсотка розраховується «на скільки вистачить». */
    var minSoc: Double get() = f("minSoc", 10f); set(v) = putF("minSoc", v)
    /** Запасне споживання, Вт — лише якщо жодних даних про споживання немає. */
    var avgW: Double get() = f("avgW", 150f); set(v) = putF("avgW", v)

    // ---- джерело даних ----
    /** 0 = авто (локально, якщо доступно, інакше хмара), 1 = лише хмара, 2 = лише локально */
    var sourceMode: Int get() = i("sourceMode", 0); set(v) = putI("sourceMode", v)
    var localIp: String get() = s("localIp"); set(v) = put("localIp", v)
    var localPort: Int get() = i("localPort", 30000); set(v) = putI("localPort", v)
    var mapGrid: String get() = s("mapGrid"); set(v) = put("mapGrid", v)
    var mapBat: String get() = s("mapBat"); set(v) = put("mapBat", v)
    var mapBackup: String get() = s("mapBackup"); set(v) = put("mapBackup", v)
    var mapLoad: String get() = s("mapLoad"); set(v) = put("mapLoad", v)
    var mapCharge: String get() = s("mapCharge"); set(v) = put("mapCharge", v)
    var mapDischarge: String get() = s("mapDischarge"); set(v) = put("mapDischarge", v)

    // ---- кеш ----
    var lastRaw: String get() = s("lastRaw"); set(v) = put("lastRaw", v)          // відповідь хмари (пристрій)
    var lastLocalRaw: String get() = s("lastLocalRaw"); set(v) = put("lastLocalRaw", v)
    var lastReading: String get() = s("lastReading"); set(v) = put("lastReading", v)
    var lastError: String get() = s("lastError"); set(v) = put("lastError", v)
    var lastLocalErr: String get() = s("lastLocalErr"); set(v) = put("lastLocalErr", v)
    var lastOk: Long get() = l("lastOk"); set(v) = putL("lastOk", v)

    // ---- світлодіоди ----
    /** -1 невідомо, 0 вимкнено, 1 увімкнено (станція не повідомляє стан, запамʼятовуємо останню команду) */
    var ledState: Int get() = i("ledState", -1); set(v) = putI("ledState", v)
    /** Остання встановлена глибина розряду (станція не віддає її назад). */
    var dod: Int get() = i("dod", 88); set(v) = putI("dod", v)

    // ---- тема ----
    var theme: Int get() = i("theme", 0); set(v) = putI("theme", v)

    // ---- графіки ----
    /** 0 = 6 год, 1 = 24 год, 2 = 3 доби, 3 = 7 діб */
    var chartPeriod: Int get() = i("chartPeriod", 1); set(v) = putI("chartPeriod", v)
    /** бітова маска серій: 1 SOC, 2 заряд, 4 розряд, 8 споживання, 16 мережа, 32 резерв, 64 температура */
    var chartSeries: Int get() = i("chartSeries", 1 or 2 or 4); set(v) = putI("chartSeries", v)
    /** 0 лінія, 1 заливка, 2 сходинки */
    var chartStyle: Int get() = i("chartStyle", 1); set(v) = putI("chartStyle", v)

    // ---- сповіщення ----
    var alertsOn: Boolean get() = b("alertsOn", false); set(v) = putB("alertsOn", v)
    var alertLow: Int get() = i("alertLow", 20); set(v) = putI("alertLow", v)
    var alertFull: Boolean get() = b("alertFull", true); set(v) = putB("alertFull", v)
    var alertOutage: Boolean get() = b("alertOutage", true); set(v) = putB("alertOutage", v)
    var alertHigh: Int get() = i("alertHigh", 0); set(v) = putI("alertHigh", v)
    var alertFlags: String get() = s("alertFlags"); set(v) = put("alertFlags", v)

    // ---- графік відключень і СвітлоБот (для розрахунку) ----
    /** 0 = Київ (Yasno), 1 = Київська область (ДТЕК) */
    var mode: Int get() = i("mode", 0); set(v) = putI("mode", v)
    var group: String get() = s("group", "21.1"); set(v) = put("group", v)
    var queue: String get() = s("queue", "1.1"); set(v) = put("queue", v)
    var settlement: String get() = s("settlement"); set(v) = put("settlement", v)
    var address: String get() = s("address"); set(v) = put("address", v)
    var planRaw: String get() = s("planRaw"); set(v) = put("planRaw", v)
    var planErr: String get() = s("planErr"); set(v) = put("planErr", v)
    var channel: String get() = s("channel"); set(v) = put("channel", v)
    var tgTitle: String get() = s("tgTitle"); set(v) = put("tgTitle", v)
    var tgEvents: String get() = s("tgEvents"); set(v) = put("tgEvents", v)
    var tgErr: String get() = s("tgErr"); set(v) = put("tgErr", v)

    /** час натискання «оновити» (0 = не оновлюється) */
    var refreshStart: Long get() = l("refreshStart"); set(v) = putL("refreshStart", v)
}
