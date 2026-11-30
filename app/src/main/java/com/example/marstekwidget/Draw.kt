package com.example.marstekwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Draw {

    fun ring(size: Int, frac: Double?, color: Int, track: Int, big: String, small: String?, t: WTheme): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val stroke = size * 0.085f
        val inset = stroke / 2 + 2f
        val rect = RectF(inset, inset, size - inset, size - inset)
        p.style = Paint.Style.STROKE
        p.strokeWidth = stroke
        p.strokeCap = Paint.Cap.ROUND
        p.color = track
        c.drawArc(rect, 0f, 360f, false, p)
        p.color = color
        if (frac == null) c.drawArc(rect, 0f, 360f, false, p)
        else if (frac > 0.0) c.drawArc(rect, -90f, (360.0 * frac.coerceIn(0.0, 1.0)).toFloat(), false, p)
        p.style = Paint.Style.FILL
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.DEFAULT_BOLD
        p.color = t.t1
        p.textSize = size * 0.24f
        val cx = size / 2f
        if (small != null) {
            c.drawText(big, cx, size * 0.50f, p)
            p.typeface = Typeface.DEFAULT
            p.textSize = size * 0.105f
            p.color = t.t2
            c.drawText(small, cx, size * 0.65f, p)
        } else {
            c.drawText(big, cx, size * 0.585f, p)
        }
        return bmp
    }

    fun socBar(w: Int, h: Int, soc: Double, t: WTheme): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = t.track
        c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), h / 2f, h / 2f, p)
        val fw = (w * soc.coerceIn(0.0, 100.0) / 100.0).toFloat()
        if (fw > 0f) {
            p.color = when {
                soc < 15 -> t.red
                soc < 30 -> t.amber
                else -> t.green
            }
            c.drawRoundRect(RectF(0f, 0f, maxOf(fw, h.toFloat()), h.toFloat()), h / 2f, h / 2f, p)
        }
        return bmp
    }

    /** Міні-графік для віджета: SOC (лінія) і споживання (заливка) за останні 24 години. */
    fun spark(w: Int, h: Int, hist: List<History.S>, t: WTheme): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val left = 64f; val right = w - 8f; val top = 28f; val bottom = h - 34f
        val plotW = right - left; val plotH = bottom - top
        val now = System.currentTimeMillis()
        val winMs = 24 * 3600_000L
        val start = now - winMs
        fun xOf(ms: Long) = left + (ms - start).toFloat() / winMs * plotW

        p.textSize = 22f
        // сітка + підписи SOC
        for (v in listOf(0, 50, 100)) {
            val y = bottom - plotH * v / 100f
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = t.track
            c.drawLine(left, y, right, y, p)
            p.style = Paint.Style.FILL; p.color = t.t3; p.textAlign = Paint.Align.RIGHT
            c.drawText("$v%", left - 8f, y + 8f, p)
        }
        p.textAlign = Paint.Align.LEFT; c.drawText("−24 год", left, h - 6f, p)
        p.textAlign = Paint.Align.CENTER; c.drawText("−12", left + plotW / 2, h - 6f, p)
        p.textAlign = Paint.Align.RIGHT; c.drawText("зараз", right, h - 6f, p)

        // легенда
        p.textAlign = Paint.Align.LEFT; p.color = t.green; c.drawText("● заряд, %", left, 20f, p)
        p.color = t.amber; c.drawText("● споживання", left + 230f, 20f, p)

        val pts = hist.filter { it.ts >= start && !it.soc.isNaN() }
        if (pts.size < 2) {
            p.color = t.t2; p.textAlign = Paint.Align.CENTER; p.textSize = 26f
            c.drawText("дані накопичуються…", left + plotW / 2, top + plotH / 2, p)
            return bmp
        }
        // споживання (праворуч, масштаб за максимумом)
        val maxW = maxOf(300.0, pts.maxOf { it.consumptionW })
        val area = Path()
        area.moveTo(xOf(pts.first().ts), bottom)
        for (s in pts) area.lineTo(xOf(s.ts), bottom - (plotH * (s.consumptionW / maxW)).toFloat())
        area.lineTo(xOf(pts.last().ts), bottom); area.close()
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, top, 0f, bottom, (t.amber and 0x00FFFFFF) or 0x77000000, (t.amber and 0x00FFFFFF) or 0x10000000, Shader.TileMode.CLAMP)
        c.drawPath(area, p)
        p.shader = null
        p.textAlign = Paint.Align.RIGHT; p.color = t.amber; p.textSize = 20f
        c.drawText("${maxW.toInt()} Вт", right, top + 4f, p)

        // SOC
        val line = Path()
        pts.forEachIndexed { i, s ->
            val x = xOf(s.ts); val y = bottom - plotH * (s.soc.coerceIn(0.0, 100.0) / 100f).toFloat()
            if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.color = t.green; p.strokeJoin = Paint.Join.ROUND
        c.drawPath(line, p)
        return bmp
    }

    /** Схема потоків: Мережа → Станція → Резерв, з потужностями. */
    fun flow(w: Int, h: Int, r: Reading, t: WTheme): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val cy = h * 0.42f
        val x1 = w * 0.14f; val x2 = w * 0.5f; val x3 = w * 0.86f
        val rn = h * 0.2f

        fun node(cx: Float, title: String, value: String, color: Int) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 9f; p.color = color
            c.drawCircle(cx, cy, rn, p)
            p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER
            p.typeface = Typeface.DEFAULT_BOLD; p.color = t.t1; p.textSize = h * 0.095f
            c.drawText(value, cx, cy + h * 0.035f, p)
            p.typeface = Typeface.DEFAULT; p.color = t.t2; p.textSize = h * 0.075f
            c.drawText(title, cx, cy + rn + h * 0.12f, p)
        }

        fun arrow(xa: Float, xb: Float, color: Int) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 9f; p.color = color; p.strokeCap = Paint.Cap.ROUND
            val dir = if (xb > xa) 1f else -1f
            c.drawLine(xa, cy, xb - dir * 20f, cy, p)
            p.style = Paint.Style.FILL
            val tri = Path()
            tri.moveTo(xb, cy); tri.lineTo(xb - dir * 34f, cy - 20f); tri.lineTo(xb - dir * 34f, cy + 20f); tri.close()
            c.drawPath(tri, p)
        }

        val g = r.gridW
        val gColor = when { g == null -> t.gray; g > 10 -> t.green; g < -10 -> t.amber; else -> t.gray }
        node(x1, "Мережа", Fmt.grid(g), gColor)
        val b = r.backupW
        node(x3, "Резерв", Fmt.w(b), if (b != null && b > 10) t.amber else t.gray)

        // станція
        val sw = w * 0.2f; val sh = h * 0.5f
        val rect = RectF(x2 - sw / 2, cy - sh / 2, x2 + sw / 2, cy + sh / 2)
        p.style = Paint.Style.FILL; p.color = t.track
        c.drawRoundRect(rect, 30f, 30f, p)
        val fill = RectF(rect.left, rect.bottom - rect.height() * (r.soc / 100.0).coerceIn(0.0, 1.0).toFloat(), rect.right, rect.bottom)
        p.color = if (r.soc < 15) t.red else if (r.soc < 30) t.amber else t.green
        p.alpha = 150
        c.save(); c.clipRect(fill); c.drawRoundRect(rect, 30f, 30f, p); c.restore()
        p.alpha = 255
        p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD; p.color = t.t1; p.textSize = h * 0.12f
        c.drawText("${r.soc.toInt()}%", x2, cy + h * 0.02f, p)
        p.typeface = Typeface.DEFAULT; p.color = t.t2; p.textSize = h * 0.07f
        c.drawText("${Fmt.kwh(r.energyKwh)} кВт·год", x2, cy + h * 0.1f, p)

        // стрілки
        if (g != null && g > 10) arrow(x1 + rn + 12f, x2 - sw / 2 - 12f, t.green)
        else if (g != null && g < -10) arrow(x2 - sw / 2 - 12f, x1 + rn + 12f, t.amber)
        if (b != null && b > 10) arrow(x2 + sw / 2 + 12f, x3 - rn - 12f, t.amber)

        // батарея під станцією
        p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = h * 0.085f
        val bt = when {
            r.chargeW > 10 -> "▲ заряд " + r.chargeW.toInt() + " Вт"
            r.dischargeW > 10 -> "▼ розряд " + r.dischargeW.toInt() + " Вт"
            else -> "батарея: спокій"
        }
        p.color = when { r.chargeW > 10 -> t.green; r.dischargeW > 10 -> t.amber; else -> t.t2 }
        c.drawText(bt, x2, h * 0.93f, p)
        return bmp
    }
}
