package com.code.ide.ui

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView

/** Okna dialogowe i listy wyboru aplikacji: pytania, pole tekstowe, menu, wybór z listy. */
object Dialogs {
    /** Przycisk z nieodwracalnym skutkiem (usuń, nadpisz, odrzuć zmiany) danego buildera – czytany w [show]. */
    private val destructive = java.util.WeakHashMap<AlertDialog.Builder, Int>()
    private val extra = java.util.WeakHashMap<AlertDialog.Builder, List<Choice>>()

    /** Oznacza przycisk [which] (DialogInterface.BUTTON_*) jako destrukcyjny: kolor błędu zamiast akcentu. */
    @JvmStatic
    fun destructive(builder: AlertDialog.Builder, which: Int): AlertDialog.Builder {
        destructive[builder] = which
        return builder
    }

    @JvmStatic
    fun show(builder: AlertDialog.Builder): AlertDialog {
        val which = destructive.remove(builder)
        val more = extra.remove(builder).orEmpty()
        val dialog = builder.show()
        style(dialog, which, more)
        return dialog
    }

    /** Pytanie „tak / Anuluj”; [view] – treść w kartach ([ListRows.dialog]) zamiast [message]; [danger] – przycisk „tak” jako destrukcyjny. */
    fun confirm(c: Context, title: CharSequence?, message: CharSequence?, yes: CharSequence, danger: Boolean = true, view: View? = null,
                no: CharSequence = AppUi.text(c, "generic_cancel"), other: Pair<CharSequence, () -> Unit>? = null, click: () -> Unit): AlertDialog {
        val b = AlertDialog.Builder(c).setTitle(title).setMessage(message).setView(view)
            .setPositiveButton(yes) { _, _ -> click() }.setNegativeButton(no, null)
        other?.let { (label, go) -> b.setNeutralButton(label) { _, _ -> go() } }
        return show(if (danger) destructive(b, DialogInterface.BUTTON_POSITIVE) else b)
    }

    /**
     * Jedno okno dla każdego usuwania: „Czy na pewno usunąć?”, w następnym wierszu „Tej operacji nie można cofnąć.” (albo o „Cofnij”,
     * gdy lista je ma – [undo]), przyciski Nie | Tak. [later] – inny sposób cofnięcia (kosz). [notes] – tylko skutki poza samym elementem, po jednym w wierszu.
     */
    fun confirmDelete(c: Context, title: CharSequence, vararg notes: String?, undo: Boolean = false, later: String? = null, click: () -> Unit): AlertDialog =
        confirm(c, title, (listOf(AppUi.text(c, "generic_delete_ask"), later ?: AppUi.text(c, if (undo) "generic_delete_undo" else "generic_delete_final")) + notes.filterNotNull())
            .joinToString("\n"), AppUi.text(c, "generic_yes"), no = AppUi.text(c, "generic_no"), click = click)

    /**
     * Okno „wpisz jedną wartość”: pole [field] w ramce, klawiatura od razu, Enter i [yes] wołają [go]. Okno zamyka [go]
     * (przy błędzie zostaje otwarte, komunikat w polu). [message] – opis okna, [note] – widok nad polem.
     */
    fun input(c: Context, title: CharSequence, field: android.widget.EditText, yes: CharSequence = c.getText(android.R.string.ok), message: CharSequence? = null,
              note: View? = null, go: (AlertDialog) -> Unit): AlertDialog {
        val dialog = show(AlertDialog.Builder(c).setTitle(title).setMessage(message).setView(Fields.fieldBox(c, listOf(field), note))
            .setPositiveButton(yes, null).setNegativeButton(AppUi.text(c, "generic_cancel"), null))
        fun run() { if (dialog.isShowing) go(dialog) }
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener { run() }
        // Enter z klawiatury fizycznej przychodzi dwa razy (KEY_DOWN i KEY_UP) – liczy się puszczenie
        field.setOnEditorActionListener { _, _, event -> if (event == null || event.action == android.view.KeyEvent.ACTION_UP) run(); true }
        showKeyboard(dialog, field)
        return dialog
    }

