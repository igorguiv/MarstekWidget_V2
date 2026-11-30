package com.example.marstekwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object WidgetRenderer {

    private class Snap(
        val ctx: Context, val p: Prefs, val t: WTheme, val r: Reading?, val eta: Calc.Eta?, val refreshing: Boolean
    )

    fun updateAll(ctx: Context) {
        val p = Prefs(ctx)
        val t = WTheme.resolve(ctx, p.theme)
        val r = Reading.fromJson(p.lastReading)
        val eta = if (r != null) try { Calc.eta(ctx, p, r, Refresher.currentPlan(p), Refresher.currentFact(p)) } catch (e: Exception) { null } else null
        val refreshing = p.refreshStart > 0 && System.currentTimeMillis() - p.refreshStart < 45_000L
        val s = Snap(ctx, p, t, r, eta, refreshing)

        push(ctx, WidgetBattery::class.java, true) { battery(s) }
        push(ctx, WidgetChart::class.java, true) { chart(s) }
        push(ctx, WidgetRings::class.java, true) { rings(s) }
        push(ctx, WidgetLed::class.java, false) { led(s) }
    }

    /** Звичайні віджети: дотик у будь-якому місці = оновити. LED: дотик = перемкнути світлодіоди. */
    private fun push(ctx: Context, cls: Class<out BaseWidget>, refreshOnTap: Boolean, build: () -> RemoteViews) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val ids = mgr.getAppWidgetIds(ComponentName(ctx, cls))
        if (ids.isEmpty()) return
        val v = build()
        val action = if (refreshOnTap) BaseWidget.ACTION_REFRESH else BaseWidget.ACTION_LED
        val pi = PendingIntent.getBroadcast(
            ctx, cls.name.hashCode(), Intent(ctx, cls).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        v.setOnClickPendingIntent(R.id.root, pi)
        for (id in ids) mgr.updateAppWidget(id, v)
    }

    private fun RemoteViews.t(id: Int, text: String, color: Int) {
        setTextViewText(id, text)
        setTextColor(id, color)
    }

    private fun base(s: Snap, layout: Int): RemoteViews {
        val v = RemoteViews(s.ctx.packageName, layout)
        v.setInt(R.id.root, "setBackgroundResource", s.t.bgRes)
        return v
    }

    private fun etaColor(s: Snap): Int = when (s.eta?.kind) {
        1 -> s.t.green
        2 -> s.t.amber
        else -> s.t.t1
    }

    // ---------- 4×1: батарея ----------
    private fun battery(s: Snap): RemoteViews {
        val v = base(s, R.layout.widget_battery)
        val t = s.t
        val r = s.r
        v.t(R.id.tvGridL, "Мережа", t.t2)
        v.t(R.id.tvBatL, "Батарея", t.t2)
        v.t(R.id.tvBackL, "Резерв", t.t2)
        if (r == null) {
            v.t(R.id.tvSoc, "--%", t.t1)
            v.t(R.id.tvEnergy, "", t.t2)
            v.setImageViewBitmap(R.id.ivBar, Draw.socBar(1000, 22, 0.0, t))
            v.t(R.id.tvGrid, "—", t.t1); v.t(R.id.tvBat, "—", t.t1); v.t(R.id.tvBack, "—", t.t1)
            v.t(R.id.tvEta, if (s.refreshing) "⟳ оновлення…" else (s.p.lastError.ifEmpty { "Немає даних. Відкрийте застосунок і введіть логін та пароль Marstek." }).take(110), t.t2)
            return v
        }
        v.t(R.id.tvSoc, "${r.soc.toInt()}%", t.t1)
        v.t(R.id.tvEnergy, Fmt.kwh(r.energyKwh) + " кВт·год", t.t2)
        v.setImageViewBitmap(R.id.ivBar, Draw.socBar(1000, 22, r.soc, t))
        v.t(R.id.tvGrid, Fmt.grid(r.gridW), when { (r.gridW ?: 0.0) > 10 -> t.green; (r.gridW ?: 0.0) < -10 -> t.amber; else -> t.t1 })
        v.t(R.id.tvBat, Fmt.bat(r.batW), when { r.batW > 10 -> t.green; r.batW < -10 -> t.amber; else -> t.t1 })
        v.t(R.id.tvBack, Fmt.w(r.backupW), if ((r.backupW ?: 0.0) > 10) t.amber else t.t1)
        val e = s.eta
        val text = if (s.refreshing) "⟳ оновлення…" else if (e == null) "" else e.status + " · " + e.line
        v.t(R.id.tvEta, text, etaColor(s))
        return v
    }

    // ---------- 4×1: графік ----------
    private fun chart(s: Snap): RemoteViews {
        val v = base(s, R.layout.widget_chart)
        val t = s.t
        v.t(R.id.tvTitle, "Заряд і споживання · 24 год", t.t2)
        val upd = s.r?.let { Fmt.hm(it.ts) } ?: "—"
        v.t(R.id.tvTime, if (s.refreshing) "оновлення…" else "оновлено $upd", t.t3)
        val hist = History.read(s.ctx, System.currentTimeMillis() - 24 * 3600_000L)
        v.setImageViewBitmap(R.id.ivChart, Draw.spark(1000, 190, hist, t))
        return v
    }

    // ---------- 2×1: кільця ----------
    private fun rings(s: Snap): RemoteViews {
        val v = base(s, R.layout.widget_rings)
        val t = s.t
        val r = s.r
        if (r == null) {
            v.setImageViewBitmap(R.id.ivRingL, Draw.ring(360, 0.0, t.gray, t.track, "--%", null, t))
            v.setImageViewBitmap(R.id.ivRingR, Draw.ring(360, null, t.gray, t.track, "—", null, t))
            v.t(R.id.tvCapL, "немає даних", t.t2); v.t(R.id.tvCapR, "", t.t2)
            return v
        }
        val e = s.eta
        val socColor = if (r.soc < 15) t.red else if (r.soc < 30) t.amber else t.green
        v.setImageViewBitmap(R.id.ivRingL, Draw.ring(360, r.soc / 100.0, socColor, t.track, "${r.soc.toInt()}%", Fmt.kwh(r.energyKwh) + " кВт·год", t))
        v.t(R.id.tvCapL, e?.status ?: "", t.t2)

        val mins = e?.minutes
        val big = if (mins == null) "—" else if (mins > 99 * 60) "99+" else String.format(Locale.US, "%d:%02d", mins / 60, mins % 60)
        val rc = when (e?.kind) { 1 -> t.green; 2 -> t.amber; else -> t.gray }
        v.setImageViewBitmap(R.id.ivRingR, Draw.ring(360, null, rc, t.track, big, null, t))
        v.t(R.id.tvCapR, when (e?.kind) { 1 -> "до повного"; else -> "вистачить до ${s.p.minSoc.toInt()}%" }, t.t2)
        return v
    }

    // ---------- 1×1: світлодіоди ----------
    private fun led(s: Snap): RemoteViews {
        val v = base(s, R.layout.widget_led)
        val t = s.t
        val st = s.p.ledState
        v.setImageViewResource(R.id.ivLed, if (st == 1) R.drawable.ic_led_on else R.drawable.ic_led_off)
        v.setInt(R.id.ivLed, "setColorFilter", if (st == 1) t.amber else t.t3)
        v.t(R.id.tvLed, when (st) { 1 -> "LED вкл"; 0 -> "LED викл"; else -> "LED" }, t.t2)
        return v
    }
}
