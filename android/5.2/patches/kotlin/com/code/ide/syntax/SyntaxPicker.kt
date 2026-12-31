package com.code.ide.syntax

import android.app.AlertDialog
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.code.ide.ui.AppUi
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Fields
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui
import java.util.Locale

/**
 * Wybór składni pliku, a także języka snippetu i bloku: pole szukania (etykieta albo nazwa trybu), na górze [show] `top` (domyślnie „domyślne” – wg rozszerzenia pliku),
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

    fun show(context: Context, current: String?, title: String = AppUi.text(context, "syntax_change"),
             choices: List<Pair<String, String>> = SyntaxEngine.choices(context),
             top: Pair<String?, String>? = null to AppUi.text(context, "syntax_default"), pick: (String?, String) -> Unit) {
        fun dp(v: Int) = Ui.dp(context, v)

        var items: List<Item> = emptyList()
        fun rebuild(q: String) {
            val list = ArrayList<Item>()
            if (top != null && (q.isBlank() || (top.first != null && top.second.contains(q.trim(), true)))) {
                top.first?.let { list.add(Item.Header(it)) }   // „*” (wszystkie języki) we własnej sekcji
                list.add(Item.Mode(top.first, top.second))
            }
            for ((name, label) in filter(choices, q)) list.add(if (name == null) Item.Header(label) else Item.Mode(name, label))
            items = list
        }
        rebuild("")
        var dialog: AlertDialog? = null
        val adapter = object : ListRows.DialogAdapter(context) {
            override fun getCount() = items.size
            override fun isHeader(i: Int) = items[i] is Item.Header
            override fun item(i: Int): View = when (val it = items[i]) {
                is Item.Header -> ListRows.header(c, it.letter)
                is Item.Mode -> text(it.label, it.name == current)
            }.also { v -> AppUi.applyFont(v) }
        }
        val list = ListRows.dialogList(context, adapter).apply {
            isFastScrollEnabled = true
            setOnItemClickListener { _, _, i, _ ->
                val it = items[i] as? Item.Mode ?: return@setOnItemClickListener
                dialog?.dismiss(); pick(it.name, it.label)
            }
        }
        val search = Dialogs.search(context, AppUi.text(context, "syntax_search")) { rebuild(it); adapter.notifyDataSetChanged(); list.setSelection(0) }
        // pole dopiero po „Szukaj”: od razu widać więcej języków, a klawiatura nie zasłania listy
        val field = Fields.labeled(search).apply { visibility = View.GONE }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dp(24), dp(4), dp(24), dp(8)) })
            addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        dialog = Dialogs.show(AlertDialog.Builder(context)
            .setTitle(title)
            .setView(body)
            .setPositiveButton(AppUi.text(context, "find_do_find"), null)
            .setNegativeButton(AppUi.text(context, "generic_cancel"), null))
        val shown = dialog
        shown.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener { field.visibility = View.VISIBLE; Dialogs.showKeyboard(shown, search) }
        // stała wysokość okna: przy filtrowaniu lista się nie zwija, przyciski zostają w miejscu
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (context.resources.displayMetrics.heightPixels * 0.8f).toInt())
        val at = items.indexOfFirst { it is Item.Mode && it.name == current }
        if (at > 2) list.setSelection(at - 2)
    }
}
