package com.code.ide.editor

import android.app.AlertDialog
import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.code.ide.compat.AppUi
import com.code.ide.theme.Theme
import java.util.Locale

/**
 * Wybór składni: pole szukania (etykieta albo nazwa trybu), na górze „domyślne” (wg rozszerzenia pliku),
 * dalej tryby z etykietami z katalogu, w sekcjach wg pierwszej litery; bieżący tryb w kolorze akcentu.
 * [pick] dostaje nazwę trybu (null = domyślne) i etykietę.
 */
object SyntaxPicker {
    private sealed class Item {
        class Header(val letter: String) : Item()
        class Mode(val name: String?, val label: String) : Item()
    }

    /** Sekcja etykiety: pierwsza litera (bez wiodącej kropki), cyfry i inne znaki = „#”. */
    @JvmStatic
    fun section(label: String): String {
        val c = label.trimStart('.').firstOrNull() ?: return "#"
        return if (c.isLetter()) c.uppercaseChar().toString() else "#"
    }

    /** Lista z nagłówkami dla zapytania [query] (bez rozróżniania wielkości liter, po etykiecie i nazwie trybu). */
    @JvmStatic
    fun filter(choices: List<Pair<String, String>>, query: String): List<Pair<String?, String>> {
        val q = query.trim().lowercase(Locale.ROOT)
        val out = ArrayList<Pair<String?, String>>()
        var last: String? = null
        for ((name, label) in choices) {
            if (q.isNotEmpty() && !label.lowercase(Locale.ROOT).contains(q) && !name.contains(q)) continue
            val s = section(label)
            if (s != last) { out.add(null to s); last = s }
            out.add(name to label)
        }
        return out
    }

    @JvmStatic
    fun show(context: Context, current: String?, pick: (String?, String) -> Unit) {
        val choices = Theme.syntaxChoices(context)
        val defaultLabel = AppUi.text(context, "syntax_default")
        fun dp(v: Int) = (context.resources.displayMetrics.density * v + 0.5f).toInt()
        fun color(name: String) = AppUi.id(context, name, "color").let { if (it != 0) context.getColor(it) else android.graphics.Color.GRAY }
        val primary = color("text_primary"); val accent = color("accent_primary")

        var items: List<Item> = emptyList()
        fun rebuild(q: String) {
            val list = ArrayList<Item>()
            if (q.isBlank()) list.add(Item.Mode(null, defaultLabel))
            for ((name, label) in filter(choices, q)) list.add(if (name == null) Item.Header(label) else Item.Mode(name, label))
            items = list
        }
        rebuild("")
        var dialog: AlertDialog? = null
        val adapter = object : BaseAdapter() {
            override fun getCount() = items.size
            override fun getItem(i: Int) = items[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getViewTypeCount() = 2
            override fun getItemViewType(i: Int) = if (items[i] is Item.Header) 0 else 1
            override fun isEnabled(i: Int) = items[i] is Item.Mode
            override fun getView(i: Int, convert: View?, parent: ViewGroup): View {
                val tv = convert as? TextView ?: TextView(context)
                when (val it = items[i]) {
                    is Item.Header -> tv.apply {
                        text = it.letter; textSize = 13f; setTextColor(accent)
                        setPadding(dp(24), dp(14), dp(24), dp(4)); minHeight = 0
                    }
                    is Item.Mode -> tv.apply {
                        text = it.label; textSize = 16f
                        val sel = it.name == current
                        setTextColor(if (sel) accent else primary)
                        setTypeface(null, if (sel) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                        gravity = Gravity.CENTER_VERTICAL; minHeight = dp(48)
                        setPadding(dp(24), dp(4), dp(24), dp(4))
                    }
                }
                return tv
            }
        }
        val list = ListView(context).apply {
            this.adapter = adapter
            divider = null
            isFastScrollEnabled = true
            setOnItemClickListener { _, _, i, _ ->
                val it = items[i] as? Item.Mode ?: return@setOnItemClickListener
                dialog?.dismiss(); pick(it.name, it.label)
            }
        }
        val search = EditText(context).apply {
            hint = AppUi.text(context, "syntax_search")
            isSingleLine = true
            AppUi.outlinedField(this)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { rebuild(s?.toString() ?: ""); adapter.notifyDataSetChanged(); list.setSelection(0) }
            })
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dp(24), dp(4), dp(24), dp(8)) })
            addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        dialog = AppUi.show(AlertDialog.Builder(context)
            .setTitle(AppUi.text(context, "syntax_change"))
            .setView(body)
            .setNegativeButton(AppUi.text(context, "generic_cancel"), null))
        // stała wysokość okna: przy filtrowaniu lista się nie zwija, przycisk Anuluj zostaje w miejscu
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (context.resources.displayMetrics.heightPixels * 0.8f).toInt())
        val at = items.indexOfFirst { it is Item.Mode && it.name == current }
        if (at > 2) list.setSelection(at - 2)
    }
}
