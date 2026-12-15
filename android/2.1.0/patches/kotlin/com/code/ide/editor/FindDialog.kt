package com.code.ide.editor

import com.code.ide.CodeActivity
import android.app.AlertDialog
import android.preference.PreferenceManager
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.Toast
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui

/**
 * Szukaj i zamień: okno dialogowe z polami „Wzorzec” i „Zamień na” (etykieta na ramce) oraz przełącznikami jak w Ustawieniach:
 * wyrażenie regularne (domyślnie włączone), ignoruj wielkość liter, zastąp wszystkie.
 * „Szukaj” ustawia kursor na pierwszym wystąpieniu (kolejne zatwierdzenie idzie do następnego, z zawijaniem);
 * „Zamień” podmienia następne trafienie albo – z przełącznikiem „Zastąp wszystkie” – wszystkie, jako jedną zmianę do cofnięcia.
 * Ustawienia i ostatnie zapytanie są pamiętane. Skrót „Szukaj dalej” – [again]. Logika: [SearchReplace].
 */
object FindDialog {
    private const val QUERY = "find_query"
    private const val WITH = "find_replace_with"
    private const val REGEX = "find_regex"
    private const val CASE = "find_ignore_case"
    private const val ALL = "find_replace_all"

    private fun prefs(a: CodeActivity) = PreferenceManager.getDefaultSharedPreferences(a.applicationContext)

    private fun switch(a: CodeActivity, label: String, on: Boolean) = Switch(a).apply {
        text = label
        isChecked = on
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
        setTextColor(Ui.appColor(a, "text_primary", 0xFFEEEEFF.toInt()))
        minHeight = Ui.dp(a, 44)
    }

    private fun field(a: CodeActivity, label: String, value: String?, search: Boolean) = EditText(a).apply {
        setSingleLine()
        setText(value)
        setSelectAllOnFocus(true)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = (if (search) EditorInfo.IME_ACTION_NEXT else EditorInfo.IME_ACTION_DONE) or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO   // bez podpowiedzi „silne hasło”
        hint = label
    }

    @JvmStatic
    fun show(a: CodeActivity) {
        val p = prefs(a)
        val query = field(a, AppUi.text(a, "find_pattern"), p.getString(QUERY, ""), true)
        val with = field(a, AppUi.text(a, "find_replace_with"), p.getString(WITH, ""), false)
        // zaznaczony jednolinijkowy tekst trafia do pola wzorca
        val e = a.textEditor
        val lo = minOf(e.selectionStart, e.selectionEnd); val hi = maxOf(e.selectionStart, e.selectionEnd)
        if (lo < hi) e.text.subSequence(lo, hi).toString().let { if (!it.contains('\n') && it.length <= 200) query.setText(it) }
        val regex = switch(a, AppUi.text(a, "find_switch_regex"), p.getBoolean(REGEX, true))
        val icase = switch(a, AppUi.text(a, "find_switch_case"), p.getBoolean(CASE, false))
        val all = switch(a, AppUi.text(a, "find_switch_all"), p.getBoolean(ALL, false))
        val pad = Ui.dp(a, 20)
        val gap = Ui.dp(a, 6)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(AppUi.labeled(query))
            addView(AppUi.labeled(with), LinearLayout.LayoutParams(-1, -2).apply { topMargin = gap })
            addView(regex, LinearLayout.LayoutParams(-1, -2).apply { topMargin = gap })
            addView(icase); addView(all)
        }
        val dialog = AppUi.show(AppUi.destructive(AlertDialog.Builder(a), android.content.DialogInterface.BUTTON_NEGATIVE)
            .setTitle(AppUi.text(a, "find_title"))
            .setView(box)
            .setPositiveButton(AppUi.text(a, "find_do_replace"), null)
            .setNeutralButton(AppUi.text(a, "find_do_find"), null)
            .setNegativeButton(AppUi.text(a, "generic_cancel"), null))

