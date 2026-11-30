package com.example.marstekwidget

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

object Alerts {
    private const val CH = "marstek_alerts"

    private fun allowed(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun notify(ctx: Context, id: Int, title: String, text: String) {
        if (!allowed(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CH, "Сповіщення станції", NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(ctx, CH)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify(id, n)
    }

    /** Перевіряє умови і надсилає сповіщення один раз на подію. */
    fun check(ctx: Context, p: Prefs, r: Reading, eta: Calc.Eta, fact: Telegram.Fact?) {
        if (!p.alertsOn) return
        val flags = p.alertFlags.split(",").filter { it.isNotEmpty() }.toMutableSet()
        val first = "init" !in flags
        flags.add("init")

        // низький заряд
        if (r.soc <= p.alertLow && r.chargeW <= 10) {
            if ("low" !in flags) {
                if (!first) notify(ctx, 1, "Низький заряд станції", "Заряд ${r.soc.toInt()}%. " + eta.line)
                flags.add("low")
            }
        } else if (r.soc > p.alertLow + 5 || r.chargeW > 10) flags.remove("low")

        // повний заряд
        if (p.alertFull) {
            if (r.soc >= 99) {
                if ("full" !in flags) {
                    if (!first) notify(ctx, 2, "Станцію заряджено", "Заряд ${r.soc.toInt()}%")
                    flags.add("full")
                }
            } else if (r.soc < 95) flags.remove("full")
        }

        // світло зникло/з'явилося (за СвітлоБотом)
        if (p.alertOutage && fact != null) {
            val off = !fact.onNow
            if (off && "outage" !in flags) {
                if (!first) notify(ctx, 3, "Світло зникло", "Станція: ${r.soc.toInt()}%. " + eta.line)
                flags.add("outage")
            } else if (!off && "outage" in flags) {
                if (!first) notify(ctx, 3, "Світло з'явилося", "Заряд станції ${r.soc.toInt()}%")
                flags.remove("outage")
            }
        }

        // високе споживання
        if (p.alertHigh > 0) {
            val w = maxOf(r.dischargeW, r.backupW ?: 0.0, r.loadW ?: 0.0)
            if (w > p.alertHigh) {
                if ("high" !in flags) {
                    if (!first) notify(ctx, 4, "Високе споживання", "Зараз ${w.toInt()} Вт (поріг ${p.alertHigh} Вт)")
                    flags.add("high")
                }
            } else if (w < p.alertHigh * 0.8) flags.remove("high")
        }
        p.alertFlags = flags.joinToString(",")
    }
}
