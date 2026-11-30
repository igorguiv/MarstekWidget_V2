package com.example.marstekwidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Інтерактивний графік: торкніться і проведіть пальцем, щоб побачити значення в конкретний момент. */
class LineChartView(ctx: Context) : View(ctx) {
    class Series(val name: String, val color: Int, val xs: LongArray, val ys: DoubleArray, val unit: String)

    var series: List<Series> = emptyList()
    var style = 1                 // 0 лінія, 1 заливка, 2 сходинки
    var t0 = 0L
    var t1 = 1L
    var yMin: Double? = null
    var yMax: Double? = null
    var txtColor = Color.GRAY
    var gridColor = Color.LTGRAY
    var boxColor = Color.WHITE
    var heightDp = 220

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dens = ctx.resources.displayMetrics.density
    private var touchX = -1f

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        setMeasuredDimension(resolveSize(suggestedMinimumWidth, wSpec), (heightDp * dens).toInt())
    }

    private fun niceCeil(v: Double): Double {
        if (v <= 0) return 1.0
        val e = 10.0.pow(floor(log10(v)))
        val f = v / e
        val nf = when { f <= 1 -> 1.0; f <= 2 -> 2.0; f <= 2.5 -> 2.5; f <= 5 -> 5.0; else -> 10.0 }
        return nf * e
    }

    private fun fmtY(v: Double): String = when {
        abs(v) >= 1000 -> String.format(Locale.US, "%.1fk", v / 1000.0)
        abs(v) >= 10 || v == floor(v) -> String.format(Locale.US, "%.0f", v)
        else -> String.format(Locale.US, "%.1f", v)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val left = 44 * dens; val right = w - 10 * dens; val top = 10 * dens; val bottom = h - 26 * dens
        val plotW = right - left; val plotH = bottom - top

        var lo = Double.MAX_VALUE; var hi = -Double.MAX_VALUE
        for (s in series) for (y in s.ys) if (!y.isNaN()) { lo = min(lo, y); hi = max(hi, y) }
        if (lo > hi) { lo = 0.0; hi = 1.0 }
        var ymin = yMin ?: (if (lo < 0) -niceCeil(-lo) else 0.0)
        var ymax = yMax ?: niceCeil(max(hi, 1.0))
        if (ymax <= ymin) ymax = ymin + 1

        fun xOf(t: Long) = left + (t - t0).toFloat() / max(1L, t1 - t0) * plotW
        fun yOf(v: Double) = bottom - ((v - ymin) / (ymax - ymin)).toFloat() * plotH

        // сітка і підписи осі Y
        p.textSize = 10.5f * dens
        for (k in 0..4) {
            val v = ymin + (ymax - ymin) * k / 4
            val y = yOf(v)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f * dens; p.color = gridColor
            c.drawLine(left, y, right, y, p)
            p.style = Paint.Style.FILL; p.color = txtColor; p.textAlign = Paint.Align.RIGHT
            c.drawText(fmtY(v), left - 6 * dens, y + 4 * dens, p)
        }
        // підписи осі X
        val range = t1 - t0
        val fmt = SimpleDateFormat(if (range <= 36 * 3600_000L) "HH:mm" else "dd.MM", Locale.getDefault())
        for (k in 0..4) {
            val t = t0 + range * k / 4
            p.textAlign = when (k) { 0 -> Paint.Align.LEFT; 4 -> Paint.Align.RIGHT; else -> Paint.Align.CENTER }
            p.color = txtColor
            c.drawText(fmt.format(Date(t)), xOf(t), h - 6 * dens, p)
        }

        var any = false
        for (s in series) {
            val path = Path(); val fill = Path()
            var started = false; var lastX = 0f; var lastY = 0f; var prevT = 0L
            val base = yOf(max(0.0, ymin))
            for (i in s.xs.indices) {
                val y = s.ys[i]
                if (y.isNaN() || s.xs[i] < t0) { started = false; continue }
                any = true
                val x = xOf(s.xs[i]); val yy = yOf(y.coerceIn(ymin, ymax))
                val gap = started && s.xs[i] - prevT > 45 * 60_000L
                if (!started || gap) {
                    if (started) { fill.lineTo(lastX, base); fill.close() }
                    path.moveTo(x, yy); fill.moveTo(x, base); fill.lineTo(x, yy); started = true
                } else if (style == 2) {
                    path.lineTo(x, lastY); path.lineTo(x, yy); fill.lineTo(x, lastY); fill.lineTo(x, yy)
                } else {
                    path.lineTo(x, yy); fill.lineTo(x, yy)
                }
                lastX = x; lastY = yy; prevT = s.xs[i]
            }
            if (started) { fill.lineTo(lastX, base); fill.close() }
            if (style >= 1) {
                p.style = Paint.Style.FILL
                p.shader = LinearGradient(0f, top, 0f, bottom, (s.color and 0x00FFFFFF) or 0x66000000,
                    (s.color and 0x00FFFFFF) or 0x08000000, Shader.TileMode.CLAMP)
                c.drawPath(fill, p)
                p.shader = null
            }
            p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f * dens; p.color = s.color
            p.strokeJoin = Paint.Join.ROUND; p.strokeCap = Paint.Cap.ROUND
            c.drawPath(path, p)
        }

        if (!any) {
            p.style = Paint.Style.FILL; p.color = txtColor; p.textAlign = Paint.Align.CENTER; p.textSize = 13f * dens
            c.drawText("Немає даних за цей період", w / 2, h / 2, p)
            return
        }

        // перехрестя
        if (touchX in left..right) {
            val tt = t0 + ((touchX - left) / plotW * (t1 - t0)).toLong()
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * dens; p.color = txtColor
            c.drawLine(touchX, top, touchX, bottom, p)
            val lines = mutableListOf<Pair<String, Int>>()
            val tf = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault())
            lines.add(Pair(tf.format(Date(tt)), txtColor))
            for (s in series) {
                var bi = -1; var bd = Long.MAX_VALUE
                for (i in s.xs.indices) { val d = abs(s.xs[i] - tt); if (d < bd && !s.ys[i].isNaN()) { bd = d; bi = i } }
                if (bi >= 0 && bd < 40 * 60_000L) {
                    val yy = yOf(s.ys[bi].coerceIn(ymin, ymax))
                    p.style = Paint.Style.FILL; p.color = s.color
                    c.drawCircle(xOf(s.xs[bi]), yy, 4 * dens, p)
                    lines.add(Pair(s.name + ": " + fmtY(s.ys[bi]) + " " + s.unit, s.color))
                }
            }
            p.textSize = 11.5f * dens
            var bw = 0f
            for (l in lines) bw = max(bw, p.measureText(l.first))
            val lh = 15f * dens
            val bwp = bw + 16 * dens; val bhp = lh * lines.size + 10 * dens
            var bx = touchX + 10 * dens
            if (bx + bwp > right) bx = touchX - 10 * dens - bwp
            val by = top + 4 * dens
            p.style = Paint.Style.FILL; p.color = boxColor
            c.drawRoundRect(RectF(bx, by, bx + bwp, by + bhp), 8 * dens, 8 * dens, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f * dens; p.color = gridColor
            c.drawRoundRect(RectF(bx, by, bx + bwp, by + bhp), 8 * dens, 8 * dens, p)
            p.style = Paint.Style.FILL; p.textAlign = Paint.Align.LEFT
            lines.forEachIndexed { i, l ->
                p.color = l.second
                p.typeface = if (i == 0) Typeface.DEFAULT else Typeface.DEFAULT_BOLD
                c.drawText(l.first, bx + 8 * dens, by + 5 * dens + lh * (i + 1) - 3 * dens, p)
            }
            p.typeface = Typeface.DEFAULT
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                touchX = e.x
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touchX = -1f
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
            }
        }
        return true
    }
}

