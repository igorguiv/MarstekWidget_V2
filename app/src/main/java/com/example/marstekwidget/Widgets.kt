package com.example.marstekwidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast

open class BaseWidget : AppWidgetProvider() {
    override fun onEnabled(context: Context) {
        UpdateWorker.schedule(context)
        UpdateWorker.runNow(context)
    }

    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        try { WidgetRenderer.updateAll(context) } catch (_: Exception) { }
        UpdateWorker.schedule(context)
        UpdateWorker.runNow(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            Prefs(context).refreshStart = System.currentTimeMillis()
            try { WidgetRenderer.updateAll(context) } catch (_: Exception) { }
            UpdateWorker.runNow(context)
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.example.marstekwidget.REFRESH"
        const val ACTION_LED = "com.example.marstekwidget.LED_TOGGLE"
    }
}

class WidgetBattery : BaseWidget()
class WidgetChart : BaseWidget()
class WidgetRings : BaseWidget()

/** Віджет 1×1: вмикає/вимикає світлодіоди на панелі станції. */
class WidgetLed : BaseWidget() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_LED) {
            val pending = goAsync()
            val app = context.applicationContext
            Thread {
                val err = try { LedControl.toggle(app) } catch (e: Exception) { e.message ?: "Помилка" }
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(app, err ?: if (Prefs(app).ledState == 1) "Світлодіоди увімкнено" else "Світлодіоди вимкнено", Toast.LENGTH_SHORT).show()
                }
                try { WidgetRenderer.updateAll(app) } catch (_: Exception) { }
                pending.finish()
            }.start()
        } else {
            super.onReceive(context, intent)
        }
    }
}

object LedControl {
    /** Повертає текст помилки або null, якщо все вдалося. */
    fun set(ctx: Context, on: Boolean): String? {
        val p = Prefs(ctx)
        var ip = p.localIp
        if (ip.isBlank()) {
            val found = LocalApi.discover(p.localPort, 3000)
            if (found.isEmpty()) return "Станцію не знайдено в Wi-Fi. Вкажіть її IP у застосунку (вкладка «Керування»)"
            ip = found[0].ip
            p.localIp = ip
        }
        return try {
            LocalApi.ledCtrl(ip, p.localPort, on)
            p.ledState = if (on) 1 else 0
            null
        } catch (e: Exception) {
            "Станція не відповіла: потрібна домашня Wi-Fi та увімкнений Open API"
        }
    }

    fun toggle(ctx: Context): String? {
        val p = Prefs(ctx)
        val turnOn = p.ledState == 0
        return set(ctx, turnOn)
    }
}
