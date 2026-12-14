package com.code.ide.theme

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.code.ide.ui.AppUi

/**
 * Okno-karuzela kart motywów (kod czcionką i rozmiarem edytora): u góry nazwa karty na środku (zmienia się przy
 * przewijaniu), na dole po lewej „Aktualny”, gdy na środku jest [current], po prawej Anuluj i [pickLabel] (wybiera
 * kartę ze środka; dotknięcie karty też wybiera). Wspólne dla wyboru motywu i kopiowania motywu wbudowanego.
 */
object ThemeCarousel {
    @SuppressLint("ClickableViewAccessibility")
    fun show(a: Activity, names: List<String>, theme: (Int) -> Theme, selected: Int, current: Int?, pickLabel: String, author: (Int) -> String? = { null }, pick: (Int) -> Unit) {
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), a.resources.displayMetrics).toInt()
        val screen = a.resources.displayMetrics.widthPixels
        val cardWidth = (screen * 0.8f).toInt()
        var dialog: AlertDialog? = null
        var centered = selected
        val heading = TextView(a).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTextColor(a.getColor(AppUi.id(a, "text_primary", "color")))
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(24), dp(20), dp(24), dp(8))
        }
        val row = LinearLayout(a).apply { setPadding((screen - cardWidth) / 2, dp(8), (screen - cardWidth) / 2, dp(8)) }
        val scroll = HorizontalScrollView(a).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
        fun choose(i: Int) {
            dialog?.dismiss()
            pick(i)
        }
        for (i in names.indices) {
            val card = ThemeCard(a).bind(theme(i), names[i], i == current, showTitle = false)
            card.minimumHeight = (a.resources.displayMetrics.heightPixels * 0.42f).toInt()   // więcej miejsca na podgląd
            card.setOnClickListener { choose(i) }
            row.addView(card, LinearLayout.LayoutParams(cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { if (i > 0) marginStart = dp(12) })
        }
        fun nearest(): Int {
            val mid = scroll.scrollX + scroll.width / 2
            var best = 0; var dist = Int.MAX_VALUE
            for (i in 0 until row.childCount) {
                val c = row.getChildAt(i); val d = Math.abs(c.left + c.width / 2 - mid)
                if (d < dist) { dist = d; best = i }
            }
            return best
        }
        fun update(i: Int) {
            centered = i
            val by = author(i)
            heading.text = if (by.isNullOrEmpty()) names[i] else android.text.SpannableStringBuilder(names[i]).apply {
                val s = length
                append("\n").append(by)   // autor w drugiej linii, pod nazwą
                setSpan(android.text.style.RelativeSizeSpan(0.6f), s, length, 0)
                setSpan(android.text.style.ForegroundColorSpan(a.getColor(AppUi.id(a, "text_secondary", "color"))), s, length, 0)
            }
            dialog?.getButton(AlertDialog.BUTTON_NEUTRAL)?.visibility = if (i == current) View.VISIBLE else View.INVISIBLE
        }
        fun centerOn(i: Int, smooth: Boolean) {
            val c = row.getChildAt(i.coerceIn(0, row.childCount - 1)) ?: return
            val x = c.left - (scroll.width - c.width) / 2
            if (smooth) scroll.smoothScrollTo(x, 0) else scroll.scrollTo(x, 0)
        }
        scroll.setOnScrollChangeListener { _, _, _, _, _ -> update(nearest()) }
        // przyciąganie do najbliższej karty po puszczeniu palca
        scroll.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                scroll.post { centerOn(nearest(), true) }
            }
            false
        }
        val content = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            addView(heading)
            addView(scroll)
        }
        val b = AlertDialog.Builder(a).setView(content)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(pickLabel, null)
        if (current != null) b.setNeutralButton(AppUi.text(a, "theme_current"), null)
        val d = AppUi.show(b)
        dialog = d
        // „Aktualny” to napis, nie przycisk; przycisk główny – karta ze środka
        d.getButton(AlertDialog.BUTTON_NEUTRAL)?.apply {
            isClickable = false; isFocusable = false; background = null
            setTextColor(a.getColor(AppUi.id(a, "text_secondary", "color")))
        }
        d.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener { choose(centered) }
        // okno na całą szerokość ekranu – więcej miejsca na podgląd
        d.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        update(selected)
        scroll.post { centerOn(selected, false) }
    }
}
