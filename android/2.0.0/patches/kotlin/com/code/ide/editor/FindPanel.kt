package com.code.ide.editor

import com.code.ide.CodeActivity

import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.preference.PreferenceManager
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ToggleButton
import com.code.ide.compat.AppUi
import com.code.ide.compat.BackHook
import com.code.ide.util.TooltipListener

/**
 * Panel szukania/zamiany: pasek nad tekstem (budowany tu z widoków, bez przestarzałego SlidingDrawer), tekst pozostaje widoczny
 * i edytowalny. Logika szukania jest w [SearchReplace]; tu tylko panel: otwieranie/zamykanie, przyciski, Enter w polu szukania,
 * licznik trafień „k/n”, wstecz (BackHook – od M7 klawisz Wstecz nie trafia do pól, Android 13+).
 */
object FindPanel {
    private const val TIP_READ = "find_tip_read"
    /** Licznik liczy trafienia do tego limitu i nie dla bardzo długich tekstów (koszt przy każdej zmianie zapytania). */
    private const val COUNT_CAP = 9999
    private const val COUNT_MAX_CHARS = 3_000_000

    private val handler = Handler(Looper.getMainLooper())
    private var back: BackHook? = null
    private var refresh: Runnable? = null

    private fun dp(a: CodeActivity, v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), a.resources.displayMetrics).toInt()
    private fun dr(a: CodeActivity, name: String) = AppUi.id(a, name, "drawable")

    private fun field(a: CodeActivity, hint: String, search: Boolean) = EditText(a).apply {
        this.hint = hint
        setSingleLine()
        setSelectAllOnFocus(true)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = (if (search) EditorInfo.IME_ACTION_SEARCH else EditorInfo.IME_ACTION_NONE) or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }

    private fun button(a: CodeActivity, icon: String, desc: String) = ImageButton(a).apply {
        setImageResource(dr(a, icon))
        setBackgroundResource(dr(a, "button_background_selector"))
        contentDescription = desc
        scaleType = ImageView.ScaleType.CENTER
        layoutParams = LinearLayout.LayoutParams(dp(a, 48), dp(a, 44))
    }

    private fun toggle(a: CodeActivity, icon: String?, label: String?, desc: String, on: Boolean = false) = ToggleButton(a).apply {
        textOn = label ?: ""; textOff = label ?: ""
        isChecked = on
        setBackgroundResource(dr(a, "toggle_style"))
        contentDescription = desc
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        includeFontPadding = false
        isAllCaps = false
        if (icon != null) { setCompoundDrawablesWithIntrinsicBounds(0, dr(a, icon), 0, 0); setPadding(0, dp(a, 6), 0, 0) }
        else setPadding(0, 0, 0, 0)   // tło toggle_style ma własne wcięcia – bez tego etykieta „ab” zjeżdża w dół i się ucina
        layoutParams = LinearLayout.LayoutParams(0, dp(a, 40), 1f)
    }

    /** Buduje pasek i wpina go nad polem tekstu (ukryty); słuchacze. Wołane raz w onCreate. */
    @JvmStatic
    fun attach(a: CodeActivity) {
        val find = field(a, AppUi.text(a, "find"), true)
        val replace = field(a, AppUi.text(a, "find_replace"), false)
        a.findText = find; a.replaceText = replace
        a.findButton = button(a, "find", AppUi.text(a, "find"))
        a.replaceButton = button(a, "replace", AppUi.text(a, "find_replace")).apply { isEnabled = false }
        a.replaceAllButton = button(a, "replace_all", AppUi.text(a, "find_replace_all"))
        val close = button(a, "ic_assist_close", AppUi.text(a, "find_close"))
        a.toggleWrap = toggle(a, "wraparound", null, AppUi.text(a, "find_wrap_around"), true)
        a.toggleRegularExpression = toggle(a, "regexp", null, AppUi.text(a, "find_regular_expression"))
        a.toggleIgnoreCase = toggle(a, "ignorecase", null, AppUi.text(a, "find_ignore_case"))
        a.toggleWord = toggle(a, null, "ab", AppUi.text(a, "find_whole_word"))
        val counter = TextView(a).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            ellipsize = TextUtils.TruncateAt.END; maxLines = 1
            setPadding(dp(a, 8), 0, dp(a, 8), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(a, 40), 1.2f)
        }
        a.findCount = counter
        fun row(vararg v: View) = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false   // inaczej etykieta „ab” wyrównuje się do linii bazowej pustych przycisków z ikonami
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            v.forEach { addView(it) }
        }
        val bar = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(a.resources.getColor(AppUi.id(a, "app_background", "color"), a.theme))
            setPadding(dp(a, 6), dp(a, 4), dp(a, 6), dp(a, 4))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            addView(row(find, a.findButton, close))
            addView(row(replace, a.replaceButton, a.replaceAllButton))
            addView(row(a.toggleWrap, a.toggleRegularExpression, a.toggleIgnoreCase, a.toggleWord, counter))
        }
        a.findBar = bar
        a.keyboardLayout.addView(bar, 0)

        back = BackHook(a) { hide(a) }
        close.setOnClickListener { hide(a) }
        a.findButton.setOnClickListener { SearchReplace.findAgain(a); refresh(a) }
        a.replaceButton.setOnClickListener { SearchReplace.replace(a); refresh(a) }
        a.replaceAllButton.setOnClickListener { SearchReplace.replaceAll(a); refresh(a) }
        for (t in listOf(a.toggleRegularExpression, a.toggleIgnoreCase, a.toggleWord, a.toggleWrap))
            t.setOnCheckedChangeListener { _, _ -> SearchReplace.updateReplaceState(a); refresh(a) }
        for (b in listOf(close, a.findButton, a.replaceButton, a.replaceAllButton, a.toggleWrap, a.toggleRegularExpression, a.toggleIgnoreCase, a.toggleWord))
            b.setOnLongClickListener(TooltipListener(a))
        find.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { SearchReplace.updateReplaceState(a); refresh(a) }
        })
        find.setOnEditorActionListener { _, action, _ ->
            (action == EditorInfo.IME_ACTION_SEARCH).also { if (it) { SearchReplace.findAgain(a); refresh(a) } }
        }
        find.setOnKeyListener { _, code, e -> fieldKey(a, code, e, true) }
        replace.setOnKeyListener { _, code, e -> fieldKey(a, code, e, false) }
    }

    fun isOpen(a: CodeActivity) = a.findBar?.visibility == View.VISIBLE

    /** Enter w polu szukania → szukaj dalej; Wstecz (klawiatura sprzętowa, Android < 13) → zamknij panel. */
    private fun fieldKey(a: CodeActivity, code: Int, e: KeyEvent, find: Boolean): Boolean {
        val up = e.action == KeyEvent.ACTION_UP
        when {
            find && up && code == KeyEvent.KEYCODE_ENTER -> { SearchReplace.findAgain(a); refresh(a) }
            up && code == KeyEvent.KEYCODE_BACK -> hide(a)
            else -> {
                SearchReplace.updateReplaceState(a)
                return false
            }
        }
        return true
    }

    /** Odświeża licznik „k/n” z krótkim opóźnieniem (jedno liczenie przy serii zmian). */
    @JvmStatic
    fun refresh(a: CodeActivity) {
        refresh?.let { handler.removeCallbacks(it) }
        refresh = Runnable { count(a) }.also { handler.postDelayed(it, 120) }
    }

    private fun count(a: CodeActivity) {
        val view = a.findCount ?: return
        val q = a.findText.text.toString()
        val text = a.textEditor.text
        if (!isOpen(a) || q.isEmpty()) { view.text = ""; return }
        if (text.length > COUNT_MAX_CHARS) { view.text = ""; return }
        val r = SearchReplace.count(text, q, a.textEditor.selectionStart, a.toggleIgnoreCase.isChecked,
            a.toggleRegularExpression.isChecked, a.toggleWord.isChecked, COUNT_CAP)
        view.text = when {
            r[0] == 0 -> AppUi.text(a, "find_count_none")
            else -> AppUi.text(a, "find_count", r[1], r[0].toString() + if (r[2] == 1) "+" else "")
        }
    }

    private fun show(a: CodeActivity) {
        val bar = a.findBar ?: return
        bar.visibility = View.VISIBLE
        back?.set(true)
        tip(a)
        val e = a.textEditor
        val lo = minOf(e.selectionStart, e.selectionEnd)
        val hi = maxOf(e.selectionStart, e.selectionEnd)
        if (lo < hi) {
            val selected = e.text.subSequence(lo, hi).toString()
            if (!selected.contains('\n')) a.findText.setText(selected)
        }
        a.findText.requestFocus()
        a.findText.selectAll()
        SearchReplace.updateReplaceState(a)
        refresh(a)
    }

    private fun hide(a: CodeActivity) {
        a.findBar?.visibility = View.GONE
        back?.set(false)
        refresh?.let { handler.removeCallbacks(it) }
        a.textEditor.requestFocus()
    }

    /** ⋮ → Szukaj: otwiera panel (z zaznaczonym jednolinijkowym tekstem w polu szukania) albo go zamyka. */
    @JvmStatic
    fun toggle(a: CodeActivity) = if (isOpen(a)) hide(a) else show(a)

    /** Jednorazowa podpowiedź o panelu (do kliknięcia „przeczytane”). */
    private fun tip(a: CodeActivity) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(a.applicationContext)
        if (prefs.getBoolean(TIP_READ, false)) return
        val bar = a.findViewById<View>(AppUi.id(a, "undobar", "id")) ?: return
        MessageBarController(bar) { prefs.edit().putBoolean(TIP_READ, true).apply() }
            .showUndoBar(false, AppUi.text(a, "find_dialog_tip"))
    }
}
