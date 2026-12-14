package com.code.ide.editor

import com.code.ide.CodeActivity

import android.app.AlertDialog
import android.content.Context
import android.graphics.Rect
import android.text.Selection
import android.text.Spannable
import android.text.SpanWatcher
import android.text.Spanned
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.WindowManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.preference.PreferenceManager
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import android.widget.ToggleButton
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui
import com.code.ide.util.TooltipListener

/**
 * Szukaj: okno dialogowe w stylu „Idź do linii” (pole w ramce + przełączniki regex / wielkość liter / cały wyraz).
 * Domyślnie wyrażenie regularne. Zatwierdzenie zaznacza pierwsze wystąpienie (kolejne zatwierdzenie tego samego zapytania
 * idzie do następnego, z zawijaniem). Ustawienia i ostatnie zapytanie są pamiętane. Skrót „Szukaj dalej” – [again].
 * Logika wyszukiwania: [SearchReplace].
 */
object FindDialog {
    private const val QUERY = "find_query"
    private const val REGEX = "find_regex"
    private const val CASE = "find_ignore_case"
    private const val WORD = "find_word"

    private fun prefs(a: CodeActivity) = PreferenceManager.getDefaultSharedPreferences(a.applicationContext)
    private fun dp(a: CodeActivity, v: Int) = Ui.dp(a, v)

