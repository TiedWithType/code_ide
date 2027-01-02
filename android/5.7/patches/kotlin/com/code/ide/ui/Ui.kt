package com.code.ide.ui

import android.content.Context

/** Drobne pomocniki widoków tworzonych w kodzie. */
internal object Ui {
    /** AUD2-8: wspólny Handler wątku UI dla jednorazowych post/postDelayed (pola z removeCallbacks mają własne). */
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    fun dp(context: Context, value: Float): Int = (context.resources.displayMetrics.density * value + 0.5f).toInt()
    fun dp(context: Context, value: Int): Int = dp(context, value.toFloat())

    /** Kolor z zasobów aplikacji: accent_primary, text_primary, text_secondary, icon_normal, app_background. */
    fun color(context: Context, name: String): Int = context.getColor(AppUi.color(context, name))

    fun drawable(context: Context, name: String): Int = AppUi.id(context, name, "drawable")

    fun text(context: Context, text: CharSequence, sp: Float, bold: Boolean, color: Int) =
        android.widget.TextView(context).apply {
            this.text = text
            textSize = sp
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    /** BTN1: przycisk w jednym ze stylów [AppUi.BTN_PRIMARY] / [AppUi.BTN_DESTRUCTIVE] / [AppUi.BTN_OUTLINED] / [AppUi.BTN_TONAL]. */
    fun button(context: Context, text: CharSequence, kind: Int, click: () -> Unit) =
        button(context, text, click).also { Buttons.styleButton(it, kind) }

    fun button(context: Context, text: CharSequence, click: () -> Unit) =
        android.widget.Button(context, null, android.R.attr.borderlessButtonStyle).apply {
            this.text = text
            isAllCaps = false
            setOnClickListener { click() }
        }

    /** Zmiana tekstu pola [v] (po każdej edycji). */
    fun onText(v: android.widget.TextView, done: (android.text.Editable) -> Unit) = v.addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: android.text.Editable) = done(s)
    })
}
