package com.code.ide.ui

import android.app.Activity
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView

/** Wspólna podstawa ekranów poza edytorem: strzałka wstecz, pasek nawigacji w kolorze tła, teksty, lista wierszy [ListRows]. */
abstract class Screen : Activity() {
    /** Początek nazw tekstów ekranu, dodawany w [t]. */
    protected open val prefix = ""
    protected fun t(name: String) = AppUi.text(this, prefix + name)
    protected fun t(name: String, vararg args: Any?) = AppUi.text(this, prefix + name, *args)
    protected fun dp(v: Int) = Ui.dp(this, v)
    protected fun toast(s: String) = Notice.show(applicationContext, s)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Notice.watch(this)
        AppUi.homeBar(this)
        AppUi.applyNavigationBar(this, AppUi.screenBackground(this))
        AppUi.fitBars(this)
    }

    override fun onDestroy() { com.code.ide.extension.Extensions.unwatch(this); super.onDestroy() }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId != android.R.id.home) return super.onOptionsItemSelected(item)
        @Suppress("DEPRECATION") onBackPressed()
        return true
    }

    /** Ekran: [views] od góry, [content] na resztę wysokości. */
    protected fun page(content: View, vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        for (v in views) addView(v)
        addView(content, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    }

    /** Pole [AppUi.search] nad listą ekranu. */
    protected fun searchBar(field: EditText): View = AppUi.labeled(field, background = AppUi.screenBackground(this)).apply {
        // pole nie otwiera klawiatury przy wejściu na ekran: pierwszy fokus dostaje opakowanie
        isFocusableInTouchMode = true
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(16), dp(4), dp(16), dp(12)) }
    }

    // --- lista wierszy ----------------------------------------------------------------------------------------

    protected val list by lazy { LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } }
    protected fun showList() = setContentView(ScrollView(this).apply { addView(list) })

    /** Karty i czcionka, po zbudowaniu listy. */
    protected fun styleList() { ListRows.cards(list); AppUi.applyFont(list) }
    protected fun header(key: String) = list.addView(ListRows.header(this, t(key)))
    protected fun row(icon: String?, title: String, sub: String?, widget: View? = null, click: (() -> Unit)? = null) =
        ListRows.row(this, icon, title, sub, widget, click = click).also { list.addView(it.view) }
}
