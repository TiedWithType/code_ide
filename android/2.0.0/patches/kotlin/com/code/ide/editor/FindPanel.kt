package com.code.ide.editor

import com.code.ide.CodeActivity

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.preference.PreferenceManager
import android.app.AlertDialog
import android.text.Editable
import android.text.Spanned
import android.text.style.BackgroundColorSpan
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
import android.widget.FrameLayout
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
    private var scroll: Runnable? = null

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
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO   // bez podpowiedzi „silne hasło” (typ pola to tryb widocznego tekstu)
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
        a.findText = find
        val next = action(a, AppUi.text(a, "find_next"), true).apply {
            (layoutParams as LinearLayout.LayoutParams).apply { width = dp(a, 76); marginStart = dp(a, 8); marginEnd = 0 }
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
            gravity = Gravity.CENTER
            ellipsize = TextUtils.TruncateAt.END; maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, dp(a, 36), 1.2f)
        }
        a.findCount = counter
        val replace = action(a, AppUi.text(a, "find_replace") + "…", false).apply {
            (layoutParams as LinearLayout.LayoutParams).apply { weight = 1.5f; marginEnd = 0 }
        }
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
            setPadding(dp(a, 12), dp(a, 8), dp(a, 8), dp(a, 8))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            addView(row(0, find, next, close))
            addView(row(6, a.toggleWrap, a.toggleRegularExpression, a.toggleIgnoreCase, a.toggleWord, counter, replace))
        }
        a.findBar = bar
        a.keyboardLayout.addView(bar, 0)

        back = BackHook(a) { hide(a) }
        close.setOnClickListener { hide(a) }
        next.setOnClickListener { SearchReplace.findAgain(a); refresh(a) }
        replace.setOnClickListener { replaceDialog(a) }
        for (t in listOf(a.toggleRegularExpression, a.toggleIgnoreCase, a.toggleWord, a.toggleWrap))
            t.setOnCheckedChangeListener { _, _ -> refresh(a) }
        for (b in listOf(close, a.toggleWrap, a.toggleRegularExpression, a.toggleIgnoreCase, a.toggleWord))
            b.setOnLongClickListener(TooltipListener(a))
        find.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { refresh(a) }
        })
        a.textEditor.addTextChangedListener(object : TextWatcher {   // edycja przy otwartym panelu: licznik i podświetlenie nadążają
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { if (isOpen(a)) refresh(a) }
        })
        find.setOnEditorActionListener { _, action, _ ->
            (action == EditorInfo.IME_ACTION_SEARCH).also { if (it) { SearchReplace.findAgain(a); refresh(a) } }
        }
        find.setOnKeyListener { _, code, e -> fieldKey(a, code, e) }
    }

    /** „Zamień…”: okno jak „Idź do linii” – pole w ramce, Zamień (bieżące i dalej), Zamień wszystko; tekst zamiennika pamiętany. */
    private fun replaceDialog(a: CodeActivity) {
        val input = EditText(a).apply {
            setSingleLine()
            setText(a.replacement)
            setSelectAllOnFocus(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            hint = AppUi.text(a, "find_replace_with")
        }
        AppUi.outlinedField(input)
        val pad = dp(a, 24)
        val box = FrameLayout(a).apply { setPadding(pad, pad / 2, pad, 0); addView(input) }
        val dialog = AppUi.show(AlertDialog.Builder(a)
            .setTitle(AppUi.text(a, "find_replace"))
            .setView(box)
            .setPositiveButton(AppUi.text(a, "find_replace_all"), null)
            .setNeutralButton(AppUi.text(a, "find_replace"), null)
            .setNegativeButton(AppUi.text(a, "generic_cancel"), null))
        val query = a.findText.text.toString()
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.apply {
            isEnabled = query.isNotEmpty()
            setOnClickListener {
                a.replacement = input.text.toString()
                if (SearchReplace.canReplace(a)) SearchReplace.replace(a) else SearchReplace.findAgain(a)
                refresh(a)
            }
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
            isEnabled = query.isNotEmpty()
            setOnClickListener {
                a.replacement = input.text.toString()
                SearchReplace.replaceAll(a)
                refresh(a)
                dialog.dismiss()
            }
        }
        dialog.setOnDismissListener { a.replacement = input.text.toString(); a.textEditor.requestFocus() }
        AppUi.showKeyboard(dialog, input)
    }

    fun isOpen(a: CodeActivity) = a.findBar?.visibility == View.VISIBLE

    /** Enter w polu szukania → szukaj dalej; Wstecz (klawiatura sprzętowa, Android < 13) → zamknij panel. */
    private fun fieldKey(a: CodeActivity, code: Int, e: KeyEvent): Boolean {
        val up = e.action == KeyEvent.ACTION_UP
        when {
            up && code == KeyEvent.KEYCODE_ENTER -> { SearchReplace.findAgain(a); refresh(a) }
            up && code == KeyEvent.KEYCODE_BACK -> hide(a)
            else -> return false
        }
        return true
    }

    /** Znacznik własnych podświetleń trafień (tylko te są czyszczone). */
    private class Hit(c: Int) : BackgroundColorSpan(c)
    private const val HIT_CAP = 500

    /** Odświeża licznik „k z n” i podświetlenie trafień z krótkim opóźnieniem (jedno przeliczenie przy serii zmian). */
    @JvmStatic
    fun refresh(a: CodeActivity) {
        refresh?.let { handler.removeCallbacks(it) }
        refresh = Runnable { count(a); highlight(a) }.also { handler.postDelayed(it, 120) }
    }

    /** Zmiana zaznaczenia (np. po „Dalej”): tylko licznik, bez przeliczania podświetlenia. */
    @JvmStatic
    fun selectionChanged(a: CodeActivity) {
        if (isOpen(a)) refresh(a)
    }

    /** Przewinięcie: podświetlenie dla nowego widocznego fragmentu. */
    @JvmStatic
    fun scrolled(a: CodeActivity) {
        if (!isOpen(a)) return
        scroll?.let { handler.removeCallbacks(it) }
        scroll = Runnable { highlight(a) }.also { handler.postDelayed(it, 60) }
    }

    private fun clearHits(a: CodeActivity) {
        val e = a.textEditor.editableText ?: return
        for (s in e.getSpans(0, e.length, Hit::class.java)) e.removeSpan(s)
    }

    /** Podświetla trafienia na bieżąco: tylko w widocznym fragmencie (± pół ekranu), do [HIT_CAP] sztuk. */
    private fun highlight(a: CodeActivity) {
        clearHits(a)
        val q = a.findText.text.toString()
        if (!isOpen(a) || q.isEmpty()) return
        val e = a.textEditor.editableText ?: return
        val layout = a.textEditor.layout ?: return
        val h = a.scrollView.height
        val top = (a.scrollView.scrollY - h / 2).coerceAtLeast(0)
        val from = layout.getLineStart(layout.getLineForVertical(top))
        val to = layout.getLineEnd(layout.getLineForVertical(a.scrollView.scrollY + h + h / 2))
        val color = (color(a, "accent_primary", 0xFFB0B8FF.toInt()) and 0x00FFFFFF) or 0x55000000
        try {
            val m = SearchReplace.pattern(q, a.toggleIgnoreCase.isChecked, a.toggleRegularExpression.isChecked, a.toggleWord.isChecked)
                .matcher(e).region(from, minOf(to, e.length)).useTransparentBounds(true).useAnchoringBounds(false)
            var n = 0
            while (n < HIT_CAP && m.find()) {
                if (m.end() == m.start()) continue
                e.setSpan(Hit(color), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                n++
            }
        } catch (_: Exception) { /* błędny wzorzec: brak podświetlenia */ }
    }

    private fun count(a: CodeActivity) {
        val view = a.findCount ?: return
        val q = a.findText.text.toString()
        val text = a.textEditor.text
        if (!isOpen(a) || q.isEmpty() || text.length > COUNT_MAX_CHARS) { view.text = ""; return }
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
        refresh(a)
    }

    private fun hide(a: CodeActivity) {
        a.findBar?.visibility = View.GONE
        back?.set(false)
        refresh?.let { handler.removeCallbacks(it) }
        scroll?.let { handler.removeCallbacks(it) }
        clearHits(a)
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
