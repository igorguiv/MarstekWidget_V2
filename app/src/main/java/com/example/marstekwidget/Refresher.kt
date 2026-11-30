package com.example.marstekwidget

import android.content.Context
import org.json.JSONObject

object Refresher {

    fun currentPlan(p: Prefs): Plan? = Calc.plan(p)
    fun currentFact(p: Prefs): Telegram.Fact? = Calc.fact(p)

    /** Мережеві запити + оновлення всіх віджетів. Викликати НЕ з головного потоку. */
    @Synchronized
    fun refresh(ctx: Context) {
        val p = Prefs(ctx)
        val now = System.currentTimeMillis()

        // --- хмара Marstek ---
        var dev: Device? = null
        var cloudFresh = false
        if (p.sourceMode != 2 && p.email.isNotBlank() && p.password.isNotBlank()) {
            try {
                val list = try {
                    if (p.token.isBlank()) error("no token")
                    MarstekApi.fetchDevices(p.email, p.token)
                } catch (e: Exception) {
                    p.token = MarstekApi.login(p.email, p.password)
                    MarstekApi.fetchDevices(p.email, p.token)
                }
                dev = MarstekApi.pick(list)
                if (dev != null) {
                    p.lastRaw = dev.raw.toString()
                    p.lastOk = now
                    cloudFresh = true
                }
                p.lastError = ""
            } catch (e: Exception) {
                p.lastError = e.message ?: e.toString()
            }
        }
        if (dev == null && p.sourceMode != 2 && p.lastRaw.isNotEmpty()) {
            dev = try { Device(JSONObject(p.lastRaw)) } catch (e: Exception) { null }
        }

        // --- локальний API ---
        var loc: LocalApi.Local? = null
        if (p.sourceMode != 1 && p.localIp.isNotBlank()) {
            try {
                loc = LocalApi.readAll(p.localIp, p.localPort)
                p.lastLocalRaw = loc.raw
                p.lastLocalErr = ""
            } catch (e: Exception) {
                p.lastLocalErr = e.message ?: e.toString()
            }
        }
        val fresh = cloudFresh || loc != null

        val reading = Reading.build(p, dev, loc, if (fresh) now else p.lastOk)
        if (reading != null) {
            p.lastReading = reading.toJson()
            if (fresh) History.append(ctx, reading)
        }

        // --- графік відключень і СвітлоБот (для розрахунку) ---
        try {
            p.planRaw = if (p.mode == 0) Outages.fetch(p.group) else DtekPlan.fetch(p.queue)
            p.planErr = ""
        } catch (e: Exception) {
            p.planErr = e.message ?: e.toString()
        }
        if (p.channel.isNotBlank()) {
            try {
                val r = Telegram.fetch(p.channel)
                if (r.title.isNotBlank()) p.tgTitle = r.title
                p.tgEvents = Telegram.serialize(Telegram.merge(Telegram.deserialize(p.tgEvents), r.events, now))
                p.tgErr = if (r.events.isEmpty()) "У каналі не знайдено повідомлень про світло" else ""
            } catch (e: Exception) {
                p.tgErr = e.message ?: e.toString()
            }
        }

        // --- сповіщення ---
        if (reading != null && fresh) {
            try {
                val plan = Calc.plan(p)
                val fact = Calc.fact(p)
                Alerts.check(ctx, p, reading, Calc.eta(ctx, p, reading, plan, fact), fact)
            } catch (e: Exception) { }
        }

        p.refreshStart = 0L
        WidgetRenderer.updateAll(ctx)
    }
}