    private fun chip(a: CodeActivity, label: String, desc: String, on: Boolean) = ToggleButton(a).apply {
        val accent = Ui.appColor(a, "accent_primary", 0xFFB0B8FF.toInt())
        val plain = Ui.appColor(a, "text_primary", 0xFFEEEEFF.toInt())
        val line = Ui.appColor(a, "text_secondary", 0xFF8A8FA8.toInt())
        fun box(fill: Int, stroke: Int, w: Int) = GradientDrawable().apply {
            cornerRadius = dp(a, 10).toFloat(); setColor(fill); setStroke(dp(a, w), stroke)
        }
        textOn = label; textOff = label
        isChecked = on
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        includeFontPadding = false
        stateListAnimator = null
        minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
        setPadding(0, 0, 0, 0)
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), box((accent and 0x00FFFFFF) or 0x33000000, accent, 2))
            addState(intArrayOf(), box(0, line, 1))
        }
        setTextColor(ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(accent, plain)))
        contentDescription = desc
        setOnLongClickListener(TooltipListener(a))
        layoutParams = LinearLayout.LayoutParams(0, dp(a, 34), 1f).apply { marginEnd = dp(a, 6) }
    }

    @JvmStatic
    fun show(a: CodeActivity) {
        val p = prefs(a)
        val input = EditText(a).apply {
            setSingleLine()
            setText(p.getString(QUERY, ""))
            setSelectAllOnFocus(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO   // bez podpowiedzi „silne hasło”
            hint = AppUi.text(a, "find_hint")
        }
        AppUi.outlinedField(input)
        // zaznaczony jednolinijkowy tekst trafia do pola
        val e = a.textEditor
        val lo = minOf(e.selectionStart, e.selectionEnd); val hi = maxOf(e.selectionStart, e.selectionEnd)
        if (lo < hi) e.text.subSequence(lo, hi).toString().let { if (!it.contains('\n') && it.length <= 200) input.setText(it) }
        val regex = chip(a, ".*", AppUi.text(a, "find_regular_expression"), p.getBoolean(REGEX, true))
        val icase = chip(a, "Aa", AppUi.text(a, "find_ignore_case"), p.getBoolean(CASE, false))
        val word = chip(a, "ab", AppUi.text(a, "find_whole_word"), p.getBoolean(WORD, false))
        (word.layoutParams as LinearLayout.LayoutParams).marginEnd = 0
        val chips = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(a, 10) }
            addView(regex); addView(icase); addView(word)
        }
        val pad = dp(a, 24)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(input); addView(chips)
        }
        val dialog = AppUi.show(AlertDialog.Builder(a)
            .setTitle(AppUi.text(a, "find"))
            .setView(box)
            .setPositiveButton(AppUi.text(a, "find_go"), null)
            .setNegativeButton(AppUi.text(a, "generic_cancel"), null))
        fun go() {
            val q = input.text.toString()
            if (q.isEmpty()) return
            if (!SearchReplace.valid(q, regex.isChecked)) { input.error = AppUi.text(a, "find_bad_pattern"); return }
            p.edit().putString(QUERY, q).putBoolean(REGEX, regex.isChecked).putBoolean(CASE, icase.isChecked).putBoolean(WORD, word.isChecked).apply()
            val text = e.text
            val from = SearchReplace.startFor(text, e.selectionStart, e.selectionEnd, q, icase.isChecked, regex.isChecked, word.isChecked)
            val hit = SearchReplace.locate(text, q, from, icase.isChecked, regex.isChecked, word.isChecked, true)
            if (hit == null) { input.error = AppUi.text(a, "generic_not_found"); return }
            // klawiatura ma przejść z okna do edytora bez chowania: fokus i selekcja przed zamknięciem okna, pokazanie od razu po nim
            e.requestFocus()
            e.setSelection(hit[0], hit[1])
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED)
            dialog.dismiss()
            select(a, hit)
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener { go() }
        // Enter z klawiatury fizycznej przychodzi dwa razy (KEY_DOWN i KEY_UP) – szukanie raz, przy puszczeniu
        input.setOnEditorActionListener { _, _, event ->
            if (event == null || event.action == KeyEvent.ACTION_UP) go()
            true
        }
        AppUi.showKeyboard(dialog, input)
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
            else SearchReplace.locate(e.text, q, e.selectionEnd, p.getBoolean(CASE, false), regex, p.getBoolean(WORD, false), true)
        if (hit == null) { Toast.makeText(a.applicationContext, AppUi.text(a, "generic_not_found"), Toast.LENGTH_SHORT).show(); return }
        select(a, hit)
    }

    private var mode: ActionMode? = null

    /** Zaznacza trafienie, zostawia klawiaturę i pokazuje systemowy, pływający pasek akcji (kopiuj, wytnij, wklej, zaznacz wszystko). */
    private fun select(a: CodeActivity, hit: IntArray) {
        val e = a.textEditor
        e.requestFocus()
        e.setSelection(hit[0], hit[1])
        (a.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.showSoftInput(e, 0)
        e.post {
            mode?.finish()
            val cb = object : ActionMode.Callback2() {
                private val watcher = object : SpanWatcher {
                    override fun onSpanAdded(t: Spannable, w: Any, s: Int, e2: Int) {}
                    override fun onSpanRemoved(t: Spannable, w: Any, s: Int, e2: Int) {}
                    override fun onSpanChanged(t: Spannable, w: Any, os: Int, oe: Int, ns: Int, ne: Int) {
                        if (w !== Selection.SELECTION_START && w !== Selection.SELECTION_END) return
                        if (e.selectionStart == e.selectionEnd) mode?.finish() else mode?.invalidateContentRect()
                    }
                }
                override fun onCreateActionMode(m: ActionMode, menu: Menu): Boolean {
                    menu.add(0, android.R.id.cut, 0, android.R.string.cut)
                    menu.add(0, android.R.id.copy, 1, android.R.string.copy)
                    menu.add(0, android.R.id.paste, 2, android.R.string.paste)
                    menu.add(0, android.R.id.selectAll, 3, android.R.string.selectAll)
                    e.text.setSpan(watcher, 0, e.text.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
                    return true
                }
                override fun onPrepareActionMode(m: ActionMode, menu: Menu) = false
                override fun onActionItemClicked(m: ActionMode, item: MenuItem): Boolean {
                    e.onTextContextMenuItem(item.itemId)
                    if (item.itemId != android.R.id.selectAll) m.finish()
                    return true
                }
                override fun onDestroyActionMode(m: ActionMode) { e.text.removeSpan(watcher); if (mode === m) mode = null }
                override fun onGetContentRect(m: ActionMode, v: View, outRect: Rect) {
                    val l = e.layout ?: return
                    val lo = minOf(e.selectionStart, e.selectionEnd).coerceAtLeast(0)
                    val hi = maxOf(e.selectionStart, e.selectionEnd).coerceAtLeast(0)
                    val l1 = l.getLineForOffset(lo); val l2 = l.getLineForOffset(hi)
                    val x1 = l.getPrimaryHorizontal(lo); val x2 = l.getPrimaryHorizontal(hi)
                    val left = if (l1 == l2) minOf(x1, x2) else 0f
                    val right = if (l1 == l2) maxOf(x1, x2) else l.width.toFloat()
                    outRect.set((left + e.totalPaddingLeft - e.scrollX).toInt(), l.getLineTop(l1) + e.totalPaddingTop - e.scrollY,
                        (right + e.totalPaddingLeft - e.scrollX).toInt(), l.getLineBottom(l2) + e.totalPaddingTop - e.scrollY)
                }
            }
            mode = e.startActionMode(cb, ActionMode.TYPE_FLOATING)
        }
    }
}
