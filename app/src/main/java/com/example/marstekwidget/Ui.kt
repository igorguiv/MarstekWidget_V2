package com.example.marstekwidget

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView

class AC(val dark: Boolean) {
    val bg = Color.parseColor(if (dark) "#0F1319" else "#F4F6FA")
    val card = Color.parseColor(if (dark) "#1A212B" else "#FFFFFF")
    val text = Color.parseColor(if (dark) "#F3F4F6" else "#111827")
    val sub = Color.parseColor(if (dark) "#9CA3AF" else "#6B7280")
    val accent = Color.parseColor(if (dark) "#3B82F6" else "#2563EB")
    val field = Color.parseColor(if (dark) "#11161D" else "#F1F3F8")
    val stroke = Color.parseColor(if (dark) "#2A323D" else "#E5E7EB")
    val green = Color.parseColor(if (dark) "#34D399" else "#1FA578")
    val red = Color.parseColor(if (dark) "#F87171" else "#E5484D")
    val amber = Color.parseColor(if (dark) "#FBBF24" else "#B45309")
    val blue = Color.parseColor(if (dark) "#60A5FA" else "#2563EB")
    val purple = Color.parseColor(if (dark) "#A78BFA" else "#7C3AED")
    val teal = Color.parseColor(if (dark) "#2DD4BF" else "#0D9488")
}

/** Невеликий набір будівельних блоків для екранів, що будуються програмно. */
class Ui(val act: Activity, val c: AC) {
    val match = ViewGroup.LayoutParams.MATCH_PARENT
    val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    fun dp(x: Int) = (x * act.resources.displayMetrics.density).toInt()

