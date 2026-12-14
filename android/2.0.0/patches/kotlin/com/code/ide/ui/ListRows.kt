package com.code.ide.ui

import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Wspólne wiersze list ekranów ustawień (Ustawienia, Pamięć i SAF, listy snippetów): nagłówek sekcji 13 sp w akcencie,
 * notatka 13 sp, wiersz 64 dp z ikoną 24 dp, tytułem 16 sp i opisem 13 sp – te same marginesy wszędzie.
 */
object ListRows {
    class Row(val view: LinearLayout, val title: TextView, val sub: TextView)

    @JvmStatic
    fun color(c: Context, name: String, attr: Int): Int {
        val id = AppUi.id(c, name, "color")
        if (id != 0) return c.getColor(id)
        val a = c.obtainStyledAttributes(intArrayOf(attr))
        return try { a.getColor(0, 0xFF888888.toInt()) } finally { a.recycle() }
    }

    private fun dp(c: Context, v: Int) = (c.resources.displayMetrics.density * v + 0.5f).toInt()

    @JvmStatic
    fun header(c: Context, text: CharSequence): TextView = TextView(c).apply {
        this.text = text
        textSize = 13f
        setTextColor(color(c, "accent_primary", android.R.attr.colorAccent))
        setPadding(dp(c, 16), dp(c, 20), dp(c, 16), dp(c, 6))
    }

    @JvmStatic
    fun note(c: Context, text: CharSequence): TextView = TextView(c).apply {
        this.text = text
        textSize = 13f
        setTextColor(color(c, "text_secondary", android.R.attr.textColorSecondary))
        setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8))
    }

    /**
     * Wiersz: ikona (nazwa drawable, opcjonalna), tytuł, opis (ukryty, gdy pusty), widżet z prawej (przełącznik,
     * lista, przycisk). [click] = null: wiersz bez tła dotyku (np. w ListView, która ma własny selektor).
     */
    @JvmStatic
    fun row(c: Context, icon: String?, title: CharSequence, sub: CharSequence?, widget: View? = null,
            endPadding: Int = 16, click: (() -> Unit)? = null): Row {
        val line = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(c, 64)
            setPadding(dp(c, 16), dp(c, 8), dp(c, endPadding), dp(c, 8))
            if (click != null) {
                val a = c.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
                background = a.getDrawable(0); a.recycle()
                setOnClickListener { if (isEnabled) click() }
            }
        }
        val secondary = color(c, "text_secondary", android.R.attr.textColorSecondary)
        val res = icon?.let { AppUi.id(c, it, "drawable") } ?: 0
        if (res != 0) line.addView(ImageView(c).apply {
            setImageResource(res)
            imageTintList = ColorStateList.valueOf(secondary)
        }, LinearLayout.LayoutParams(dp(c, 24), dp(c, 24)).apply { marginEnd = dp(c, 24) })
        val texts = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val titleView = TextView(c).apply {
            text = title; textSize = 16f
            setTextColor(color(c, "text_primary", android.R.attr.textColorPrimary))
        }
        texts.addView(titleView)
        val subView = TextView(c).apply {
            text = sub; textSize = 13f
            setTextColor(secondary)
            visibility = if (sub.isNullOrEmpty()) View.GONE else View.VISIBLE
        }
        texts.addView(subView)
        line.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (widget != null) line.addView(widget, (widget.layoutParams as? LinearLayout.LayoutParams)
            ?: LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = dp(c, 16) })
        return Row(line, titleView, subView)
    }
}