    /** Pole wyszukiwania (bez ramki – [Fields.labeled]); [done] dostaje tekst po każdej zmianie. */
    fun search(c: Context, hint: CharSequence, text: CharSequence? = null, done: (String) -> Unit) = android.widget.EditText(c).apply {
        this.hint = hint
        setSingleLine()
        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH or android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
        setText(text)
        Ui.onText(this) { done(it.toString()) }
    }

    /** Akcja obok głównego przycisku ([Buttons.bottomBar], [more]); [danger] = na czerwono i zawsze na początku listy, [chosen] = bieżąca. */
    class Choice(val text: CharSequence, val danger: Boolean = false, val enabled: Boolean = true, val chosen: Boolean = false, val click: () -> Unit)

    /** Dodatkowe akcje okna (poza trzema przyciskami systemowymi) – w liście pod strzałką; wybór zamyka okno. */
    fun more(builder: AlertDialog.Builder, vararg choices: Choice): AlertDialog.Builder {
        extra[builder] = choices.toList()
        return builder
    }

    /**
     * Lista w kartach ([ListRows.card]) przy prawej krawędzi [anchor], a gdy pod nim brakuje miejsca – nad nim. Do sześciu pozycji widać całą,
     * dłuższa ma wysokość pięciu i pół pozycji i się przewija. Klawiatura zostaje na ekranie.
     */
    fun dropdown(anchor: View, choices: List<Choice>, closed: () -> Unit = {}) {
        val c = anchor.context
        fun dp(v: Int) = Ui.dp(c, v)
        val box = android.widget.LinearLayout(c).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            minimumWidth = dp(190)
        }
        fun shape() = android.graphics.drawable.GradientDrawable().apply {   // ciemniejsze tło widać w odstępach między kartami
            cornerRadius = dp(20).toFloat()
            setColor(AppUi.BACK)
        }
        val popup = android.widget.PopupWindow(android.widget.ScrollView(c).apply {
            addView(box)
            background = shape(); clipToOutline = true   // karty przycięte do rogów także w trakcie przewijania
            isScrollbarFadingEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true)
        for ((i, choice) in choices.withIndex()) box.addView(Ui.text(c, choice.text, 15f, false, if (choice.danger) AppUi.ERROR else if (choice.chosen) c.getColor(android.R.color.system_accent1_200) else c.getColor(AppUi.color(c, "text_primary"))).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            minHeight = dp(48)
            setPadding(dp(18), 0, dp(18), 0)
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            isEnabled = choice.enabled
            isSelected = choice.chosen
            if (!choice.enabled) setTextColor(currentTextColor and 0x00FFFFFF or 0x61000000)
            ListRows.card(this, i == 0, i == choices.size - 1, fill = AppUi.CARD)
            setOnClickListener { popup.dismiss(); choice.click() }
        }, android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { if (i > 0) topMargin = dp(2) })
        AppUi.applyFont(box)
        popup.setBackgroundDrawable(shape())
        popup.elevation = dp(8).toFloat()
        popup.inputMethodMode = android.widget.PopupWindow.INPUT_METHOD_NOT_NEEDED
        popup.setOnDismissListener { closed() }
        // stały rozmiar: przy WRAP_CONTENT system nie zna wymiarów przed pokazaniem i lista przy dolnej krawędzi wychodziła poza ekran
        val screen = android.graphics.Rect().also { anchor.getWindowVisibleDisplayFrame(it) }
        box.measure(View.MeasureSpec.makeMeasureSpec(screen.width(), View.MeasureSpec.AT_MOST), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        popup.width = box.measuredWidth
        val at = IntArray(2).also { anchor.getLocationOnScreen(it) }
        val below = screen.bottom - at[1] - anchor.height - dp(6)
        val above = at[1] - screen.top - dp(6)
        val row = box.getChildAt(0)?.measuredHeight ?: 0   // `top` kart jest zerem do pierwszego ułożenia, a karty są równe
        val rows = if (choices.size > 6) 5 * (row + dp(2)) + row / 2 else box.measuredHeight
        popup.height = minOf(rows, maxOf(below, above))
        val fits = popup.height <= below
        val edge = minOf(0, screen.right - dp(8) - at[0] - anchor.width)   // przycisk przy brzegu ekranu: lista 8 dp od brzegu
        popup.showAsDropDown(anchor, edge, if (fits) dp(6) else -(anchor.height + popup.height + dp(6)), android.view.Gravity.END)
    }