/** Стовпчики по днях: дві серії (наприклад, заряджено / віддано, кВт·год). */
class BarChartView(ctx: Context) : View(ctx) {
    class Group(val label: String, val a: Double, val b: Double)

    var groups: List<Group> = emptyList()
    var colorA = Color.GREEN
    var colorB = Color.YELLOW
    var txtColor = Color.GRAY
    var gridColor = Color.LTGRAY
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dens = ctx.resources.displayMetrics.density

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        setMeasuredDimension(resolveSize(suggestedMinimumWidth, wSpec), (200 * dens).toInt())
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val left = 36 * dens; val right = w - 8 * dens; val top = 16 * dens; val bottom = h - 24 * dens
        var mx = 0.1
        for (g in groups) mx = max(mx, max(g.a, g.b))
        val ymax = run {
            val e = 10.0.pow(floor(log10(mx))); val f = mx / e
            (when { f <= 1 -> 1.0; f <= 2 -> 2.0; f <= 5 -> 5.0; else -> 10.0 }) * e
        }
        p.textSize = 10.5f * dens
        for (k in 0..2) {
            val v = ymax * k / 2
            val y = bottom - (bottom - top) * k / 2
            p.style = Paint.Style.STROKE; p.strokeWidth = dens; p.color = gridColor
            c.drawLine(left, y, right, y, p)
            p.style = Paint.Style.FILL; p.color = txtColor; p.textAlign = Paint.Align.RIGHT
            c.drawText(String.format(Locale.US, "%.1f", v), left - 5 * dens, y + 4 * dens, p)
        }
        if (groups.isEmpty()) return
        val slot = (right - left) / groups.size
        val bw = slot * 0.3f
        groups.forEachIndexed { i, g ->
            val cx = left + slot * (i + 0.5f)
            fun bar(v: Double, x: Float, col: Int) {
                val hh = ((bottom - top) * (v / ymax)).toFloat()
                p.style = Paint.Style.FILL; p.color = col
                if (hh > 0.5f) c.drawRoundRect(RectF(x, bottom - hh, x + bw, bottom), 4 * dens, 4 * dens, p)
                if (v > 0.005) {
                    p.color = txtColor; p.textSize = 9.5f * dens; p.textAlign = Paint.Align.CENTER
                    c.drawText(String.format(Locale.US, "%.1f", v), x + bw / 2, bottom - hh - 3 * dens, p)
                }
            }
            bar(g.a, cx - bw - 1.5f * dens, colorA)
            bar(g.b, cx + 1.5f * dens, colorB)
            p.style = Paint.Style.FILL; p.color = txtColor; p.textSize = 10.5f * dens; p.textAlign = Paint.Align.CENTER
            c.drawText(g.label, cx, h - 6 * dens, p)
        }
    }
}
