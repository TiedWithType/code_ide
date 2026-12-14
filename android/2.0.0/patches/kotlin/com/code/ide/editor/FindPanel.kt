package com.code.ide.editor

import com.code.ide.CodeActivity

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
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
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ToggleButton
import com.code.ide.compat.AppUi
import com.code.ide.compat.BackHook
import com.code.ide.compat.Ui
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

    private fun color(a: CodeActivity, name: String, fallback: Int) = Ui.appColor(a, name, fallback)

    private fun box(a: CodeActivity, fill: Int, stroke: Int, width: Float = 1f) = GradientDrawable().apply {
        cornerRadius = dp(a, 12).toFloat()
        setColor(fill)
        setStroke((width * a.resources.displayMetrics.density).toInt().coerceAtLeast(1), stroke)
    }

    /** Pole w ramce jak w oknie „Idź do linii” ([AppUi.outlinedField]), niższe, bo panel dzieli ekran z tekstem. */
    private fun field(a: CodeActivity, hint: String, search: Boolean) = EditText(a).apply {
        this.hint = hint
        setSingleLine()
        setSelectAllOnFocus(true)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = (if (search) EditorInfo.IME_ACTION_SEARCH else EditorInfo.IME_ACTION_NONE) or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        AppUi.outlinedField(this)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setPadding(dp(a, 14), dp(a, 9), dp(a, 14), dp(a, 9))
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }

    /** Przycisk z napisem: główny (wypełniony akcentem) albo w ramce; wyszarzony, gdy nieaktywny. */
    private fun action(a: CodeActivity, label: String, primary: Boolean) = Button(a).apply {
        val accent = color(a, "accent_primary", 0xFFB0B8FF.toInt())
        val dim = color(a, "text_secondary", 0xFF8A8FA8.toInt())
        text = label
        isAllCaps = false
        maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setPadding(dp(a, 6), 0, dp(a, 6), 0)
        minHeight = 0; minimumHeight = 0
        stateListAnimator = null
        val off = (dim and 0x00FFFFFF) or 0x66000000
        background = StateListDrawable().apply {
            addState(intArrayOf(-android.R.attr.state_enabled), box(a, 0, off))
            addState(intArrayOf(), if (primary) box(a, accent, accent) else box(a, 0, accent))
        }
        setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(off, if (primary) color(a, "app_background", 0xFF1B1B25.toInt()) else accent)))
        contentDescription = label
        layoutParams = LinearLayout.LayoutParams(0, dp(a, 40), 1f).apply { marginEnd = dp(a, 6) }
    }

    /** Przełącznik jako „chip”: w ramce, po włączeniu wypełniony akcentem; napis albo ikona. */
    private fun toggle(a: CodeActivity, icon: String?, label: String?, desc: String, on: Boolean = false) = ToggleButton(a).apply {
        val accent = color(a, "accent_primary", 0xFFB0B8FF.toInt())
        val plain = color(a, "text_primary", 0xFFEEEEFF.toInt())
        textOn = label ?: ""; textOff = label ?: ""
        isChecked = on
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        includeFontPadding = false
        stateListAnimator = null
        minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), box(a, (accent and 0x00FFFFFF) or 0x33000000, accent, 1.5f))
            addState(intArrayOf(), box(a, 0, color(a, "text_secondary", 0xFF8A8FA8.toInt())))
        }
        setTextColor(ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(accent, plain)))
        setPadding(0, 0, 0, 0)
        if (icon != null) setCompoundDrawablesWithIntrinsicBounds(dr(a, icon), 0, 0, 0)
        contentDescription = desc
        layoutParams = LinearLayout.LayoutParams(0, dp(a, 36), 1f).apply { marginEnd = dp(a, 6) }
    }

    /** Buduje pasek i wpina go nad polem tekstu (ukryty); słuchacze. Wołane raz w onCreate. */
    @JvmStatic
    fun attach(a: CodeActivity) {
        val find = field(a, AppUi.text(a, "find"), true)
        val replace = field(a, AppUi.text(a, "find_replace"), false)
        a.findText = find; a.replaceText = replace
        a.findButton = action(a, AppUi.text(a, "find"), true)
        a.replaceButton = action(a, AppUi.text(a, "find_replace"), false).apply { isEnabled = false }
        a.replaceAllButton = action(a, AppUi.text(a, "find_replace_all"), false).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = 0
        }
        val close = ImageButton(a).apply {
            setImageResource(dr(a, "ic_assist_close"))
            setBackgroundColor(0)
            contentDescription = AppUi.text(a, "find_close")
            scaleType = ImageView.ScaleType.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(a, 44), dp(a, 44))
        }
        a.toggleWrap = toggle(a, "wraparound", null, AppUi.text(a, "find_wrap_around"), true)
        a.toggleRegularExpression = toggle(a, null, ".*", AppUi.text(a, "find_regular_expression"))
        a.toggleIgnoreCase = toggle(a, null, "Aa", AppUi.text(a, "find_ignore_case"))
        a.toggleWord = toggle(a, null, "ab", AppUi.text(a, "find_whole_word"))
        val counter = TextView(a).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(color(a, "text_secondary", 0xFF8A8FA8.toInt()))
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            ellipsize = TextUtils.TruncateAt.END; maxLines = 1
            setPadding(dp(a, 4), 0, dp(a, 4), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(a, 36), 1.3f)
        }
        a.findCount = counter
        fun row(top: Int, vararg v: View) = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false   // inaczej etykiety wyrównują się do linii bazowej przycisków z samą ikoną
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(a, top) }
            v.forEach { addView(it) }
        }
        val bar = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(a, "app_background", 0xFF1B1B25.toInt()))
            setPadding(dp(a, 12), dp(a, 8), dp(a, 8), dp(a, 10))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            addView(row(0, find, close))
            addView(row(8, replace, View(a).apply { layoutParams = LinearLayout.LayoutParams(dp(a, 44), 1) }))
            addView(row(8, a.toggleWrap, a.toggleRegularExpression, a.toggleIgnoreCase, a.toggleWord, counter))
            addView(row(8, a.findButton, a.replaceButton, a.replaceAllButton))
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
        for (b in listOf(close, a.toggleWrap, a.toggleRegularExpression, a.toggleIgnoreCase, a.toggleWord))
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