    /** FONT3: wybór jednej pozycji w przewijanym oknie z kartami (czcionki, podstawa motywu, klawisz) – lista rozwijana nie mieści wielu pozycji. [checked] = bieżąca (−1: brak), [groups] = nagłówek każdej pozycji; jedna grupa go nie ma. */
    fun pick(context: Context, title: CharSequence, labels: List<CharSequence>, checked: Int, groups: List<String>? = null, done: (Int) -> Unit) {
        val rows = ListRows.grouped(labels.indices.toList(), groups)
        val list = ListRows.dialogList(context, object : ListRows.DialogAdapter(context) {
            override fun getCount() = rows.size
            override fun isHeader(i: Int) = rows[i] is String
            override fun item(i: Int): View = rows[i].let { if (it is Int) text(labels[it], it == checked) else ListRows.header(c, it as String) }.also { AppUi.applyFont(it) }
        })
        val dialog = show(AlertDialog.Builder(context).setTitle(title).setView(list).setNegativeButton(AppUi.text(context, "generic_cancel"), null))
        list.setOnItemClickListener { _, _, i, _ -> (rows[i] as? Int)?.let { dialog.dismiss(); if (it != checked) done(it) } }
        if (checked > 2) list.setSelection(checked - 2)
    }

    /**
     * Wygląd okien jak w Material 3: tytuł (22 sp) wyraźnie większy od treści (15 sp, kolor drugorzędny),
     * przyciski – [splitButtons], jedna reguła dla wszystkich okien.
     */
    private fun style(dialog: AlertDialog, destructiveButton: Int?, more: List<Choice>) {
        AppUi.applyFont(dialog)
        val context = dialog.context
        val sp = TypedValue.COMPLEX_UNIT_SP
        val systemTitle = context.resources.getIdentifier("alertTitle", "id", "android")
        if (systemTitle != 0) dialog.findViewById<TextView>(systemTitle)?.apply {
            setTextSize(sp, 22f)
            setTextColor(context.getColor(AppUi.color(context, "text_primary")))
        }
        dialog.findViewById<TextView>(android.R.id.message)?.apply {
            setTextSize(sp, 15f)
            setLineSpacing(0f, 1.2f)
            setTextColor(context.getColor(android.R.color.system_neutral2_200))
        }
        splitButtons(dialog, destructiveButton, more)
    }