        /** Zapis ustawień; null przy pustym lub błędnym wzorcu (błąd przy polu). */
        fun accepted(): String? {
            val q = query.text.toString()
            if (q.isEmpty()) return null
            if (!SearchReplace.valid(q, regex.isChecked)) { query.error = AppUi.text(a, "find_bad_pattern"); return null }
            p.edit().putString(QUERY, q).putString(WITH, with.text.toString()).putBoolean(REGEX, regex.isChecked)
                .putBoolean(CASE, icase.isChecked).putBoolean(ALL, all.isChecked).apply()
            return q
        }
        fun find() {
            val q = accepted() ?: return
            val text = e.text
            val from = SearchReplace.startFor(text, e.selectionStart, e.selectionEnd, q, icase.isChecked, regex.isChecked, false)
            val hit = SearchReplace.locate(text, q, from, icase.isChecked, regex.isChecked, false, true)
            if (hit == null) { query.error = AppUi.text(a, "generic_not_found"); return }
            finish(a, dialog)
            select(a, hit)
        }
        fun replace() {
            val q = accepted() ?: return
            val r = with.text.toString()
            if (all.isChecked) {
                val old = e.text.toString()
                val n = SearchReplace.count(old, q, icase.isChecked, regex.isChecked)
                val out = SearchReplace.replaceAll(old, q, r, icase.isChecked, regex.isChecked)
                if (n == 0 || out == null) { query.error = AppUi.text(a, "generic_not_found"); return }
                if (out != old) {
                    val d = SearchReplace.diffRange(old, out)
                    e.editableText.replace(d[0], d[1], out, d[0], d[2])   // jedna zmiana najmniejszego fragmentu – cofanie jednym krokiem
                    e.setSelection(minOf(d[0], e.text.length))
                }
                finish(a, dialog)
                Toast.makeText(a.applicationContext, AppUi.text(a, "find_replaced", n), Toast.LENGTH_SHORT).show()
            } else {
                val hit = SearchReplace.replaceTarget(e.text, e.selectionStart, e.selectionEnd, q, icase.isChecked, regex.isChecked)
                if (hit == null) { query.error = AppUi.text(a, "generic_not_found"); return }
                val text = SearchReplace.replacementFor(e.text.subSequence(hit[0], hit[1]), q, r, icase.isChecked, regex.isChecked)
                e.editableText.replace(hit[0], hit[1], text)
                e.setSelection(hit[0] + text.length)
                finish(a, dialog)
            }
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener { replace() }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener { find() }
        // Enter z klawiatury fizycznej przychodzi dwa razy (KEY_DOWN i KEY_UP) – raz, przy puszczeniu
        query.setOnEditorActionListener { _, _, event ->
            if (event == null || event.action == KeyEvent.ACTION_UP) with.requestFocus()
            true
        }
        with.setOnEditorActionListener { _, _, event ->
            if (event == null || event.action == KeyEvent.ACTION_UP) find()
            true
        }
        AppUi.showKeyboard(dialog, query)
    }

    /** Zamyka okno; fokus wraca do edytora jeszcze przed zamknięciem, a klawiatury nie chowam ani nie pokazuję ręcznie (skakała). */
    private fun finish(a: CodeActivity, dialog: AlertDialog) {
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED)
        a.textEditor.requestFocus()
        dialog.dismiss()
    }

    /** Skrót „Szukaj dalej”: ostatnie zapytanie od końca zaznaczenia, z zawijaniem; bez zapytania otwiera okno. */
    @JvmStatic
    fun again(a: CodeActivity) {
        val p = prefs(a)
        val q = p.getString(QUERY, "").orEmpty()
        if (q.isEmpty()) { show(a); return }
        val e = a.textEditor
        val regex = p.getBoolean(REGEX, true)
        val hit = if (!SearchReplace.valid(q, regex)) null
            else SearchReplace.locate(e.text, q, e.selectionEnd, p.getBoolean(CASE, false), regex, false, true)
        if (hit == null) { Toast.makeText(a.applicationContext, AppUi.text(a, "generic_not_found"), Toast.LENGTH_SHORT).show(); return }
        select(a, hit)
    }

    /** Kursor na początku trafienia. */
    private fun select(a: CodeActivity, hit: IntArray) {
        val e = a.textEditor
        e.requestFocus()
        e.setSelection(hit[0])
    }
}
