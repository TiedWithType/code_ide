package com.code.ide.ui

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.graphics.Typeface
import android.graphics.Color
import android.util.TypedValue
import android.view.View
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.ViewGroup
import android.widget.TextView

/** Wspólne elementy wyglądu: czcionka aplikacji (Quicksand), okna dialogowe, napisy po nazwie zasobu. */
object AppUi {
    private var font: Typeface? = null

    /** Przycisk z nieodwracalnym skutkiem (usuń, nadpisz, odrzuć zmiany) danego buildera – czytany w [show]. */
    private val destructive = java.util.WeakHashMap<AlertDialog.Builder, Int>()
    private val extra = java.util.WeakHashMap<AlertDialog.Builder, List<Choice>>()

    /** Kolor przycisku destrukcyjnego: Material 3, rola „error” w ciemnym schemacie. */
    const val ERROR = 0xFFF2B8B5.toInt()
    /** Tekst na tle [ERROR] (rola onError ciemnego schematu M3) – czytelny także w jasnym motywie. */
    const val ON_ERROR = 0xFF601410.toInt()
    /** Linia podziału i obrys pól kodu (szary, półprzezroczysty – czytelny na jasnym i ciemnym tle). */
    const val DIVIDER = 0x33808080
    /** Obrys karty motywu i fala dotyku na niej (tło karty ma kolor motywu). */
    const val CARD_FRAME = 0x33FFFFFF

    /** Promień zaokrągleń jak w polach tekstowych (@dimen/r_toggle, 6 dp) – karty, pola kodu, paski. */
    @JvmStatic
    fun radius(c: Context): Float =
        id(c, "r_toggle", "dimen").takeIf { it != 0 }?.let { c.resources.getDimension(it) } ?: (6 * c.resources.displayMetrics.density)

    @JvmStatic
    fun id(context: Context, name: String, type: String): Int =
        context.resources.getIdentifier(name, type, context.packageName)

    /** Napis po nazwie ([Texts]); nieznana nazwa = sama nazwa (zamiast wyjątku). */
    @JvmStatic
    fun text(context: Context, name: String): String = Texts.get(context, name) ?: name

    @JvmStatic
    fun text(context: Context, name: String, vararg args: Any?): String = Texts.format(context, name, args) ?: name

    @JvmStatic
    fun font(context: Context): Typeface? {
        if (font == null) {
            val id = id(context, "app_default", "font")
            if (id != 0) font = try { context.resources.getFont(id) } catch (e: Exception) { null }
        }
        return font
    }

    @JvmStatic
    fun applyFont(dialog: AlertDialog) {
        val f = font(dialog.context) ?: return
        dialog.window?.let { fonts(it.decorView, f) }
    }

    @JvmStatic
    fun applyFont(view: View) {
        font(view.context)?.let { fonts(view, it) }
    }

    /** Kolor paska nawigacyjnego zgodny z tłem danego ekranu, także poza edytorem. */
    @JvmStatic
    @Suppress("DEPRECATION")
    fun applyNavigationBar(activity: android.app.Activity, color: Int) {
        val window = activity.window
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.navigationBarColor = color
        window.navigationBarDividerColor = color
        window.isNavigationBarContrastEnforced = false

        val lightBar = Color.luminance(color) > 0.179f
        val appearance = if (lightBar) WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS else 0
        window.insetsController?.setSystemBarsAppearance(
            appearance,
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        )
    }

    /**
     * targetSdk 35+: od Androida 15 system nie odsuwa już treści od pasków, wcięcia ekranu i klawiatury (przezroczyste paski pokazują tło okna).
     * Bez [place] odstęp dostaje cała treść ekranu. Starsze systemy odsuwają ją same.
     */
    fun fitBars(activity: android.app.Activity, place: ((android.graphics.Insets) -> Unit)? = null) {
        if (android.os.Build.VERSION.SDK_INT < 35) return
        val content = activity.findViewById<View>(android.R.id.content) ?: return
        content.setOnApplyWindowInsetsListener { v, insets ->
            val type = android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout() or android.view.WindowInsets.Type.ime()
            val b = insets.getInsets(type)
            if (place == null) v.setPadding(b.left, b.top, b.right, b.bottom) else place(b)
            android.view.WindowInsets.CONSUMED
        }
        content.requestApplyInsets()
    }