    /**
     * Przyciski okna: jeden – zwykły; dwa – połączone, lewy ([DialogInterface.BUTTON_NEGATIVE]) na ciemnym tle, prawy w akcencie albo czerwony
     * ([destructiveButton]); trzy i więcej – główny ze strzałką, reszta na liście. Przyciski systemowe zostają w oknie (tekst, stan i słuchacze
     * z `getButton` działają), te z listy są tylko ukryte. Odstęp: 16 dp od treści, 20 dp od dołu, po prawej równo z krawędzią pól (24 dp).
     */
    private fun splitButtons(dialog: AlertDialog, destructiveButton: Int?, more: List<Choice>) {
        val c = dialog.context
        fun dp(v: Int) = Ui.dp(c, v)
        fun kind(which: Int) = when (which) {
            destructiveButton -> AppUi.BTN_DESTRUCTIVE
            DialogInterface.BUTTON_POSITIVE -> AppUi.BTN_PRIMARY
            else -> AppUi.BTN_TONAL
        }
        val shown = listOf(DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEUTRAL, DialogInterface.BUTTON_NEGATIVE)
            .mapNotNull { which -> dialog.getButton(which)?.takeIf { it.visibility == View.VISIBLE }?.let { which to it } }
        val (first, main) = shown.firstOrNull() ?: return
        val bar = main.parent as? ViewGroup ?: return
        fun margins(v: View, start: Int, end: Int) {
            (v.layoutParams as? ViewGroup.MarginLayoutParams)?.let { it.marginStart = dp(start); it.marginEnd = dp(end); v.layoutParams = it }
        }
        when {
            shown.size == 1 && more.isEmpty() -> { Buttons.styleButton(main, kind(first)); margins(main, 6, 6) }
            shown.size == 2 && more.isEmpty() -> {
                val (which, other) = shown[1]
                Buttons.styleButton(other, kind(which), right = false); margins(other, 6, 0)
                Buttons.styleButton(main, kind(first), left = false); margins(main, 2, 6)
                Buttons.even(other, main)
            }
            else -> {
                Buttons.styleButton(main, kind(first), right = false); margins(main, 6, 0)
                val rest = shown.drop(1)
                for ((_, b) in rest) b.visibility = View.GONE
                val arrow = Buttons.chevron(c, kind(first)) {
                    // Anuluj na końcu, przed nim pozostałe akcje okna
                    val own = rest.map { (which, b) -> which to Choice(b.text, which == destructiveButton, b.isEnabled) { b.performClick() } }
                    own.filter { it.first != DialogInterface.BUTTON_NEGATIVE }.map { it.second } +
                        more.map { m -> Choice(m.text, m.danger, m.enabled) { m.click(); dialog.dismiss() } } +
                        own.filter { it.first == DialogInterface.BUTTON_NEGATIVE }.map { it.second }
                }
                bar.addView(arrow, bar.indexOfChild(main) + 1)
                margins(arrow, 2, 6)
            }
        }
        bar.setPaddingRelative(bar.paddingStart, maxOf(bar.paddingTop, dp(16)), maxOf(bar.paddingEnd, dp(18)), maxOf(bar.paddingBottom, dp(20)))
    }

    /** Klawiatura dla pola w nowo otwartym oknie: fokus i ponowne połączenie z IME po ułożeniu okna
     *  (inaczej mogła zostać klawiatura edytora z jego typem – tekstowa zamiast numerycznej). */
    @JvmStatic
    fun showKeyboard(dialog: AlertDialog, input: View) {
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        input.requestFocus()
        input.post {
            val imm = input.context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            input.requestFocus()
            imm.restartInput(input)
            imm.showSoftInput(input, 0)
        }
    }

    /** Tytuł ostrzeżenia: zwykły tytuł okna, bez ikony (jak w pozostałych oknach). */
    @JvmStatic
    fun title(builder: AlertDialog.Builder, title: CharSequence?): AlertDialog.Builder =
        builder.setIcon(0).setTitle(title)

    /** Kolory okien aplikacji: powierzchnia okna, tekst, tekst drugorzędny, linie, akcent, błąd (jak „Nie zapisuj”), [AppUi.fill] (ramka pola). */
    @JvmStatic
    fun dialogColors(c: Context): List<Int> {
        fun app(name: String, def: Int) = AppUi.id(c, name, "color").takeIf { it != 0 }?.let { c.getColor(it) } ?: def
        return listOf(AppUi.BACK, app("text_primary", 0xFFE6E0E9.toInt()), c.getColor(android.R.color.system_neutral2_200),
            app("text_secondary", 0xFF938F99.toInt()), app("accent_primary", 0xFFD0BCFF.toInt()), AppUi.ERROR, AppUi.fill(c))
    }
}
