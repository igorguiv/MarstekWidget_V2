package com.example.marstekwidget

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var p: Prefs
    private lateinit var ac: AC
    private lateinit var ui: Ui
    private var tab = 0
    private var lastRenderedTab = -1
    private var contentFrame: FrameLayout? = null
    private var tabViews: List<TextView> = emptyList()
    private var currentScroll: ScrollView? = null
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var busy = false
    private var showAll = false

    private val groups = mutableListOf<String>()
    private val queues = mutableListOf<String>()

    // --- поля екрана «Налаштування» ---
    private var etEmail: EditText? = null
    private var etPass: EditText? = null
    private var etCap: EditText? = null
    private var etReserve: EditText? = null
    private var etFallback: EditText? = null
    private var etLow: EditText? = null
    private var etHigh: EditText? = null
    private var etSettlement: EditText? = null
    private var etStreet: EditText? = null
    private var etHouse: EditText? = null
    private var etChannel: EditText? = null
    private var spGroup: Spinner? = null
    private var spQueue: Spinner? = null
    private var groupAdapter: ArrayAdapter<String>? = null
    private var queueAdapter: ArrayAdapter<String>? = null
    private var mapSpinners: List<Pair<Spinner, (String) -> Unit>> = emptyList()
    private var tvStatus: TextView? = null
    private var tvDiag: TextView? = null
    private var tvGroupInfo: TextView? = null
    private var selStreet: YasnoAddress.Item? = null
    private var chkAlerts: Switch? = null
    private var chkFull: Switch? = null
    private var chkOutage: Switch? = null

    // --- поля екрана «Керування» ---
    private var etIp: EditText? = null
    private var etPort: EditText? = null
    private var tvCtl: TextView? = null
    private var dodValue = 12

    private val ticker = object : Runnable {
        override fun run() {
            if (tab == 0 || tab == 1) quickRefresh(false)
            handler.postDelayed(this, intervalMs())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Prefs(this)
        for (i in 1..60) groups.add("$i.1")
        if (!groups.contains(p.group)) groups.add(p.group)
        for (i in 1..6) { queues.add("$i.1"); queues.add("$i.2") }
        if (!queues.contains(p.queue)) queues.add(p.queue)
        dodValue = (100 - p.minSoc.toInt()).coerceIn(30, 88)
        build()
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, 400)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    private fun intervalMs(): Long =
        if (p.localIp.isNotBlank() && p.sourceMode != 1) 8000L else 30000L

    private fun dp(x: Int) = ui.dp(x)
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun open(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (e: Exception) { toast("Не вдалося відкрити посилання") }
    }

    private fun num(e: EditText?, def: Double): Double =
        e?.text?.toString()?.replace(',', '.')?.trim()?.toDoubleOrNull() ?: def

    // ====================== каркас: вкладки ======================
    private fun build() {
        ac = AC(WTheme.isDark(this, p.theme))
        ui = Ui(this, ac)
        window.statusBarColor = ac.bg
        window.navigationBarColor = ac.card
        val match = ViewGroup.LayoutParams.MATCH_PARENT

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(ac.bg)

        val frame = FrameLayout(this)
        contentFrame = frame
        root.addView(frame, LinearLayout.LayoutParams(match, 0, 1f))

        val line = View(this)
        line.setBackgroundColor(ac.stroke)
        root.addView(line, LinearLayout.LayoutParams(match, dp(1)))

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setBackgroundColor(ac.card)
        val names = listOf("Головна", "Графіки", "Керування", "Налаштування")
        tabViews = names.mapIndexed { i, n ->
            val t = TextView(this)
            t.text = n
            t.textSize = 12.5f
            t.gravity = Gravity.CENTER
            t.setPadding(0, dp(14), 0, dp(14))
            t.setOnClickListener { switchTab(i) }
            bar.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            t
        }
        root.addView(bar, LinearLayout.LayoutParams(match, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(root)
        renderTab()
    }

    private fun leaveTab() {
        if (tab == 3) saveFields()
        if (tab == 2) saveControl()
    }

    private fun switchTab(i: Int) {
        leaveTab()
        tab = i
        renderTab()
    }

    private fun clearRefs() {
        etEmail = null; etPass = null; etCap = null; etReserve = null; etFallback = null; etLow = null; etHigh = null
        etSettlement = null; etStreet = null; etHouse = null; etChannel = null
        spGroup = null; spQueue = null; groupAdapter = null; queueAdapter = null; mapSpinners = emptyList()
        tvStatus = null; tvDiag = null; tvGroupInfo = null
        chkAlerts = null; chkFull = null; chkOutage = null
        etIp = null; etPort = null; tvCtl = null
    }

    private fun renderTab() {
        val frame = contentFrame ?: return
        val oldY = if (tab == lastRenderedTab) (currentScroll?.scrollY ?: 0) else 0
        clearRefs()
        frame.removeAllViews()
        tabViews.forEachIndexed { i, t ->
            t.setTextColor(if (i == tab) ac.accent else ac.sub)
            t.typeface = if (i == tab) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val sv = when (tab) {
            0 -> dashScreen()
            1 -> chartsScreen()
            2 -> controlScreen()
            else -> settingsScreen()
        }
        currentScroll = sv
        lastRenderedTab = tab
        frame.addView(sv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (oldY > 0) sv.post { sv.scrollTo(0, oldY) }

        val footer = TextView(this)
        footer.text = "made by igorguiv"
        footer.textSize = 10f
        footer.setTextColor(ac.sub)
        footer.alpha = 0.8f
        val flp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.END)
        flp.setMargins(0, 0, dp(14), dp(6))
        frame.addView(footer, flp)
    }

    private fun quickRefresh(manual: Boolean) {
        if (busy) return
        busy = true
        if (manual) toast("Оновлення…")
        Thread {
            try { Refresher.refresh(this) } catch (e: Exception) { }
            busy = false
            runOnUiThread { if (!isFinishing && (tab == 0 || tab == 1)) renderTab() }
        }.start()
    }

    private fun runBg(block: () -> Unit) {
        Thread {
            try { block() } catch (e: Exception) { runOnUiThread { toast(e.message ?: "Помилка") } }
        }.start()
    }

    // ====================== головна ======================
    private fun deviceTitle(): String {
        val d = try { if (p.lastRaw.isNotEmpty()) Device(JSONObject(p.lastRaw)) else null } catch (e: Exception) { null }
        return d?.name ?: "Станція"
    }

    private fun dashScreen(): ScrollView {
        val col = ui.column()
        ui.titleRow(col, deviceTitle()) { quickRefresh(true) }
        val wt = WTheme.resolve(this, p.theme)
        val r = Reading.fromJson(p.lastReading)
        if (r == null) {
            val c = ui.card(col, "Немає даних", null)
            ui.text(c, p.lastError.ifEmpty { "Введіть логін і пароль Marstek на вкладці «Налаштування», щоб побачити дані станції." },
                14f, ac.sub, false, 6)
            ui.addButton(c, "Відкрити налаштування", true) { switchTab(3) }
            return ui.scroll(col)
        }
        val plan = Calc.plan(p)
        val fact = Calc.fact(p)
        val eta = Calc.eta(this, p, r, plan, fact)

        // --- головна картка ---
        val main = ui.card(col, "", null)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val socColor = if (r.soc < 15) wt.red else if (r.soc < 30) wt.amber else wt.green
        val ring = ImageView(this)
        ring.setImageBitmap(Draw.ring(360, r.soc / 100.0, socColor, wt.track, "${r.soc.toInt()}%", Fmt.kwh(r.energyKwh) + " кВт·год", wt))
        row.addView(ring, LinearLayout.LayoutParams(dp(128), dp(128)))
        val right = LinearLayout(this)
        right.orientation = LinearLayout.VERTICAL
        right.setPadding(dp(14), 0, 0, 0)
        val stColor = when (eta.kind) { 1 -> ac.green; 2 -> ac.amber; else -> ac.text }
        ui.text(right, eta.status, 17f, stColor, true)
        ui.text(right, eta.line, 13f, ac.text, false, 4)
        val age = (System.currentTimeMillis() - r.ts) / 60000
        ui.text(right, "дані " + Fmt.hm(r.ts) + (if (age > 20) " (застарілі)" else "") + " · " + r.source, 11f, ac.sub, false, 6)
        row.addView(right, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        main.addView(row, ui.lp(0))
        ui.image(main, Draw.socBar(1000, 22, r.soc, wt), 10)

        // --- потоки ---
        val flow = ui.card(col, "Потоки енергії", "↓ береться з мережі · ↑ віддається · стрілки показують напрям")
        ui.image(flow, Draw.flow(1000, 420, r, wt), 8)

        // --- показники ---
        val hist = History.read(this, System.currentTimeMillis() - 24 * 3600_000L)
        val today = History.daily(History.read(this, System.currentTimeMillis() - 48 * 3600_000L), 1).firstOrNull()
        val usable = (r.energyKwh - p.capacity * p.minSoc / 100.0).coerceAtLeast(0.0)
        val avgC = History.avgConsumption(this, 6)
        val tiles = mutableListOf<Triple<String, String, Int>>()
        tiles.add(Triple("Мережа", Fmt.grid(r.gridW), if ((r.gridW ?: 0.0) > 10) ac.green else if ((r.gridW ?: 0.0) < -10) ac.amber else ac.text))
        tiles.add(Triple("Батарея", Fmt.bat(r.batW), if (r.batW > 10) ac.green else if (r.batW < -10) ac.amber else ac.text))
        tiles.add(Triple("Резерв (вихід)", Fmt.w(r.backupW), ac.text))
        tiles.add(Triple("Споживання (сервер)", Fmt.w(r.loadW), ac.text))
        tiles.add(Triple("Температура", if (r.tempC != null) String.format(Locale.US, "%.1f °C", r.tempC) else "—", ac.text))
        tiles.add(Triple("Запас до " + p.minSoc.toInt() + "%", Fmt.kwh(usable) + " кВт·год", ac.text))
        if (today != null) {
            tiles.add(Triple("Заряджено сьогодні", String.format(Locale.US, "%.2f кВт·год", today.chargedKwh), ac.green))
            tiles.add(Triple("Віддано сьогодні", String.format(Locale.US, "%.2f кВт·год", today.dischargedKwh), ac.amber))
            tiles.add(Triple("Пік споживання", Fmt.w(if (today.peakW > 0) today.peakW else null), ac.text))
        }
        tiles.add(Triple("Середнє (6 год)", Fmt.w(avgC), ac.text))
        val m = ui.card(col, "Показники", "Статистика за сьогодні накопичується з історії оновлень (${hist.size} записів за добу)")
        ui.tiles(m, tiles)

        // --- сервер ---
        val dev = try { if (p.lastRaw.isNotEmpty()) Device(JSONObject(p.lastRaw)) else null } catch (e: Exception) { null }
        if (dev != null) {
            val sc = ui.card(col, "Дані з сервера Marstek", null)
            fun add(label: String, key: String, unit: String = "") {
                val v = dev.str(key)
                if (v.isNotEmpty()) ui.kv(sc, label, v + unit)
            }
            add("Назва", "name"); add("Тип", "type"); add("Серійний номер", "sn"); add("Прошивка", "version")
            add("Всього заряджено", "total_charge", " кВт·год"); add("Прибуток", "profit")
            dev.reportMs()?.let { ui.kv(sc, "Час звіту станції", SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(java.util.Date(it))) }
        }

        // --- світло для розрахунку ---
        val lc = ui.card(col, "Світло (для розрахунку)", null)
        val nowMin = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
        if (fact == null && plan == null) {
            ui.text(lc, "Налаштуйте графік Yasno/ДТЕК та СвітлоБот на вкладці «Налаштування», і прогноз враховуватиме відключення.", 13f, ac.sub, false, 6)
        } else {
            if (fact != null) {
                val s = SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date(fact.sinceMs))
                ui.text(lc, (if (fact.onNow) "● Світло є з " else "● Світла немає з ") + s +
                        (if (fact.lastDurMin > 0) " · перед цим " + (if (fact.onNow) "не було " else "було ") + Outages.dur(fact.lastDurMin) else ""),
                    14f, if (fact.onNow) ac.green else ac.red, true, 6)
            }
            if (plan != null) ui.text(lc, "План: " + Outages.nextText(plan, nowMin), 13f, ac.text, false, 4)
        }

        // --- усі поля ---
        val all = ui.card(col, "Усі дані з сервера", "Тут видно кожне поле, яке віддає станція. Якщо якесь значення на віджеті не те, привʼяжіть потрібне поле в налаштуваннях.")
        ui.addButton(all, if (showAll) "Сховати поля" else "Показати всі поля", false) { showAll = !showAll; renderTab() }
        if (showAll) {
            if (dev != null) { ui.caption(all, "Хмара"); for (k in dev.keys()) ui.kv(all, k, dev.str(k)) }
            if (p.lastLocalRaw.isNotEmpty()) {
                ui.caption(all, "Локальне API")
                val out = linkedMapOf<String, String>()
                try { flatten("", JSONObject(p.lastLocalRaw), out) } catch (e: Exception) { }
                for ((k, v) in out) ui.kv(all, k, v)
            }
            ui.addButton(all, "Скопіювати як JSON", false) {
                val txt = "{\"cloud\":" + (if (p.lastRaw.isEmpty()) "null" else p.lastRaw) + ",\"local\":" + (if (p.lastLocalRaw.isEmpty()) "null" else p.lastLocalRaw) + "}"
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("marstek", txt))
                toast("Скопійовано")
            }
        }
        return ui.scroll(col)
    }

    private fun flatten(prefix: String, o: JSONObject, out: MutableMap<String, String>) {
        for (k in o.keys()) {
            val v = o.opt(k)
            val key = if (prefix.isEmpty()) k else "$prefix.$k"
            if (v is JSONObject) flatten(key, v, out) else out[key] = v.toString()
        }
    }

    // ====================== графіки ======================
    private fun series(name: String, color: Int, unit: String, hist: List<History.S>, f: (History.S) -> Double): LineChartView.Series {
        val xs = ArrayList<Long>(); val ys = ArrayList<Double>()
        for (s in hist) { val v = f(s); if (!v.isNaN()) { xs.add(s.ts); ys.add(v) } }
        return LineChartView.Series(name, color, xs.toLongArray(), ys.toDoubleArray(), unit)
    }

    private fun lineChart(list: List<LineChartView.Series>, t0: Long, t1: Long, yMin: Double?, yMax: Double?): LineChartView {
        val v = LineChartView(this)
        v.series = list
        v.style = p.chartStyle
        v.t0 = t0; v.t1 = t1
        v.yMin = yMin; v.yMax = yMax
        v.txtColor = ac.sub; v.gridColor = ac.stroke; v.boxColor = ac.card
        return v
    }

    private fun chartsScreen(): ScrollView {
        val col = ui.column()
        ui.titleRow(col, "Графіки") { quickRefresh(true) }

        val cfg = ui.card(col, "Налаштування графіків", "Оберіть період, показники та стиль. Торкніться графіка і проведіть пальцем, щоб побачити значення.")
        ui.caption(cfg, "Період")
        ui.chips(cfg, listOf("6 год", "24 год", "3 доби", "7 діб"), { p.chartPeriod == it }) { p.chartPeriod = it; renderTab() }
        ui.caption(cfg, "Показники (можна кілька)")
        val names = listOf("Заряд %", "Заряд Вт", "Розряд Вт", "Споживання", "Мережа", "Резерв", "Темп.")
        ui.chips(cfg, names, { (p.chartSeries and (1 shl it)) != 0 }) { p.chartSeries = p.chartSeries xor (1 shl it); renderTab() }
        ui.caption(cfg, "Стиль")
        ui.chips(cfg, listOf("Лінія", "Заливка", "Сходинки"), { p.chartStyle == it }) { p.chartStyle = it; renderTab() }

        val hours = listOf(6, 24, 72, 168)[p.chartPeriod.coerceIn(0, 3)]
        val now = System.currentTimeMillis()
        val since = now - hours * 3600_000L
        val hist = History.read(this, since)
        if (hist.size < 2) {
            val c = ui.card(col, "Дані накопичуються", null)
            ui.text(c, "Графіки будуються з історії оновлень. Щойно станція відповість кілька разів (віджети оновлюються кожні 15 хв, застосунок на головній вкладці частіше), тут зʼявляться лінії.", 13f, ac.sub, false, 6)
        } else {
            val bits = p.chartSeries
            if ((bits and 1) != 0) {
                val c = ui.card(col, "Заряд станції, %", null)
                c.addView(lineChart(listOf(series("Заряд", ac.green, "%", hist) { it.soc }), since, now, 0.0, 100.0), ui.lp(8))
            }
            val power = mutableListOf<LineChartView.Series>()
            if ((bits and 2) != 0) power.add(series("Заряд", ac.green, "Вт", hist) { it.charge })
            if ((bits and 4) != 0) power.add(series("Розряд", ac.amber, "Вт", hist) { it.discharge })
            if ((bits and 8) != 0) power.add(series("Споживання", ac.red, "Вт", hist) { it.consumption })
            if ((bits and 16) != 0) power.add(series("Мережа", ac.blue, "Вт", hist) { it.grid })
            if ((bits and 32) != 0) power.add(series("Резерв", ac.purple, "Вт", hist) { it.backup })
            if (power.isNotEmpty()) {
                val c = ui.card(col, "Потужність, Вт", "Мережа: + береться, − віддається")
                c.addView(lineChart(power, since, now, null, null), ui.lp(8))
            }
            if ((bits and 64) != 0) {
                val c = ui.card(col, "Температура батареї, °C", null)
                c.addView(lineChart(listOf(series("Температура", ac.teal, "°C", hist) { it.temp }), since, now, null, null), ui.lp(8))
            }

            // --- енергія по днях ---
            val week = History.read(this, now - 8 * 86_400_000L)
            val days = History.daily(week, 7)
            val bc = ui.card(col, "Енергія по днях, кВт·год", "Зелене: заряджено · жовте: віддано (рахується з історії оновлень)")
            val bar = BarChartView(this)
            bar.groups = days.map { BarChartView.Group(SimpleDateFormat("dd.MM", Locale.getDefault()).format(java.util.Date(it.startMs)), it.chargedKwh, it.dischargedKwh) }
            bar.colorA = ac.green; bar.colorB = ac.amber; bar.txtColor = ac.sub; bar.gridColor = ac.stroke
            bc.addView(bar, ui.lp(8))

            // --- підсумок ---
            val socs = hist.map { it.soc }.filter { !it.isNaN() }
            val cons = hist.map { it.consumption }
            val tiles = mutableListOf<Triple<String, String, Int>>()
            if (socs.isNotEmpty()) {
                tiles.add(Triple("Мін. заряд", String.format(Locale.US, "%.0f%%", socs.min()), ac.text))
                tiles.add(Triple("Макс. заряд", String.format(Locale.US, "%.0f%%", socs.max()), ac.text))
            }
            tiles.add(Triple("Пік споживання", Fmt.w(cons.maxOrNull()), ac.red))
            val active = cons.filter { it > 10 }
            tiles.add(Triple("Середнє (коли є навантаження)", Fmt.w(if (active.isEmpty()) null else active.average()), ac.text))
            tiles.add(Triple("Заряджено за 7 діб", String.format(Locale.US, "%.2f кВт·год", days.sumOf { it.chargedKwh }), ac.green))
            tiles.add(Triple("Віддано за 7 діб", String.format(Locale.US, "%.2f кВт·год", days.sumOf { it.dischargedKwh }), ac.amber))
            val sc = ui.card(col, "Підсумок за період", "${hist.size} записів")
            ui.tiles(sc, tiles)
            ui.addButton(sc, "Очистити історію", false) {
                AlertDialog.Builder(this).setTitle("Очистити історію?")
                    .setMessage("Усі збережені вимірювання для графіків буде видалено.")
                    .setPositiveButton("Очистити") { _, _ -> History.clear(this); renderTab() }
                    .setNegativeButton("Скасувати", null).show()
            }
        }
        return ui.scroll(col)
    }

    // ====================== керування ======================
    private fun saveControl() {
        etIp?.let { p.localIp = it.text.toString().trim() }
        etPort?.let { p.localPort = it.text.toString().trim().toIntOrNull() ?: 30000 }
    }

    private fun ctl(s: String) { runOnUiThread { tvCtl?.text = s } }

    private fun controlScreen(): ScrollView {
        val col = ui.column()
        ui.titleRow(col, "Керування", null)

        val c1 = ui.card(col, "Підключення до станції", "Керування працює лише у вашій мережі Wi-Fi")
        etIp = ui.field(c1, "IP-адреса станції", p.localIp, InputType.TYPE_CLASS_TEXT, "наприклад, 192.168.1.50")
        etPort = ui.field(c1, "Порт", p.localPort.toString(), InputType.TYPE_CLASS_NUMBER)
        tvCtl = ui.text(c1, "", 13f, ac.text, false, 8)
        ui.addButton(c1, "Знайти станцію в мережі", false) {
            ctl("Пошук…")
            runBg {
                val port = etPort?.text?.toString()?.toIntOrNull() ?: 30000
                val found = LocalApi.discover(port, 3000)
                runOnUiThread {
                    if (found.isEmpty()) ctl("Станцію не знайдено. Переконайтеся, що телефон у тій самій Wi-Fi і Open API увімкнено.")
                    else {
                        etIp?.setText(found[0].ip); p.localIp = found[0].ip
                        ctl("Знайдено: ${found[0].name} (${found[0].ip})")
                    }
                }
            }
        }
        ui.addButton(c1, "Перевірити звʼязок", false) {
            saveControl()
            ctl("Звʼязок…")
            runBg {
                try {
                    val l = LocalApi.readAll(p.localIp, p.localPort)
                    p.lastLocalRaw = l.raw
                    ctl("OK. Заряд ${l.soc?.toInt() ?: "—"}%, батарея ${Fmt.w(l.batW)}, мережа ${Fmt.w(l.gridW)}, резерв ${Fmt.w(l.backupW)}")
                } catch (e: Exception) {
                    ctl("Немає відповіді: " + (e.message ?: e.toString()))
                }
            }
        }
        ui.text(c1, "У застосунку Marstek увімкніть Open API (налаштування пристрою), оновіть прошивку до 150 і новіші. Після цього застосунок зможе брати миттєві дані локально, а віджет-кнопка керуватиме світлодіодами.",
            12f, ac.sub, false, 10)

        val c2 = ui.card(col, "Світлодіоди на панелі", null)
        val st = when (p.ledState) { 1 -> "увімкнено"; 0 -> "вимкнено"; else -> "невідомо" }
        ui.text(c2, "Останній стан: $st", 14f, ac.text, true, 6)
        ui.text(c2, "Станція не повідомляє поточний стан світлодіодів, тому показується остання відправлена команда. Для швидкого керування додайте віджет «Світлодіоди 1×1» на робочий стіл.", 12f, ac.sub, false, 4)
        ui.addButton(c2, "Увімкнути світлодіоди", true) { ledSet(true) }
        ui.addButton(c2, "Вимкнути світлодіоди", false) { ledSet(false) }

        val c3 = ui.card(col, "Глибина розряду (DOD)", "Станція не розряджатиметься нижче (100 − DOD)%")
        val lbl = ui.text(c3, "DOD: $dodValue% · резерв ${100 - dodValue}%", 15f, ac.text, true, 8)
        val sb = SeekBar(this)
        sb.max = 58
        sb.progress = dodValue - 30
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, v: Int, fromUser: Boolean) {
                dodValue = 30 + v
                lbl.text = "DOD: $dodValue% · резерв ${100 - dodValue}%"
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        c3.addView(sb, ui.lp(6))
        ui.addButton(c3, "Застосувати на станції", true) {
            saveControl()
            runBg {
                try {
                    LocalApi.dodSet(p.localIp, p.localPort, dodValue)
                    runOnUiThread { toast("DOD встановлено: $dodValue%") }
                } catch (e: Exception) {
                    runOnUiThread { toast("Не вдалося: " + (e.message ?: "станція не відповіла")) }
                }
            }
        }
        ui.addButton(c3, "Взяти резерв у розрахунках із DOD", false) {
            p.minSoc = (100 - dodValue).toDouble()
            toast("Резерв у розрахунках: ${p.minSoc.toInt()}%")
        }
        return ui.scroll(col)
    }

    private fun ledSet(on: Boolean) {
        saveControl()
        ctl("Надсилаю команду…")
        runBg {
            val err = LedControl.set(this, on)
            runOnUiThread {
                if (err == null) { toast(if (on) "Світлодіоди увімкнено" else "Світлодіоди вимкнено"); WidgetRenderer.updateAll(this); renderTab() }
                else ctl(err)
            }
        }
    }

    // ====================== налаштування ======================
    private fun saveFields() {
        etEmail?.let { p.email = it.text.toString().trim() }
        etPass?.let { p.password = it.text.toString() }
        if (etCap != null) p.capacity = num(etCap, 2.0)
        if (etReserve != null) p.minSoc = num(etReserve, 10.0)
        if (etFallback != null) p.avgW = num(etFallback, 150.0)
        if (etLow != null) p.alertLow = num(etLow, 20.0).toInt()
        if (etHigh != null) p.alertHigh = num(etHigh, 0.0).toInt()
        chkAlerts?.let { p.alertsOn = it.isChecked }
        chkFull?.let { p.alertFull = it.isChecked }
        chkOutage?.let { p.alertOutage = it.isChecked }
        etSettlement?.let { p.settlement = it.text.toString().trim() }
        spGroup?.selectedItem?.toString()?.let { p.group = it }
        spQueue?.selectedItem?.toString()?.let { p.queue = it }
        etChannel?.let {
            val v = it.text.toString().trim()
            if (Telegram.channelName(v) != Telegram.channelName(p.channel)) { p.tgEvents = ""; p.tgTitle = "" }
            p.channel = v
        }
        for ((sp, setter) in mapSpinners) {
            val v = sp.selectedItem?.toString() ?: "авто"
            setter(if (v == "авто") "" else v)
        }
    }

    private fun switchRow(parent: LinearLayout, label: String, checked: Boolean): Switch {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val t = TextView(this)
        t.text = label; t.textSize = 14f; t.setTextColor(ac.text)
        row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = Switch(this)
        sw.isChecked = checked
        row.addView(sw)
        parent.addView(row, ui.lp(8))
        return sw
    }

    private fun settingsScreen(): ScrollView {
        val c = ac
        val col = ui.column()
        val txt = InputType.TYPE_CLASS_TEXT
        val num = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL

        // --- шапка ---
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        val logo = ImageView(this)
        logo.setImageResource(R.drawable.marstek_logo)
        header.addView(logo, LinearLayout.LayoutParams(dp(48), dp(48)))
        val titles = LinearLayout(this)
        titles.orientation = LinearLayout.VERTICAL
        titles.setPadding(dp(12), 0, 0, 0)
        ui.text(titles, "Налаштування", 22f, c.text, true)
        ui.text(titles, "Marstek віджет", 12f, c.sub)
        header.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        col.addView(header, ui.lp(0))

        // --- акаунт ---
        val acc = ui.card(col, "Акаунт Marstek", "Той самий, де прив'язана станція")
        etEmail = ui.field(acc, "Email", p.email, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        etPass = ui.field(acc, "Пароль", p.password, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)

        // --- станція ---
        val st = ui.card(col, "Станція і розрахунки", "Споживання береться з даних станції. Запасне значення потрібне лише якщо даних немає взагалі")
        etCap = ui.field(st, "Ємність, кВт·год", p.capacity.toString(), num)
        etReserve = ui.field(st, "Резерв, %: до якого заряду рахувати «на скільки вистачить»", p.minSoc.toInt().toString(), num)
        etFallback = ui.field(st, "Запасне споживання, Вт", p.avgW.toInt().toString(), num)
        ui.caption(st, "Джерело даних")
        ui.chips(st, listOf("Авто", "Хмара", "Локально"), { p.sourceMode == it }) { saveFields(); p.sourceMode = it; renderTab() }
        ui.text(st, "Авто: локальні миттєві дані, якщо станція доступна у вашій Wi-Fi, інакше хмара. IP станції вказується на вкладці «Керування».", 12f, c.sub, false, 6)

        // --- привʼязка полів ---
        val devKeys = try {
            if (p.lastRaw.isNotEmpty()) {
                val d = Device(JSONObject(p.lastRaw)); d.keys().filter { d.num(it) != null }
            } else emptyList()
        } catch (e: Exception) { emptyList() }
        val mp = ui.card(col, "Привʼязка полів сервера", "Для досвідчених: якщо значення «Мережа», «Резерв» чи «Споживання» не збігаються з застосунком Marstek, оберіть потрібне поле. «авто» — розпізнавання за назвою.")
        val mapped = mutableListOf<Pair<Spinner, (String) -> Unit>>()
        fun mapRow(label: String, cur: String, setter: (String) -> Unit) {
            ui.caption(mp, label)
            val items = mutableListOf("авто")
            items.addAll(devKeys)
            if (cur.isNotEmpty() && !items.contains(cur)) items.add(cur)
            val box = ui.spinnerBox(mp, items, if (cur.isEmpty()) "авто" else cur)
            mapped.add(Pair(box.first, setter))
        }
        mapRow("Мережа, Вт (+ береться з мережі)", p.mapGrid) { p.mapGrid = it }
        mapRow("Батарея, Вт (+ заряд, − розряд)", p.mapBat) { p.mapBat = it }
        mapRow("Резерв (вихід), Вт", p.mapBackup) { p.mapBackup = it }
        mapRow("Споживання, Вт", p.mapLoad) { p.mapLoad = it }
        mapRow("Потужність заряду, Вт", p.mapCharge) { p.mapCharge = it }
        mapRow("Потужність розряду, Вт", p.mapDischarge) { p.mapDischarge = it }
        mapSpinners = mapped
        if (devKeys.isEmpty()) ui.text(mp, "Списки зʼявляться після першого завантаження даних із сервера.", 12f, c.sub, false, 6)

        // --- сповіщення ---
        val al = ui.card(col, "Сповіщення", "Перевіряються при кожному оновленні даних")
        chkAlerts = switchRow(al, "Увімкнути сповіщення", p.alertsOn)
        chkAlerts!!.setOnCheckedChangeListener { _, on ->
            if (on && Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 11)
        }
        etLow = ui.field(al, "Попередити, коли заряд нижче, %", p.alertLow.toString(), InputType.TYPE_CLASS_NUMBER)
        chkFull = switchRow(al, "Станцію заряджено", p.alertFull)
        chkOutage = switchRow(al, "Світло зникло / з'явилося (за СвітлоБотом)", p.alertOutage)
        etHigh = ui.field(al, "Попередити про споживання вище, Вт (0 = вимкнено)", p.alertHigh.toString(), InputType.TYPE_CLASS_NUMBER)

        // --- графік відключень: Київ чи область ---
        val sch = ui.card(col, "Графік відключень (для розрахунку)", "Використовується, щоб перевірити, чи вистачить заряду до кінця відключення")
        val modeRow = LinearLayout(this)
        modeRow.orientation = LinearLayout.HORIZONTAL
        modeRow.setPadding(0, dp(10), 0, 0)
        val boxKyiv = LinearLayout(this); boxKyiv.orientation = LinearLayout.VERTICAL
        val boxObl = LinearLayout(this); boxObl.orientation = LinearLayout.VERTICAL

        fun modeTile(label: String, sub: String, selected: Boolean, onClick: () -> Unit): LinearLayout {
            val t = LinearLayout(this)
            t.orientation = LinearLayout.VERTICAL
            t.gravity = Gravity.CENTER
            t.setPadding(dp(8), dp(12), dp(8), dp(12))
            t.background = if (selected) ui.rounded(c.field, 14, c.accent, 2) else ui.rounded(c.field, 14, c.stroke)
            ui.text(t, label, 15f, if (selected) c.accent else c.text, true).gravity = Gravity.CENTER
            ui.text(t, sub, 11f, c.sub).gravity = Gravity.CENTER
            t.setOnClickListener { onClick() }
            return t
        }
        val l1 = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); l1.rightMargin = dp(6)
        val l2 = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); l2.leftMargin = dp(6)
        modeRow.addView(modeTile("Київ", "Yasno", p.mode == 0) { saveFields(); p.mode = 0; p.planRaw = ""; renderTab(); loadGroups() }, l1)
        modeRow.addView(modeTile("Київська область", "ДТЕК", p.mode == 1) { saveFields(); p.mode = 1; p.planRaw = ""; renderTab(); loadQueues() }, l2)
        sch.addView(modeRow, ui.lp(0))

        ui.caption(boxKyiv, "Група зі списку Yasno")
        val gp = ui.spinnerBox(boxKyiv, groups, p.group)
        spGroup = gp.first; groupAdapter = gp.second
        tvGroupInfo = ui.text(boxKyiv, "", 13f, c.text, false, 8)
        updateGroupInfo()
        ui.caption(boxKyiv, "Або знайти за адресою")
        etStreet = ui.field(boxKyiv, "Вулиця", "", txt, "наприклад, Хрещатик")
        ui.addButton(boxKyiv, "Знайти вулицю", false, 6) { searchStreet() }
        etHouse = ui.field(boxKyiv, "Будинок", "", txt, "наприклад, 22")
        ui.addButton(boxKyiv, "Знайти будинок і визначити групу", false, 6) { searchHouse() }

        etSettlement = ui.field(boxObl, "Населений пункт", p.settlement, txt, "наприклад, Бровари")
        ui.caption(boxObl, "Черга ДТЕК")
        val qp = ui.spinnerBox(boxObl, queues, p.queue)
        spQueue = qp.first; queueAdapter = qp.second
        ui.text(boxObl, "Черга залежить від конкретної адреси, а не від населеного пункту. Перевірте свою чергу на сайті ДТЕК і оберіть її тут.", 12f, c.sub, false, 8)
        ui.addButton(boxObl, "Відкрити сайт ДТЕК", false, 8) { open(DtekPlan.SITE) }
        boxKyiv.visibility = if (p.mode == 0) View.VISIBLE else View.GONE
        boxObl.visibility = if (p.mode == 1) View.VISIBLE else View.GONE
        sch.addView(boxKyiv, ui.lp(0))
        sch.addView(boxObl, ui.lp(0))

        // --- СвітлоБот ---
        val tg = ui.card(col, "СвітлоБот (Telegram)", "Фактичні відключення з публічного каналу. Вхід в Telegram не потрібен")
        etChannel = ui.field(tg, "Посилання на канал", p.channel,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, "https://t.me/назва_каналу")

        // --- тема ---
        val th = ui.card(col, "Тема", "Застосовується і до застосунку, і до віджетів")
        val themeRow = LinearLayout(this)
        themeRow.orientation = LinearLayout.HORIZONTAL
        themeRow.setPadding(0, dp(10), 0, 0)
        fun themeTile(idx: Int, label: String, bg: Int, fg: Int, sub: Int, red: Int, green: Int): LinearLayout {
            val t = LinearLayout(this)
            t.orientation = LinearLayout.VERTICAL
            t.setPadding(dp(10), dp(10), dp(10), dp(10))
            t.background = if (p.theme == idx) ui.rounded(bg, 14, c.accent, 2) else ui.rounded(bg, 14, c.stroke)
            ui.text(t, label, 13f, fg, true)
            ui.text(t, "21:30", 11f, sub)
            val bar = LinearLayout(this)
            bar.orientation = LinearLayout.HORIZONTAL
            fun seg(color: Int, w: Float) {
                val v = View(this)
                v.setBackgroundColor(color)
                bar.addView(v, LinearLayout.LayoutParams(0, dp(6), w))
            }
            seg(green, 3f); seg(red, 2f); seg(green, 2f); seg(red, 1f)
            t.addView(bar, ui.lp(6))
            t.setOnClickListener { saveFields(); p.theme = idx; build(); WidgetRenderer.updateAll(this) }
            return t
        }
        val lg = Color.parseColor("#1FA578"); val lr = Color.parseColor("#E5484D")
        val dg = Color.parseColor("#34D399"); val dr = Color.parseColor("#F87171")
        fun tlp(i: Int): LinearLayout.LayoutParams {
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            if (i < 2) lp.rightMargin = dp(8)
            return lp
        }
        themeRow.addView(themeTile(0, "Авто", Color.parseColor("#C9CED8"), Color.parseColor("#111827"), Color.parseColor("#374151"), lr, lg), tlp(0))
        themeRow.addView(themeTile(1, "Світла", Color.parseColor("#F1F3F8"), Color.parseColor("#111827"), Color.parseColor("#6B7280"), lr, lg), tlp(1))
        themeRow.addView(themeTile(2, "Темна", Color.parseColor("#151A21"), Color.parseColor("#F3F4F6"), Color.parseColor("#9CA3AF"), dr, dg), tlp(2))
        th.addView(themeRow, ui.lp(0))

        // --- збереження ---
        col.addView(ui.button("Зберегти і оновити", true) {
            saveFields()
            p.token = ""
            tvStatus?.text = "Завантаження…"
            updateGroupInfo()
            UpdateWorker.schedule(this)
            Thread {
                try { Refresher.refresh(this) } catch (e: Exception) { }
                runOnUiThread { showInfo() }
            }.start()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(16) })

        // --- як додати ---
        val how = ui.card(col, "Як додати віджети", null)
        ui.text(how, "Утримайте палець на робочому столі → Віджети → «Marstek віджет». Доступні: «Батарея 4×1» (заряд, кВт·год, мережа/батарея/резерв, час до повного заряду або на скільки вистачить), «Графік 4×1», «Кільця 2×1» та кнопка «Світлодіоди 1×1». Дотик до віджета оновлює дані, дотик до кнопки LED перемикає світлодіоди (потрібна домашня Wi-Fi). Дані також оновлюються самі приблизно раз на 15 хвилин.",
            13f, c.sub, false, 6)

        // --- стан ---
        val stc = ui.card(col, "Стан", null)
        tvStatus = ui.text(stc, "", 13f, c.text, false, 6)
        val diag = TextView(this)
        diag.textSize = 11f; diag.setTextColor(c.sub); diag.setTextIsSelectable(true); diag.visibility = View.GONE
        tvDiag = diag
        ui.addButton(stc, "Показати діагностику", false, 8) {
            diag.visibility = if (diag.visibility == View.GONE) View.VISIBLE else View.GONE
        }
        stc.addView(diag, ui.lp(4))
        showInfo()
        return ui.scroll(col)
    }

    private fun updateGroupInfo() {
        val addr = if (p.address.isNotBlank()) "\nАдреса: ${p.address}" else ""
        tvGroupInfo?.text = "Поточна група: ${Outages.normGroup(p.group)}$addr"
    }

    private fun showInfo() {
        val q = Prefs(this)
        val cloud = if (q.sourceMode == 2) "Хмара: не використовується"
        else if (q.email.isBlank()) "Хмара: введіть логін і пароль"
        else if (q.lastError.isNotEmpty()) "Хмара: помилка — ${q.lastError}"
        else if (q.lastRaw.isNotEmpty()) "Хмара: OK" else "Хмара: ще не було запитів"
        val local = if (q.sourceMode == 1) "Локально: не використовується"
        else if (q.localIp.isBlank()) "Локально: IP не вказано (вкладка «Керування»)"
        else if (q.lastLocalErr.isNotEmpty()) "Локально: помилка — ${q.lastLocalErr}"
        else if (q.lastLocalRaw.isNotEmpty()) "Локально: OK" else "Локально: ще не було запитів"
        val where = if (q.mode == 0) "Yasno" else "ДТЕК"
        val plan = if (q.planErr.isNotEmpty()) "Графік ($where): помилка — ${q.planErr}"
        else if (q.planRaw.isNotEmpty()) "Графік ($where): OK" else "Графік ($where): ще не завантажено"
        val tg = if (q.channel.isBlank()) "СвітлоБот: канал не вказано"
        else if (q.tgErr.isNotEmpty()) "СвітлоБот: помилка — ${q.tgErr}"
        else if (q.tgEvents.isNotEmpty()) "СвітлоБот: OK (${q.tgEvents.split(";").size} подій)" else "СвітлоБот: ще не завантажено"
        tvStatus?.text = "$cloud\n$local\n$plan\n$tg"
        tvDiag?.text = q.lastRaw.take(1500) + "\n\n" + q.lastLocalRaw.take(1200)
    }

    private fun status(s: String) { runOnUiThread { tvStatus?.text = s } }

    private fun loadGroups() {
        if (p.mode != 0) return
        Thread {
            val keys = try { Outages.groupKeys() } catch (e: Exception) { null }
            runOnUiThread {
                if (keys != null && keys.isNotEmpty()) {
                    groups.clear(); groups.addAll(keys)
                    groupAdapter?.notifyDataSetChanged()
                    spGroup?.setSelection(groups.indexOf(p.group).coerceAtLeast(0))
                }
            }
        }.start()
    }

    private fun loadQueues() {
        if (p.mode != 1) return
        Thread {
            val keys = try { DtekPlan.queues() } catch (e: Exception) { null }
            runOnUiThread {
                if (keys != null && keys.isNotEmpty()) {
                    queues.clear(); queues.addAll(keys)
                    queueAdapter?.notifyDataSetChanged()
                    spQueue?.setSelection(queues.indexOf(p.queue).coerceAtLeast(0))
                }
            }
        }.start()
    }

    private fun pick(title: String, items: List<String>, onPick: (Int) -> Unit) {
        if (items.isEmpty()) { status("Нічого не знайдено"); return }
        AlertDialog.Builder(this).setTitle(title)
            .setItems(items.take(60).toTypedArray()) { _, i -> onPick(i) }.show()
    }

    private fun searchStreet() {
        val q = etStreet?.text?.toString()?.trim().orEmpty()
        if (q.length < 2) { toast("Введіть щонайменше 2 літери"); return }
        status("Пошук вулиці…")
        Thread {
            try {
                val list = YasnoAddress.streets(Outages.KYIV_REGION, Outages.KYIV_DSO, q)
                runOnUiThread {
                    pick("Оберіть вулицю", list.map { it.name }) { i ->
                        selStreet = list[i]
                        etStreet?.setText(list[i].name)
                        status("Вулицю обрано. Введіть номер будинку.")
                    }
                }
            } catch (e: Exception) {
                status("Помилка пошуку вулиці: ${e.message}")
            }
        }.start()
    }

    private fun searchHouse() {
        val st = selStreet
        if (st == null) { toast("Спершу знайдіть і оберіть вулицю"); return }
        val q = etHouse?.text?.toString()?.trim().orEmpty()
        if (q.isEmpty()) { toast("Введіть номер будинку"); return }
        status("Пошук будинку…")
        Thread {
            try {
                val list = YasnoAddress.houses(Outages.KYIV_REGION, Outages.KYIV_DSO, st.id, q)
                runOnUiThread {
                    pick("Оберіть будинок", list.map { it.name }) { i ->
                        val h = list[i]
                        etHouse?.setText(h.name)
                        status("Визначаю групу…")
                        Thread {
                            try {
                                val g = YasnoAddress.group(Outages.KYIV_REGION, Outages.KYIV_DSO, st.id, h.id)
                                runOnUiThread {
                                    setGroup(g)
                                    p.address = "${st.name}, ${h.name}"
                                    updateGroupInfo()
                                    status("Групу визначено: $g. Натисніть «Зберегти і оновити».")
                                }
                            } catch (e: Exception) {
                                status("Помилка визначення групи: ${e.message}")
                            }
                        }.start()
                    }
                }
            } catch (e: Exception) {
                status("Помилка пошуку будинку: ${e.message}")
            }
        }.start()
    }

    private fun setGroup(g: String) {
        if (!groups.contains(g)) groups.add(g)
        groupAdapter?.notifyDataSetChanged()
        spGroup?.setSelection(groups.indexOf(g).coerceAtLeast(0))
        p.group = g
    }
}
