package com.code.ide.editor

import android.app.AlertDialog
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import com.code.ide.CodeActivity
import com.code.ide.ui.AppUi
import com.code.ide.ui.Buttons
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Fields
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.Prefs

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

    private fun prefs(a: CodeActivity) = Prefs.of(a.applicationContext)

    private fun switch(a: CodeActivity, label: String, on: Boolean) = Buttons.switch(a).apply {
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
        val pad = Ui.dp(a, 24)
        val gap = Ui.dp(a, 6)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(Fields.labeled(query))
            addView(Fields.labeled(with), LinearLayout.LayoutParams(-1, -2).apply { topMargin = 2 * gap })
            addView(regex, LinearLayout.LayoutParams(-1, -2).apply { topMargin = gap })
            addView(icase); addView(all)
        }
        val dialog = Dialogs.show(AlertDialog.Builder(a)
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
            val from = SearchReplace.startFor(e.text, e.selectionStart, e.selectionEnd, q, icase.isChecked, regex.isChecked, false)
            seek(a, q, from, icase.isChecked, regex.isChecked) { hit ->
                if (!dialog.isShowing) return@seek
                if (hit == null) query.error = AppUi.text(a, "generic_not_found") else { finish(a, dialog); select(a, hit) }
            }
        }
        fun replace() {
            val q = accepted() ?: return
            if (!LineActions.writable(e)) { query.error = AppUi.text(a, "format_json_read_only"); return }
            val r = with.text.toString()
            if (all.isChecked) {
                // AUD3-13: liczenie, zamiana i różnica w tle (duże pliki); okno modalne – tekst się w tym czasie nie zmienia
                val old = e.text.toString()
                val icaseOn = icase.isChecked; val regexOn = regex.isChecked
                val buttons = listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEUTRAL).mapNotNull { dialog.getButton(it) }
                buttons.forEach { it.isEnabled = false }
                dialog.setCancelable(false)   // bez zamknięcia w trakcie liczenia (wynik nie przepada bez słowa)
                Thread({
                    var n = 0; var out: String? = null; var d: IntArray? = null; var oom = false
                    try {
                        n = SearchReplace.count(old, q, icaseOn, regexOn)
                        out = if (n == 0) null else SearchReplace.replaceAll(old, q, r, icaseOn, regexOn)
                        d = out?.takeIf { it != old }?.let { SearchReplace.diffRange(old, it) }
                    } catch (t: OutOfMemoryError) {   // osobny komunikat – nie „nie znaleziono”
                        AppLog.w("CodeIDE", "replace all", t); n = 0; out = null; oom = true
                    } catch (t: Throwable) {   // np. StackOverflowError w regex – jak „nie znaleziono”
                        AppLog.w("CodeIDE", "replace all", t); n = 0
                    }
                    val count = n; val result = out; val range = d; val noMemory = oom
                    Ui.main.post {
                        if (a.isFinishing || a.isDestroyed || !dialog.isShowing) return@post
                        buttons.forEach { it.isEnabled = true }
                        dialog.setCancelable(true)
                        if (e.text.length != old.length) return@post   // tekst zmieniony w tle (np. przeładowanie) – bez zamiany
                        if (noMemory) { query.error = AppUi.text(a, "find_out_of_memory"); return@post }
                        if (count == 0 || result == null) { query.error = AppUi.text(a, "generic_not_found"); return@post }
                        if (range != null) {
                            e.text.replace(range[0], range[1], result, range[0], range[2])   // jedna zmiana najmniejszego fragmentu – cofanie jednym krokiem
                            e.setSelection(minOf(range[0], e.text.length))
                        }
                        finish(a, dialog)
                        Notice.show(a.applicationContext, AppUi.text(a, "find_replaced", count))
                    }
                }, "replace-all").start()
            } else {
                val hit = SearchReplace.replaceTarget(e.text, e.selectionStart, e.selectionEnd, q, icase.isChecked, regex.isChecked)
                if (hit == null) { query.error = AppUi.text(a, "generic_not_found"); return }
                val text = SearchReplace.replacementFor(e.text, hit[0], hit[1], q, r, icase.isChecked, regex.isChecked)
                e.text.replace(hit[0], hit[1], text)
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
        Dialogs.showKeyboard(dialog, query)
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
        fun done(hit: IntArray?) = if (hit == null) Notice.show(a.applicationContext, AppUi.text(a, "generic_not_found")) else select(a, hit)
        if (SearchReplace.valid(q, regex)) seek(a, q, e.selectionEnd, p.getBoolean(CASE, false), regex) { done(it) } else done(null)
    }

    private var turn = 0
    /** Trafienie od [from] z zawijaniem: w dużym tekście w tle; nowsze szukanie, zmiana tekstu albo karty porzuca wynik. */
    private fun seek(a: CodeActivity, q: String, from: Int, icase: Boolean, regex: Boolean, done: (IntArray?) -> Unit) {
        val run = ++turn
        val d = a.compatDocument()
        if (d == null || a.textEditor.length() < EditorEngine.LARGE) return done(SearchReplace.locate(a.textEditor.text, q, from, icase, regex, false, true))
        val at = d.textVersion(); val text = d.getTextSequence()
        Thread({
            val hit = try { SearchReplace.locate(text, q, from, icase, regex, false, true) } catch (t: Throwable) { AppLog.w("CodeIDE", "find", t); null }
            Ui.main.post { if (run == turn && !a.isFinishing && a.compatDocument() === d && d.textVersion() == at) done(hit) }
        }, "find").start()
    }

    /** Kursor na początku trafienia. */
    private fun select(a: CodeActivity, hit: IntArray) {
        val e = a.textEditor
        e.requestFocus()
        e.setSelection(hit[0])
    }
}