    fun rounded(color: Int, radiusDp: Int, stroke: Int? = null, strokeDp: Int = 1): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) g.setStroke(dp(strokeDp), stroke)
        return g
    }

    fun lp(top: Int = 0): LinearLayout.LayoutParams {
        val l = LinearLayout.LayoutParams(match, wrap)
        l.topMargin = dp(top)
        return l
    }

    fun column(): LinearLayout {
        val l = LinearLayout(act)
        l.orientation = LinearLayout.VERTICAL
        l.setPadding(dp(16), dp(26), dp(16), dp(40))
        return l
    }

    fun scroll(col: View): ScrollView {
        val s = ScrollView(act)
        s.addView(col)
        return s
    }

    fun text(parent: LinearLayout, s: CharSequence, size: Float, color: Int, bold: Boolean = false, top: Int = 0): TextView {
        val t = TextView(act)
        t.text = s
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        parent.addView(t, lp(top))
        return t
    }

    fun card(parent: LinearLayout, title: String, hint: String?): LinearLayout {
        val l = LinearLayout(act)
        l.orientation = LinearLayout.VERTICAL
        l.background = rounded(c.card, 18, c.stroke)
        l.setPadding(dp(14), dp(14), dp(14), dp(14))
        if (title.isNotEmpty()) {
            val tt = TextView(act)
            tt.text = title; tt.textSize = 15f; tt.typeface = Typeface.DEFAULT_BOLD; tt.setTextColor(c.text)
            l.addView(tt)
        }
        if (hint != null && hint.isNotEmpty()) {
            val h = TextView(act)
            h.text = hint; h.textSize = 12f; h.setTextColor(c.sub)
            l.addView(h)
        }
        parent.addView(l, lp(12))
        return l
    }

    fun titleRow(parent: LinearLayout, title: String, onRefresh: (() -> Unit)?) {
        val row = LinearLayout(act)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val t = TextView(act)
        t.text = title; t.textSize = 22f; t.typeface = Typeface.DEFAULT_BOLD; t.setTextColor(c.text)
        row.addView(t, LinearLayout.LayoutParams(0, wrap, 1f))
        if (onRefresh != null) {
            val b = TextView(act)
            b.text = "⟳ Оновити"
            b.textSize = 14f
            b.setTextColor(c.accent)
            b.typeface = Typeface.DEFAULT_BOLD
            b.setPadding(dp(14), dp(10), dp(14), dp(10))
            b.background = rounded(c.card, 18, c.stroke)
            b.setOnClickListener { onRefresh() }
            row.addView(b)
        }
        parent.addView(row, lp(0))
    }

    fun caption(parent: LinearLayout, s: String) {
        val t = TextView(act)
        t.text = s; t.textSize = 12f; t.setTextColor(c.sub); t.setPadding(0, dp(10), 0, dp(4))
        parent.addView(t)
    }

    fun field(parent: LinearLayout, label: String, value: String, type: Int, hintText: String = ""): EditText {
        caption(parent, label)
        val e = EditText(act)
        e.setSingleLine()
        e.inputType = type
        e.setText(value)
        e.hint = hintText
        e.textSize = 15f
        e.setTextColor(c.text)
        e.setHintTextColor(c.sub)
        e.background = rounded(c.field, 12, c.stroke)
        e.setPadding(dp(12), dp(10), dp(12), dp(10))
        parent.addView(e, lp(0))
        return e
    }

    fun button(label: String, primary: Boolean, onClick: () -> Unit): Button {
        val b = Button(act)
        b.text = label
        b.isAllCaps = false
        b.textSize = 15f
        b.setTextColor(if (primary) Color.WHITE else c.text)
        b.background = rounded(if (primary) c.accent else c.field, 14, if (primary) null else c.stroke)
        b.setOnClickListener { onClick() }
        return b
    }

    fun addButton(parent: LinearLayout, label: String, primary: Boolean, top: Int = 8, onClick: () -> Unit) {
        parent.addView(button(label, primary, onClick), lp(top))
    }

    fun spinnerBox(parent: LinearLayout, items: MutableList<String>, selected: String): Pair<Spinner, ArrayAdapter<String>> {
        val box = LinearLayout(act)
        box.background = rounded(c.field, 12, c.stroke)
        box.setPadding(dp(6), dp(2), dp(6), dp(2))
        val sp = Spinner(act)
        val ad = object : ArrayAdapter<String>(act, android.R.layout.simple_spinner_item, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent)
                (v as TextView).setTextColor(c.text)
                return v
            }
        }
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        sp.adapter = ad
        sp.setSelection(items.indexOf(selected).coerceAtLeast(0))
        box.addView(sp, lp(0))
        parent.addView(box, lp(0))
        return Pair(sp, ad)
    }

    fun image(parent: LinearLayout, bmp: Bitmap, top: Int = 6): ImageView {
        val iv = ImageView(act)
        iv.setImageBitmap(bmp)
        iv.adjustViewBounds = true
        iv.scaleType = ImageView.ScaleType.FIT_XY
        parent.addView(iv, lp(top))
        return iv
    }

    fun divider(parent: LinearLayout) {
        val v = View(act)
        v.setBackgroundColor(c.stroke)
        parent.addView(v, LinearLayout.LayoutParams(match, dp(1)).apply { topMargin = dp(12); bottomMargin = dp(2) })
    }

    /** Ряд «чипів»: isOn показує, чи чип увімкнений; onClick викликається при натисканні. */
    fun chips(parent: LinearLayout, labels: List<String>, isOn: (Int) -> Boolean, onClick: (Int) -> Unit) {
        val rows = LinearLayout(act)
        rows.orientation = LinearLayout.VERTICAL
        var row: LinearLayout? = null
        labels.forEachIndexed { i, s ->
            if (i % 4 == 0) {
                row = LinearLayout(act)
                row!!.orientation = LinearLayout.HORIZONTAL
                rows.addView(row, lp(if (i == 0) 0 else 6))
            }
            val on = isOn(i)
            val t = TextView(act)
            t.text = s
            t.textSize = 13f
            t.gravity = Gravity.CENTER
            t.setPadding(dp(6), dp(9), dp(6), dp(9))
            t.setTextColor(if (on) Color.WHITE else c.text)
            t.typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            t.background = if (on) rounded(c.accent, 12) else rounded(c.field, 12, c.stroke)
            t.setOnClickListener { onClick(i) }
            val l = LinearLayout.LayoutParams(0, wrap, 1f)
            l.rightMargin = dp(6)
            row!!.addView(t, l)
        }
        parent.addView(rows, lp(8))
    }

    /** Сітка плиток по дві в ряд: (назва, значення, колір значення). */
    fun tiles(parent: LinearLayout, items: List<Triple<String, String, Int>>) {
        var i = 0
        while (i < items.size) {
            val row = LinearLayout(act)
            row.orientation = LinearLayout.HORIZONTAL
            for (k in 0..1) {
                val it = items.getOrNull(i + k)
                val box = LinearLayout(act)
                box.orientation = LinearLayout.VERTICAL
                if (it != null) {
                    box.background = rounded(c.field, 12, c.stroke)
                    box.setPadding(dp(12), dp(10), dp(12), dp(10))
                    val a = TextView(act); a.text = it.first; a.textSize = 11f; a.setTextColor(c.sub)
                    val b = TextView(act); b.text = it.second; b.textSize = 17f; b.typeface = Typeface.DEFAULT_BOLD; b.setTextColor(it.third)
                    box.addView(a); box.addView(b)
                }
                val l = LinearLayout.LayoutParams(0, wrap, 1f)
                if (k == 0) l.rightMargin = dp(4) else l.leftMargin = dp(4)
                row.addView(box, l)
            }
            parent.addView(row, lp(8))
            i += 2
        }
    }

    fun kv(parent: LinearLayout, key: String, value: String) {
        val row = LinearLayout(act)
        row.orientation = LinearLayout.HORIZONTAL
        val a = TextView(act); a.text = key; a.textSize = 12f; a.setTextColor(c.sub)
        val b = TextView(act); b.text = value; b.textSize = 12f; b.setTextColor(c.text); b.gravity = Gravity.END
        row.addView(a, LinearLayout.LayoutParams(0, wrap, 1f))
        row.addView(b, LinearLayout.LayoutParams(0, wrap, 1f))
        parent.addView(row, lp(3))
    }
}