    /** Tło okna w kolorze motywu edytora (M7): przy przejściach i obrocie nie mignie inne tło. */
    @JvmStatic
    fun windowBackground(activity: android.app.Activity, color: Int) {
        activity.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(color))
    }

    /** Znacznik (View.tag) widoku z własną czcionką, np. kod w czcionce edytora – [applyFont] go pomija. */
    const val KEEP_FONT = "keep-font"

    private fun fonts(view: View, typeface: Typeface) {
        if (view.tag == KEEP_FONT) return
        if (view is TextView) view.typeface = Typeface.create(typeface, view.typeface?.style ?: Typeface.NORMAL)
        if (view is ViewGroup) for (i in 0 until view.childCount) fonts(view.getChildAt(i), typeface)
    }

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
                no: CharSequence = text(c, "generic_cancel"), other: Pair<CharSequence, () -> Unit>? = null, click: () -> Unit): AlertDialog {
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
        confirm(c, title, (listOf(text(c, "generic_delete_ask"), later ?: text(c, if (undo) "generic_delete_undo" else "generic_delete_final")) + notes.filterNotNull())
            .joinToString("\n"), text(c, "generic_yes"), no = text(c, "generic_no"), click = click)

    /**
     * Okno „wpisz jedną wartość”: pole [field] w ramce, klawiatura od razu, Enter i [yes] wołają [go]. Okno zamyka [go]
     * (przy błędzie zostaje otwarte, komunikat w polu). [message] – opis okna, [note] – widok nad polem.
     */
    fun input(c: Context, title: CharSequence, field: android.widget.EditText, yes: CharSequence = c.getText(android.R.string.ok), message: CharSequence? = null,
              note: View? = null, go: (AlertDialog) -> Unit): AlertDialog {
        val dialog = show(AlertDialog.Builder(c).setTitle(title).setMessage(message).setView(fieldBox(c, listOf(field), note))
            .setPositiveButton(yes, null).setNegativeButton(text(c, "generic_cancel"), null))
        fun run() { if (dialog.isShowing) go(dialog) }
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener { run() }
        // Enter z klawiatury fizycznej przychodzi dwa razy (KEY_DOWN i KEY_UP) – liczy się puszczenie
        field.setOnEditorActionListener { _, _, event -> if (event == null || event.action == android.view.KeyEvent.ACTION_UP) run(); true }
        showKeyboard(dialog, field)
        return dialog
    }

    /** Pole wyszukiwania (bez ramki – [labeled]); [done] dostaje tekst po każdej zmianie. */
    fun search(c: Context, hint: CharSequence, text: CharSequence? = null, done: (String) -> Unit) = android.widget.EditText(c).apply {
        this.hint = hint
        setSingleLine()
        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH or android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
        setText(text)
        Ui.onText(this) { done(it.toString()) }
    }

    /** Akcja obok głównego przycisku ([bottomBar], [more]); [danger] = na czerwono i zawsze na początku listy, [chosen] = bieżąca. */
    class Choice(val text: CharSequence, val danger: Boolean = false, val enabled: Boolean = true, val chosen: Boolean = false, val click: () -> Unit)

    /** Dodatkowe akcje okna (poza trzema przyciskami systemowymi) – w liście pod strzałką; wybór zamyka okno. */
    fun more(builder: AlertDialog.Builder, vararg choices: Choice): AlertDialog.Builder {
        extra[builder] = choices.toList()
        return builder
    }

    /**
     * Pasek na dole ekranu, oddzielony kreską: sam [main] na całą szerokość; z jedną akcją oba przyciski połączone, [main] po prawej;
     * z większą liczbą – [main] ze strzałką i listą. [main] wypełniony akcentem.
     */
    fun bottomBar(c: Context, main: TextView, vararg others: Choice): View {
        val gap = Ui.dp(c, 4)
        val row = android.widget.LinearLayout(c).apply {
            isBaselineAligned = false   // wyrównanie do linii bazowej przesuwało jeden z przycisków
            gravity = android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.END
            setPadding(3 * gap, 2 * gap, 3 * gap, 3 * gap)
        }
        fun part(v: View) = row.addView(v, android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { if (row.childCount > 0) marginStart = Ui.dp(c, 2) })
        when (others.size) {
            0 -> row.addView(main, android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            1 -> {
                val other = Ui.button(c, others[0].text, others[0].click)
                part(other); styleButton(other, BTN_TONAL, right = false)
                part(main); styleButton(main, BTN_PRIMARY, left = false)
                applyFont(row)
                even(other, main)
            }
            else -> {
                part(main); styleButton(main, BTN_PRIMARY, right = false)
                row.addView(chevron(c, BTN_PRIMARY) { others.toList() })
            }
        }
        return android.widget.LinearLayout(c).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            addView(View(c).apply { setBackgroundColor(DIVIDER) }, android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
            addView(row)
        }
    }

    /** Obie części równej szerokości – krótszy napis nie robi mniejszego przycisku. Razem najwyżej 260 dp: przy napisie szerszym niż 130 dp drugi przycisk jest węższy, bo w za ciasnym rzędzie system ustawia przyciski jeden pod drugim. */
    private fun even(a: TextView, b: TextView) {
        val any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val widest = listOf(a, b).maxOf { it.measure(any, any); it.measuredWidth }
        val width = minOf(widest, Ui.dp(a.context, 260) - widest).coerceAtLeast(0)
        for (v in listOf(a, b)) { v.minWidth = width; v.minimumWidth = width }
    }

    /** Prawa część przycisku dzielonego: strzałka, która rozwija listę pozostałych akcji. */
    private fun chevron(c: Context, kind: Int, choices: () -> List<Choice>) = android.widget.ImageButton(c).apply {
        val size = Ui.dp(c, 40)
        background = buttonShape(c, kind, left = false, right = true)
        val icon = android.graphics.drawable.RotateDrawable().apply {   // obraca się sama strzałka, nie tło z różnymi narożnikami
            drawable = Icons.get(c, "expand")
            fromDegrees = 0f; toDegrees = 180f
        }
        setImageDrawable(icon)
        imageTintList = android.content.res.ColorStateList.valueOf(if (kind == BTN_DESTRUCTIVE) ON_ERROR else Color.WHITE)
        scaleType = android.widget.ImageView.ScaleType.CENTER
        setPadding(0, 0, 0, 0)
        contentDescription = text(c, "toolbar_more")
        layoutParams = android.widget.LinearLayout.LayoutParams(size, size).apply { marginStart = Ui.dp(c, 2) }
        fun turn(to: Int) = android.animation.ValueAnimator.ofInt(icon.level, to).apply {
            duration = 150
            addUpdateListener { icon.level = it.animatedValue as Int }
        }.start()
        setOnClickListener { turn(10000); dropdown(this, choices().sortedByDescending { it.danger }) { turn(0) } }
    }

    /** Przycisk dzielony w wierszu listy: ikona [icon] = główna akcja, strzałka rozwija [choices]. */
    fun iconSplit(c: Context, icon: String, label: String, click: () -> Unit, choices: () -> List<Choice>) = android.widget.LinearLayout(c).apply {
        addView(android.widget.ImageButton(c).apply {
            background = buttonShape(c, BTN_PRIMARY, left = true, right = false)
            setImageDrawable(Icons.get(c, icon))
            imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            scaleType = android.widget.ImageView.ScaleType.CENTER
            setPadding(0, 0, 0, 0)
            contentDescription = label
            setOnClickListener { click() }
        }, android.widget.LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 40)))
        addView(chevron(c, BTN_PRIMARY, choices))
        for (i in 0 until childCount) getChildAt(i).isFocusable = false   // w ListView przycisk z fokusem blokuje dotknięcie wiersza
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
            setColor(c.getColor(android.R.color.system_neutral1_900))
        }
        val popup = android.widget.PopupWindow(android.widget.ScrollView(c).apply {
            addView(box)
            background = shape(); clipToOutline = true   // karty przycięte do rogów także w trakcie przewijania
            isScrollbarFadingEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true)
        for ((i, choice) in choices.withIndex()) box.addView(Ui.text(c, choice.text, 15f, false, if (choice.danger) ERROR else if (choice.chosen) c.getColor(android.R.color.system_accent1_200) else c.getColor(color(c, "text_primary"))).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            minHeight = dp(48)
            setPadding(dp(18), 0, dp(18), 0)
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            isEnabled = choice.enabled
            isSelected = choice.chosen
            if (!choice.enabled) setTextColor(currentTextColor and 0x00FFFFFF or 0x61000000)
            ListRows.card(this, i == 0, i == choices.size - 1, fill = c.getColor(android.R.color.system_neutral1_800))
            setOnClickListener { popup.dismiss(); choice.click() }
        }, android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { if (i > 0) topMargin = dp(2) })
        applyFont(box)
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

    /** Napis w kroju [face] (null = bez zmian); [applyFont] go nie nadpisuje. */
    fun inFace(text: CharSequence, face: Typeface?): CharSequence = if (face == null) text else android.text.SpannableString(text).apply {
        setSpan(android.text.style.TypefaceSpan(face), 0, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    /** FONT3: wybór jednej pozycji w przewijanym oknie z kartami (czcionki, podstawa motywu, klawisz) – lista rozwijana nie mieści wielu pozycji. [checked] = bieżąca (−1: brak). */
    fun pick(context: Context, title: CharSequence, labels: List<CharSequence>, checked: Int, done: (Int) -> Unit) {
        val list = ListRows.dialogList(context, object : ListRows.DialogAdapter(context) {
            override fun getCount() = labels.size
            override fun item(i: Int) = text(labels[i], i == checked).also { applyFont(it) }
        })
        val dialog = show(AlertDialog.Builder(context).setTitle(title).setView(list).setNegativeButton(text(context, "generic_cancel"), null))
        list.setOnItemClickListener { _, _, which, _ -> dialog.dismiss(); if (which != checked) done(which) }
        if (checked > 2) list.setSelection(checked - 2)
    }

    /**
     * Wygląd okien jak w Material 3: tytuł (22 sp) wyraźnie większy od treści (15 sp, kolor drugorzędny),
     * przyciski – [splitButtons], jedna reguła dla wszystkich okien.
     */
    private fun style(dialog: AlertDialog, destructiveButton: Int?, more: List<Choice>) {
        applyFont(dialog)
        val context = dialog.context
        val sp = TypedValue.COMPLEX_UNIT_SP
        val systemTitle = context.resources.getIdentifier("alertTitle", "id", "android")
        if (systemTitle != 0) dialog.findViewById<TextView>(systemTitle)?.apply {
            setTextSize(sp, 22f)
            setTextColor(context.getColor(color(context, "text_primary")))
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
            destructiveButton -> BTN_DESTRUCTIVE
            DialogInterface.BUTTON_POSITIVE -> BTN_PRIMARY
            else -> BTN_TONAL
        }
        val shown = listOf(DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEUTRAL, DialogInterface.BUTTON_NEGATIVE)
            .mapNotNull { which -> dialog.getButton(which)?.takeIf { it.visibility == View.VISIBLE }?.let { which to it } }
        val (first, main) = shown.firstOrNull() ?: return
        val bar = main.parent as? ViewGroup ?: return
        fun margins(v: View, start: Int, end: Int) {
            (v.layoutParams as? ViewGroup.MarginLayoutParams)?.let { it.marginStart = dp(start); it.marginEnd = dp(end); v.layoutParams = it }
        }
        when {
            shown.size == 1 && more.isEmpty() -> { styleButton(main, kind(first)); margins(main, 6, 6) }
            shown.size == 2 && more.isEmpty() -> {
                val (which, other) = shown[1]
                styleButton(other, kind(which), right = false); margins(other, 6, 0)
                styleButton(main, kind(first), left = false); margins(main, 2, 6)
                even(other, main)
            }
            else -> {
                styleButton(main, kind(first), right = false); margins(main, 6, 0)
                val rest = shown.drop(1)
                for ((_, b) in rest) b.visibility = View.GONE
                val arrow = chevron(c, kind(first)) {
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

    /**
     * SW1: przełącznik jak w ustawieniach systemu telefonu: pełny tor 44×24 dp z białą gałką 18 dp w środku. Włączony tor
     * w odcieniu akcentu systemu ([vivid]: paleta dla aplikacji jest bledsza niż kolor w ustawieniach), wyłączony neutralny;
     * kolory zmieniają się razem z motywem systemu. Widget z frameworka bez tych zmian rysuje stary wygląd, a przełącznik
     * ustawień należy do nakładki producenta.
     */
    @JvmStatic
    fun switch(c: Context): android.widget.Switch = android.widget.Switch(c).apply {
        fun px(v: Int) = Ui.dp(c, v)
        fun faded(color: Int) = (color and 0x00FFFFFF) or 0x61000000   // wyłączone okno: 38 %
        val on = fill(c)
        val off = c.getColor(android.R.color.system_neutral1_600)
        val states = arrayOf(intArrayOf(-android.R.attr.state_enabled, android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_checked), intArrayOf())
        val track = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = px(12).toFloat()
            color = android.content.res.ColorStateList(states, intArrayOf(faded(on), faded(off), on, off))
            setSize(px(44), px(24))
            setPadding(px(2), 0, px(2), 0)   // z marginesem gałki 1 dp: 3 dp odstępu od brzegu toru
        }
        val oval = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(android.graphics.Color.WHITE)
            setSize(px(18), px(18))
        }
        splitTrack = false
        showText = false
        thumbTintList = null
        trackTintList = null
        trackDrawable = track
        thumbDrawable = android.graphics.drawable.LayerDrawable(arrayOf(oval)).apply { setLayerInset(0, px(1), px(3), px(1), px(3)) }
        switchMinWidth = px(44)
    }

    /**
     * Ten sam odcień co [color], ale jasność (L* 50) i nasycenie jak na włączonym przełączniku ustawień; wzorzec ze zrzutu:
     * akcent #c8bde8 (nasycenie 25) → tor #7a6ac2 (49). Model CAM16, z którego system buduje paletę (warunki domyślne HCT).
     * Szara paleta (nasycenie < 4) zostaje szara.
     */
    @JvmStatic
    fun vivid(color: Int): Int {
        val fl = 0.3884814537800353; val nbb = 1.0169191804458755; val aw = 29.980997194447333
        val cz = 0.69 * 1.909169568483652; val base = Math.pow(1.64 - Math.pow(0.29, 0.18418651851244416), 0.73)
        val dr = 1.02117770275752; val dg = 0.9863077294280124; val db = 0.9339605082802299
        fun lin(shift: Int): Double {
            val v = (color shr shift and 0xFF) / 255.0
            return 100 * if (v <= 0.04045) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        fun adapt(v: Double): Double {
            val f = Math.pow(fl * Math.abs(v) / 100, 0.42)
            return Math.signum(v) * 400 * f / (f + 27.13)
        }
        fun restore(v: Double) =
            Math.signum(v) * 100 / fl * Math.pow(Math.max(0.0, 27.13 * Math.abs(v) / (400 - Math.abs(v))), 1 / 0.42)
        val r = lin(16); val g = lin(8); val b = lin(0)
        val x = 0.41233895 * r + 0.35762064 * g + 0.18051042 * b
        val y = 0.2126 * r + 0.7152 * g + 0.0722 * b
        val z = 0.01932141 * r + 0.11916382 * g + 0.95034478 * b
        val ra = adapt(dr * (0.401288 * x + 0.650173 * y - 0.051461 * z))
        val ga = adapt(dg * (-0.250268 * x + 1.204414 * y + 0.045854 * z))
        val ba = adapt(db * (-0.002079 * x + 0.048952 * y + 0.953127 * z))
        val p = (11 * ra - 12 * ga + ba) / 11; val q = (ra + ga - 2 * ba) / 9
        val hue = Math.atan2(q, p)
        val p1 = 50000.0 / 13 * 0.25 * (Math.cos(hue + 2) + 3.8) * nbb
        val j = 100 * Math.pow((40 * ra + 20 * ga + ba) / 20 * nbb / aw, cz)
        val t = p1 * Math.hypot(p, q) / ((20 * ra + 20 * ga + 21 * ba) / 20 + 0.305)
        val own = Math.pow(t, 0.9) * base * Math.sqrt(j / 100)
        val chroma = if (own < 4) own else Math.min(1.92 * own, 48.7)   // CAM16 daje szarościom śladowe nasycenie (ok. 2)
        // jasność J w CAM16 dla L* 50 (Y = 18,42) szukana połowieniem
        var lo = 1.0; var hi = 100.0
        var out = doubleArrayOf(0.0, 0.0, 0.0)
        repeat(30) {
            val mid = (lo + hi) / 2
            val tt = Math.pow(chroma / Math.sqrt(mid / 100) / base, 1 / 0.9)
            val p2 = aw * Math.pow(mid / 100, 1 / cz) / nbb
            val gamma = 23 * (p2 + 0.305) * tt / (23 * p1 + 11 * tt * Math.cos(hue) + 108 * tt * Math.sin(hue))
            val u = gamma * Math.cos(hue); val v = gamma * Math.sin(hue)
            val rf = restore((460 * p2 + 451 * u + 288 * v) / 1403) / dr
            val gf = restore((460 * p2 - 891 * u - 261 * v) / 1403) / dg
            val bf = restore((460 * p2 - 220 * u - 6300 * v) / 1403) / db
            out = doubleArrayOf(1.86206786 * rf - 1.01125463 * gf + 0.14918677 * bf,
                0.38752654 * rf + 0.62144744 * gf - 0.00897398 * bf, -0.01584150 * rf - 0.03412294 * gf + 1.04996444 * bf)
            if (out[1] < 18.42) lo = mid else hi = mid
        }
        fun channel(v: Double): Int {
            val c = v / 100
            return Math.round(255 * if (c <= 0.0031308) c * 12.92 else 1.055 * Math.pow(c, 1 / 2.4) - 0.055).toInt().coerceIn(0, 255)
        }
        val (x2, y2, z2) = out
        return (0xFF shl 24) or (channel(3.2413774792 * x2 - 1.5376652402 * y2 - 0.4988536626 * z2) shl 16) or
            (channel(-0.9691452513 * x2 + 1.8758853451 * y2 + 0.0415658500 * z2) shl 8) or
            channel(0.0556203500 * x2 - 0.2039552460 * y2 + 1.0571799111 * z2)
    }

    /** Wypełnienie w kolorze systemu, wspólne dla przełączników, tła przycisków i ramek pól; tekst na nim biały. */
    @JvmStatic
    fun fill(c: Context): Int = vivid(c.getColor(android.R.color.system_accent1_200))

    /** [fill] dla ikon (imageTintList). */
    @JvmStatic
    fun tint(c: Context): android.content.res.ColorStateList = android.content.res.ColorStateList.valueOf(fill(c))

    /** Pasek ekranu ze strzałką wstecz; strzałka i „⋮” w kolorze [fill] (systemowe ikony paska, więc po każdym układzie). */
    @JvmStatic
    fun homeBar(activity: android.app.Activity) {
        activity.actionBar?.setDisplayHomeAsUpEnabled(true) ?: return
        val id = activity.resources.getIdentifier("action_bar", "id", "android")
        val bar = activity.window.decorView.findViewById<View>(id) as? android.widget.Toolbar ?: return
        val color = fill(activity)
        bar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            bar.navigationIcon?.mutate()?.setTint(color)
            bar.overflowIcon?.mutate()?.setTint(color)
        }
    }

    const val BTN_PRIMARY = 0
    const val BTN_DESTRUCTIVE = 1
    const val BTN_OUTLINED = 2
    const val BTN_TONAL = 3

    /**
     * BTN1: wspólny wygląd przycisków okien i ekranów edycji: [BTN_PRIMARY] – tło [fill] i biały tekst (jak „Utwórz” w oknie plików),
     * [BTN_DESTRUCTIVE] – tło w kolorze błędu („Usuń”, „Nie zapisuj”), [BTN_OUTLINED] – ramka 1 dp, tekst w kolorze akcentu,
     * [BTN_TONAL] – ciemne tło („Anuluj”, lewa strona przycisku dzielonego). [left]/[right] = false: bok przylega do sąsiedniej części.
     */
    @JvmStatic
    @JvmOverloads
    fun styleButton(b: TextView, kind: Int, left: Boolean = true, right: Boolean = true) {
        val c = b.context
        val d = c.resources.displayMetrics.density
        b.background = buttonShape(c, kind, left, right)
        b.isAllCaps = false
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        b.setTextColor(when (kind) { BTN_OUTLINED -> fill(c); BTN_TONAL -> c.getColor(android.R.color.system_accent1_200); BTN_DESTRUCTIVE -> ON_ERROR; else -> Color.WHITE })
        b.minWidth = 0; b.minimumWidth = 0
        b.minHeight = (40 * d).toInt(); b.minimumHeight = (40 * d).toInt()
        b.setPadding((16 * d).toInt(), 0, (16 * d).toInt(), 0)
        b.maxLines = 1
    }

    /** Tło przycisku z falą dotyku; część przycisku dzielonego ma od strony sąsiada narożniki 4 dp. */
    private fun buttonShape(c: Context, kind: Int, left: Boolean, right: Boolean): android.graphics.drawable.Drawable {
        val l = Ui.dp(c, if (left) 20 else 4).toFloat()
        val r = Ui.dp(c, if (right) 20 else 4).toFloat()
        fun shape() = android.graphics.drawable.GradientDrawable().apply { cornerRadii = floatArrayOf(l, l, r, r, r, r, l, l) }
        val back = shape().apply {
            when (kind) {
                BTN_PRIMARY -> setColor(fill(c))
                BTN_DESTRUCTIVE -> setColor(ERROR)
                BTN_TONAL -> setColor(c.getColor(android.R.color.system_neutral2_800))
                else -> setStroke(Ui.dp(c, 1).coerceAtLeast(1), dialogColors(c)[3])
            }
        }
        val wave = if (kind == BTN_DESTRUCTIVE) (ON_ERROR and 0xFFFFFF) or 0x40000000 else 0x40FFFFFF
        return android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(wave), back, shape().apply { setColor(Color.WHITE) })
    }

    /** Pole wyboru w ramce ([labeledBox]) ze strzałką; dotknięcie otwiera okno wyboru. */
    fun select(c: Context, label: CharSequence, value: CharSequence?, click: () -> Unit): Pair<View, TextView> {
        val v = Ui.text(c, value ?: "", 14f, false, c.getColor(color(c, "accent_primary"))).apply {   // tekst jak w polach [outlinedField]
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = android.view.Gravity.CENTER_VERTICAL
            minHeight = Ui.dp(c, 42)
            setPadding(Ui.dp(c, 4), 0, 0, 0)
            val arrow = Icons.get(c, "expand")?.apply { setTint(c.getColor(color(c, "text_secondary"))) }
            setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, arrow, null)
            setOnClickListener { click() }
        }
        return labeledBox(v, label) to v
    }

    /** Przycisk filtra: wybrany wypełniony kolorem [fill], pozostałe z ramką. */
    fun styleChip(v: TextView, on: Boolean) {
        val c = v.context
        val d = c.resources.displayMetrics.density
        v.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 8 * d
            if (on) setColor(fill(c)) else setStroke(d.toInt().coerceAtLeast(1), c.getColor(color(c, "text_secondary")))
        }
        v.setTextColor(if (on) Color.WHITE else c.getColor(color(c, "text_primary")))
    }

    /**
     * Pole tekstowe okna w stylu Material 3 „outlined”: zaokrąglona ramka w kolorze [fill] (1 dp, w fokusie 2 dp),
     * bez podkreślenia (systemowe podkreślenie z kropką uchwytu wyglądało jak suwak), większy tekst.
     */
    @JvmStatic
    fun outlinedField(input: TextView) {
        val c = input.context
        val d = c.resources.displayMetrics.density
        input.background = fieldFrame(c)
        input.setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (4 * d).toInt())
        input.minimumHeight = (48 * d).toInt()
        input.gravity = android.view.Gravity.CENTER_VERTICAL
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        input.setTextColor(c.getColor(color(c, "accent_primary")))
        input.setHintTextColor(c.getColor(color(c, "text_secondary")))
    }

    /** Ramka pola tekstowego: kolor [fill], 1 dp, w fokusie 2 dp. */
    @JvmStatic
    fun fieldFrame(c: Context): android.graphics.drawable.Drawable {
        val d = c.resources.displayMetrics.density
        val color = fill(c)
        fun box(stroke: Float) = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = radius(c)
            setStroke((stroke * d).toInt(), color)
        }
        return android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), box(2f))
            addState(intArrayOf(), box(1f))
        }
    }

    /**
     * Pole z etykietą na ramce (jak „Nazwa pliku” w oknie plików): ramka outlined, etykieta w kolorze akcentu przecina jej
     * górną krawędź. [background] = kolor tła pod etykietą (domyślnie tło okna dialogowego). Podpowiedź pola przechodzi do etykiety.
     */
    @JvmStatic
    @JvmOverloads
    fun labeled(input: android.widget.EditText, label: CharSequence = input.hint ?: "", background: Int? = null): android.widget.FrameLayout {
        val c = input.context
        input.hint = null
        outlinedField(input)
        return tagged(input, label, background ?: dialogColors(c)[0])
    }

    /**
     * Treść okna z polami [labeled] jedno pod drugim: 24 dp po bokach, 12 dp między polami (etykieta dodaje swoje 8 dp),
     * 8 dp pod nimi. [header] = widok nad polami.
     */
    @JvmStatic
    fun fieldBox(c: Context, inputs: List<android.widget.EditText>, header: View? = null): android.widget.LinearLayout {
        val d = c.resources.displayMetrics.density
        return android.widget.LinearLayout(c).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding((24 * d).toInt(), (12 * d).toInt(), (24 * d).toInt(), (8 * d).toInt())
            header?.let { addView(it) }
            for (input in inputs) addView(labeled(input), android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { if (childCount > 0) topMargin = (12 * d).toInt() })
        }
    }

    /**
     * Dowolny widok (np. lista rozwijana) w ramce jak pole tekstowe, z etykietą na ramce – ten sam wygląd co [labeled].
     * [background] = kolor tła pod etykietą (domyślnie tło ekranu).
     */
    @JvmStatic
    @JvmOverloads
    fun labeledBox(child: View, label: CharSequence, under: Int? = null): android.widget.FrameLayout {
        val c = child.context
        val d = c.resources.displayMetrics.density
        val radius = radius(c)
        val bg = under ?: screenBackground(c)
        val frame = android.widget.FrameLayout(c).apply {
            minimumHeight = (48 * d).toInt()
            setPadding((8 * d).toInt(), (4 * d).toInt(), (8 * d).toInt(), (2 * d).toInt())
            this.background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = radius
                setStroke((1 * d).toInt(), fill(c))
            }
            addView(child, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER_VERTICAL))
        }
        return tagged(frame, label, bg)
    }

    /** [child] z etykietą [label] na górnej krawędzi ramki. */
    private fun tagged(child: View, label: CharSequence, bg: Int): android.widget.FrameLayout {
        val c = child.context
        val d = c.resources.displayMetrics.density
        val tag = TextView(c).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(c.getColor(color(c, "accent_primary")))
            setBackgroundColor(bg)
            setPadding((5 * d).toInt(), 0, (5 * d).toInt(), 0)
            includeFontPadding = false
        }
        matchBackground(tag)
        return android.widget.FrameLayout(c).apply {
            clipChildren = false
            addView(child, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * d).toInt() })
            addView(tag, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.TOP or android.view.Gravity.START).apply { marginStart = (16 * d).toInt() })
        }
    }

    /**
     * Etykieta na ramce ma tło dokładnie takie jak to, na czym leży pole: po dołączeniu do okna szuka koloru tła
     * w rodzicach, a na końcu w tle okna (w oknach dialogowych to kształt w kolorze powierzchni, który bywa inny niż
     * atrybut motywu). Kolor wyliczony wcześniej zostaje, gdy niczego nie znajdzie.
     */
    private fun matchBackground(tag: View) {
        tag.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.post { colorUnder(v)?.let { v.setBackgroundColor(it) } }
            }
            override fun onViewDetachedFromWindow(v: View) {}
        })
    }

    private fun colorUnder(v: View): Int? {
        var p = v.parent
        while (p is View) {
            drawableColor(p.background)?.let { return it }
            p = p.parent
        }
        return drawableColor(v.rootView.background)
    }

    private fun drawableColor(d: android.graphics.drawable.Drawable?): Int? = when (d) {
        null -> null
        is android.graphics.drawable.ColorDrawable -> d.color.takeIf { android.graphics.Color.alpha(it) == 255 }
        is android.graphics.drawable.GradientDrawable -> d.color?.defaultColor?.takeIf { android.graphics.Color.alpha(it) == 255 }
        is android.graphics.drawable.DrawableWrapper -> drawableColor(d.drawable)
        is android.graphics.drawable.LayerDrawable -> (0 until d.numberOfLayers).firstNotNullOfOrNull { drawableColor(d.getDrawable(it)) }
        else -> null
    }

    /** Kolor tła ekranu aktywności (tło etykiety pól poza oknami dialogowymi). */
    @JvmStatic
    fun screenBackground(context: Context): Int = TypedValue().let { tv ->
        if (context.theme.resolveAttribute(android.R.attr.colorBackground, tv, true)) tv.data else context.getColor(color(context, "app_background"))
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

    internal fun color(context: Context, name: String): Int =
        id(context, name, "color").takeIf { it != 0 } ?: android.R.color.white

    /** Tytuł ostrzeżenia: zwykły tytuł okna, bez ikony (jak w pozostałych oknach). */
    @JvmStatic
    fun title(builder: AlertDialog.Builder, title: CharSequence?): AlertDialog.Builder =
        builder.setIcon(0).setTitle(title)

    /** Kolory okien aplikacji: powierzchnia okna, tekst, tekst drugorzędny, linie, akcent, błąd (jak „Nie zapisuj”), [fill] (ramka pola). */
    @JvmStatic
    fun dialogColors(c: Context): List<Int> {
        fun app(name: String, def: Int) = AppUi.id(c, name, "color").takeIf { it != 0 }?.let { c.getColor(it) } ?: def
        val surface = android.util.TypedValue().let { tv ->
            if (c.theme.resolveAttribute(android.R.attr.colorBackgroundFloating, tv, true) && tv.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                && tv.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT) tv.data else app("app_background", 0xFF2B2930.toInt())
        }
        return listOf(surface, app("text_primary", 0xFFE6E0E9.toInt()), c.getColor(android.R.color.system_neutral2_200),
            app("text_secondary", 0xFF938F99.toInt()), app("accent_primary", 0xFFD0BCFF.toInt()), AppUi.ERROR, fill(c))
    }
}
