package com.aor.droidedit.preferences

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.os.Bundle
import android.preference.PreferenceManager
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.inputmethod.EditorInfo
import android.view.Gravity
import android.view.KeyEvent
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import com.aor.droidedit.EditorKeys
import com.aor.droidedit.custom.HelpPageViewer
import com.aor.droidedit.theme.Theme
import com.aor.droidedit.util.FontTypes
import com.aor.droidedit.util.FontUtils
import com.code.ide.compat.AppUi
import com.code.ide.compat.EmmetSnippetsActivity
import com.code.ide.compat.ExtraRow
import com.code.ide.compat.ShortcutEditor
import com.code.ide.storage.StorageActivity

/**
 * Ustawienia (M4c): własny ekran zamiast PreferenceActivity z zagnieżdżonymi PreferenceScreen.
 * Te same klucze i typy w domyślnych SharedPreferences co w 1.0.0 (przełączniki boolean, listy i liczby jako
 * String, skróty jako CSV), więc edytor czyta je bez zmian. Podstrony to ta sama aktywność z [EXTRA_PAGE].
 */
class Preferences : Activity() {
    private lateinit var list: LinearLayout
    private lateinit var prefs: SharedPreferences
    private var page: String? = null
    private val dependents = ArrayList<Pair<String, View>>()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        prefs = PreferenceManager.getDefaultSharedPreferences(this)
        page = intent.getStringExtra(EXTRA_PAGE)
        when (page) {
            APPEARANCE -> "pref_cat_appearance"; EDITOR -> "pref_cat_editor"; SHORTCUTS -> "pref_cat_shortcuts"; else -> null
        }?.let { title = AppUi.text(this, it) }
        actionBar?.setDisplayHomeAsUpEnabled(true)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // pola liczb w wierszach nie łapią fokusu (ani klawiatury) przy otwarciu ekranu
            isFocusableInTouchMode = true
            descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
        }
        setContentView(ScrollView(this).apply { addView(list) })
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
    }

    override fun onResume() {
        super.onResume()
        rebuild()   // po powrocie z Motywów / Emmet / Pamięci – jak dawne onResume
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun rebuild() {
        list.removeAllViews()
        dependents.clear()
        when (page) {
            APPEARANCE -> appearance()
            EDITOR -> editor()
            SHORTCUTS -> shortcuts()
            else -> root()
        }
        updateDependents()
        AppUi.applyFont(list)
        list.requestFocus()
    }

    // --- strony ----------------------------------------------------------------------------------------------

    private fun root() {
        link("ic_menu_view", "pref_cat_appearance", "pref_cat_appearance_summary") { open(APPEARANCE) }
        link("ic_menu_edit", "pref_cat_editor", "pref_cat_editor_summary") { open(EDITOR) }
        link("ic_menu_sort_alphabetically", "pref_cat_shortcuts", "pref_cat_shortcuts_summary") { open(SHORTCUTS) }
        link("preferences", "emmet_snippets_title", "emmet_snippets_help") {
            startActivity(Intent(this, EmmetSnippetsActivity::class.java))
        }
        link("ic_fs_app", "storage_title", "storage_summary") { startActivity(Intent(this, StorageActivity::class.java)) }
        link("ic_help", "pref_help", "pref_help_summary") { startActivity(Intent(this, HelpPageViewer::class.java)) }
    }

    private fun appearance() {
        link(null, "pref_theme", "pref_theme_summary") { pickTheme() }
        link(null, "pref_custom_theme", "pref_custom_theme_summary") {
            startActivity(Intent(this, ThemePreferences::class.java))
        }
        val fonts = arrayOf(FontTypes.DroidSans, FontTypes.SourceCode, FontTypes.Anonymous, FontTypes.DejaVu)
        choice("fontFace", FontTypes.DroidSans, "pref_font_face", "pref_select_font_face", fonts, fonts)
        FontUtils.migrateSize(prefs)
        number(FontUtils.SIZE_KEY, FontUtils.SIZE_DEFAULT, "pref_font_size", "pref_select_font_size")
        switch("infoPanel", false, "pref_info_panel", "pref_info_panel_active", "pref_info_panel_inactive")
        switch("lowProfile", false, "pref_low_profile", "pref_low_profile_active", "pref_low_profile_inactive")
    }

    private fun editor() {
        switch("lineNumbers", true, "pref_line_numbers", "pref_show_line_numbers", "pref_hide_line_numbers")
        switch("syntaxHighlight", true, "pref_syntax_highlighting", "pref_syntax_highlighting_active",
            "pref_syntax_highlighting_inactive")
        switch("lineWrap", true, "pref_line_wrap", "pref_line_wrap_active", "pref_line_wrap_inactive")
        switch("extraKeys", false, "pref_extra_keys", "pref_extra_keys_active", "pref_extra_keys_inactive")
        switch(ExtraRow.PREF, true, "pref_action_keys", "pref_action_keys_active", "pref_action_keys_inactive")
        choice("lineBreak", "linux", "pref_line_break", "pref_line_break",
            arrayOf("Linux (\\n)", "Windows (\\r\\n)", "Mac OS (\\r)"), arrayOf("linux", "windows", "mac"))
        switch("readOnly", false, "pref_read_only", "pref_read_only_active", "pref_read_only_inactive")
        switch("spellCheck", false, "pref_spell_check", "pref_spell_check_active", "pref_spell_check_inactive")
        switch("spaceTab", false, "pref_space_tab", "pref_space_tab_active", "pref_space_tab_inactive")
        number("spaceTabSize", "2", "pref_space_tab_size", "pref_space_tab_size",
            dependsOn = "spaceTab")
        number("undoLevel", "100", "pref_undo_level", "pref_undo_level")
        number("highlightSize", "50", "pref_highlight_size", "pref_highlight_size")
    }

    private fun shortcuts() {
        header("shortcut_special_keys")
        switch("volumeUpAsCtrl", false, "pref_volume_up_as_ctrl", "pref_volume_up_as_ctrl_active", "pref_volume_up_as_ctrl_inactive")
        switch("volumeDownAsTab", false, "pref_volume_down_as_tab", "pref_volume_down_as_tab_active",
            "pref_volume_down_as_tab_inactive")
        switch("rawKeys", false, "pref_raw_keys", "pref_raw_keys_active", "pref_raw_keys_inactive")
        for ((category, items) in SHORTCUT_GROUPS) {
            header(category)
            for (s in items) shortcut(s)
        }
    }

    private fun open(target: String) = startActivity(Intent(this, Preferences::class.java).putExtra(EXTRA_PAGE, target))

    // --- wiersze ---------------------------------------------------------------------------------------------

    private fun t(name: String) = AppUi.text(this, name)

    private fun switch(key: String, def: Boolean, title: String, on: String, off: String, dependsOn: String? = null) {
        val sw = Switch(this).apply { isChecked = prefs.getBoolean(key, def); isClickable = false; isFocusable = false }
        lateinit var row: Row
        row = row(null, t(title), t(if (sw.isChecked) on else off), sw) {
            sw.isChecked = !sw.isChecked
            prefs.edit().putBoolean(key, sw.isChecked).apply()
            row.sub.text = t(if (sw.isChecked) on else off)
            updateDependents()
        }
        if (dependsOn != null) dependents.add(dependsOn to row.view)
    }

    /** Lista rozwijana obok tytułu (czcionka, kodowanie, koniec linii); bez opisu – tytuł wystarcza. */
    private fun choice(key: String, def: String, title: String, dialogTitle: String,
                       labels: Array<String>, values: Array<String>) {
        val spinner = Spinner(this, Spinner.MODE_DROPDOWN).apply {
            prompt = t(dialogTitle)
            adapter = object : ArrayAdapter<String>(this@Preferences, android.R.layout.simple_spinner_item, labels) {
                // wybrana wartość wyrównana do prawej (spinner ma szerokość najdłuższej pozycji)
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                    super.getView(position, convertView, parent).also {
                        (it as? TextView)?.run { gravity = Gravity.END or Gravity.CENTER_VERTICAL; textAlignment = View.TEXT_ALIGNMENT_VIEW_END }
                    }
            }.apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            setSelection(values.indexOf(prefs.getString(key, def)).coerceAtLeast(0), false)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (prefs.getString(key, def) != values[position]) prefs.edit().putString(key, values[position]).apply()
                    view?.let { AppUi.applyFont(it) }
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }
        row(null, t(title), null, spinner) { spinner.performClick() }
    }

    /** Liczba edytowana w polu obok tytułu (bez opisu); zapis przy każdej zmianie, puste pole wraca do zapisanej wartości. */
    private fun number(key: String, def: String, title: String, dialogTitle: String, dependsOn: String? = null) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            filters = arrayOf(InputFilter.LengthFilter(5))
            setSingleLine()
            gravity = Gravity.CENTER
            minEms = 3
            contentDescription = t(dialogTitle)
            setText(prefs.getString(key, def))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(e: Editable?) {
                    val v = e?.toString().orEmpty()
                    if (v.isNotEmpty() && v != prefs.getString(key, def)) prefs.edit().putString(key, v).apply()
                }
            })
            setOnFocusChangeListener { _, focus ->
                if (focus) selectAll() else if (text.isEmpty()) setText(prefs.getString(key, def))
            }
            setOnEditorActionListener { v, _, _ ->
                v.clearFocus()
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
                list.requestFocus()
                true
            }
        }
        val row = row(null, t(title), null, input) {
            input.requestFocus()
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(input, 0)
        }
        if (dependsOn != null) dependents.add(dependsOn to row.view)
    }

    private fun link(icon: String?, title: String, summary: String, click: () -> Unit) {
        val v = row(icon, t(title), t(summary), null, click = click).view
        if (page == null) v.setPadding(v.paddingLeft, dp(16), v.paddingRight, dp(16))   // menu główne: większe odstępy
    }

    private fun shortcut(s: ShortcutItem) {
        val def = Shortcut(s.default)
        lateinit var row: Row
        row = row(null, t(s.title), current(s.key, def).toString()) {
            editShortcut(s, def) { row.sub.text = current(s.key, def).toString() }
        }
    }

    private fun current(key: String, def: Shortcut): Shortcut = prefs.getString(key, null)?.let { Shortcut(it) } ?: def

    private fun updateDependents() {
        for ((key, view) in dependents) {
            val on = prefs.getBoolean(key, false)
            enable(view, on)
            view.alpha = if (on) 1f else 0.4f
        }
    }

    private fun enable(v: View, on: Boolean) {
        v.isEnabled = on
        if (v is ViewGroup) for (i in 0 until v.childCount) enable(v.getChildAt(i), on)
    }

    // --- okna ------------------------------------------------------------------------------------------------

    /**
     * Wybór motywu: karuzela kart (kod czcionką i rozmiarem edytora, wbudowane i własne razem). U góry nazwa motywu
     * karty na środku (zmienia się przy przewijaniu); na dole po lewej „Aktualny”, gdy na środku jest bieżący motyw,
     * po prawej Anuluj i Wybierz (wybiera kartę ze środka; dotknięcie karty też wybiera).
     */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun pickTheme() {
        val names = Theme.getThemeNames(this)
        val selected = prefs.getString(THEME, "0")?.toIntOrNull() ?: 0
        val screen = resources.displayMetrics.widthPixels
        val cardWidth = (screen * 0.8f).toInt()
        var dialog: AlertDialog? = null
        var centered = selected
        val heading = TextView(this).apply {
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22f)
            setTextColor(getColor(AppUi.id(this@Preferences, "text_primary", "color")))
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(24), dp(20), dp(24), dp(8))
        }
        val row = LinearLayout(this).apply { setPadding((screen - cardWidth) / 2, dp(8), (screen - cardWidth) / 2, dp(8)) }
        val scroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
        fun choose(i: Int) {
            prefs.edit().putString(THEME, i.toString()).apply()
            dialog?.dismiss()
        }
        for (i in names.indices) {
            val card = com.aor.droidedit.theme.ThemeCard(this).bind(Theme.getTheme(i, this), names[i], i == selected, showTitle = false)
            card.minimumHeight = (resources.displayMetrics.heightPixels * 0.42f).toInt()   // więcej miejsca na podgląd
            card.setOnClickListener { choose(i) }
            row.addView(card, LinearLayout.LayoutParams(cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { if (i > 0) marginStart = dp(12) })
        }
        fun nearest(): Int {
            val mid = scroll.scrollX + scroll.width / 2
            var best = 0; var dist = Int.MAX_VALUE
            for (i in 0 until row.childCount) {
                val c = row.getChildAt(i); val d = Math.abs(c.left + c.width / 2 - mid)
                if (d < dist) { dist = d; best = i }
            }
            return best
        }
        fun update(i: Int) {
            centered = i
            heading.text = names[i]
            dialog?.getButton(AlertDialog.BUTTON_NEUTRAL)?.visibility = if (i == selected) View.VISIBLE else View.INVISIBLE
        }
        fun centerOn(i: Int, smooth: Boolean) {
            val c = row.getChildAt(i.coerceIn(0, row.childCount - 1)) ?: return
            val x = c.left - (scroll.width - c.width) / 2
            if (smooth) scroll.smoothScrollTo(x, 0) else scroll.scrollTo(x, 0)
        }
        scroll.setOnScrollChangeListener { _, _, _, _, _ -> update(nearest()) }
        // przyciąganie do najbliższej karty po puszczeniu palca
        scroll.setOnTouchListener { _, ev ->
            if (ev.actionMasked == android.view.MotionEvent.ACTION_UP || ev.actionMasked == android.view.MotionEvent.ACTION_CANCEL) {
                scroll.post { centerOn(nearest(), true) }
            }
            false
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(heading)
            addView(scroll)
        }
        dialog = AppUi.show(AlertDialog.Builder(this)
            .setView(content)
            .setNeutralButton(t("theme_current"), null)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(t("theme_pick"), null))
        // „Aktualny” to napis, nie przycisk; Wybierz – karta ze środka
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.apply {
            isClickable = false; isFocusable = false; background = null
            setTextColor(getColor(AppUi.id(this@Preferences, "text_secondary", "color")))
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener { choose(centered) }
        // okno na całą szerokość ekranu – więcej miejsca na podgląd
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        update(selected)
        scroll.post { centerOn(selected, false) }
    }

    /** Okno skrótu (dawne ShortcutPreference): klawiatura fizyczna albo dotyk (ShortcutEditor), Usuń, Domyślny. */
    private fun editShortcut(s: ShortcutItem, def: Shortcut, changed: () -> Unit) {
        val view = layoutInflater.inflate(AppUi.id(this, "shortcut", "layout"), null)
        fun v(name: String): View = view.findViewById(AppUi.id(this, name, "id"))
        var shortcut = current(s.key, def)
        fun refresh() {
            (v("textKey") as TextView).text = shortcut.displayLabel
            (v("textAlt") as TextView).alpha = if (shortcut.isAltPressed) 1f else 0.5f
            (v("textCtrl") as TextView).alpha = if (shortcut.isCtrlPressed) 1f else 0.5f
            (v("textShift") as TextView).alpha = if (shortcut.isShiftPressed) 1f else 0.5f
        }
        var dialog: AlertDialog? = null
        fun store(value: Shortcut?) {
            if (value == null) prefs.edit().remove(s.key).apply() else prefs.edit().putString(s.key, value.toCSV()).apply()
            changed()
            dialog?.dismiss()
        }
        (v("buttonRemove") as Button).setOnClickListener { store(Shortcut(false, false, false, -1)) }
        (v("buttonDefault") as Button).setOnClickListener { store(null) }
        val sink = v("editTextFocusSink") as EditText
        if (prefs.getBoolean("rawKeys", false)) {
            sink.postDelayed({
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(sink, InputMethodManager.SHOW_FORCED)
            }, 200)
        } else sink.inputType = InputType.TYPE_NULL
        var volumeCtrl = false
        sink.setOnKeyListener { _, code, event ->
            fun ctrl() = volumeCtrl || event.isCtrlPressed
            when {
                code == KeyEvent.KEYCODE_VOLUME_UP -> {
                    if (event.action == KeyEvent.ACTION_DOWN) volumeCtrl = true
                    if (event.action == KeyEvent.ACTION_UP) volumeCtrl = false
                    true
                }
                event.isAltPressed && !ctrl() -> false
                code == KeyEvent.KEYCODE_BACK -> false
                code in MODIFIERS -> true
                else -> {
                    if (event.action == KeyEvent.ACTION_UP) {
                        shortcut = Shortcut(ctrl(), event.isShiftPressed, event.isAltPressed, event.keyCode)
                        refresh()
                    }
                    true
                }
            }
        }
        refresh()
        ShortcutEditor.attach(view, { shortcut }) { shortcut = it; refresh() }
        dialog = AppUi.show(AlertDialog.Builder(this)
            .setTitle(t(s.title))
            .setView(view)
            .setPositiveButton(android.R.string.ok) { _, _ -> store(shortcut) }
            .setNegativeButton(android.R.string.cancel, null))
    }

    // --- widoki ----------------------------------------------------------------------------------------------

    private fun dp(v: Int) = (resources.displayMetrics.density * v + 0.5f).toInt()

    private fun color(name: String, attr: Int): Int {
        val id = AppUi.id(this, name, "color")
        if (id != 0) return getColor(id)
        val a = obtainStyledAttributes(intArrayOf(attr))
        return try { a.getColor(0, 0xFF888888.toInt()) } finally { a.recycle() }
    }

    private fun header(key: String) {
        list.addView(TextView(this).apply {
            text = t(key)
            textSize = 13f
            setTextColor(color("accent_primary", android.R.attr.colorAccent))
            setPadding(dp(16), dp(20), dp(16), dp(6))
        })
    }

    private fun row(icon: String?, title: String, sub: String?, widget: View? = null,
                    click: () -> Unit): Row {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(64)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            val a = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
            background = a.getDrawable(0); a.recycle()
            setOnClickListener { if (isEnabled) click() }
        }
        val res = icon?.let { AppUi.id(this, it, "drawable") } ?: 0
        if (res != 0) line.addView(ImageView(this).apply {
            setImageResource(res)
            imageTintList = ColorStateList.valueOf(color("text_secondary", android.R.attr.textColorSecondary))
        }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(24) })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply {
            text = title; textSize = 16f
            setTextColor(color("text_primary", android.R.attr.textColorPrimary))
        })
        val subView = TextView(this).apply {
            text = sub; textSize = 13f
            setTextColor(color("text_secondary", android.R.attr.textColorSecondary))
            visibility = if (sub.isNullOrEmpty()) View.GONE else View.VISIBLE
        }
        texts.addView(subView)
        line.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (widget != null) line.addView(widget, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(16) })
        list.addView(line)
        return Row(line, subView)
    }

    private class Row(val view: View, val sub: TextView)

    class ShortcutItem(val key: String, val title: String, val default: String)

    companion object {
        const val EXTRA_PAGE = "com.code.ide.settings.page"
        private const val APPEARANCE = "appearance"
        private const val EDITOR = "editor"
        private const val SHORTCUTS = "shortcuts"
        private const val THEME = "themePrefId"
        private val MODIFIERS = setOf(KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT, KeyEvent.KEYCODE_SHIFT_LEFT,
            KeyEvent.KEYCODE_SHIFT_RIGHT, KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT)

        /** Kategorie i skróty z rejestru [EditorKeys.ACTIONS] (klucz, napis, domyślny CSV ctrl,shift,alt,kod). */
        @JvmField
        val SHORTCUT_GROUPS: List<Pair<String, List<ShortcutItem>>> = EditorKeys.GROUPS.map { g ->
            g to EditorKeys.ACTIONS.filter { it.group == g }.map { ShortcutItem(it.key, it.title, it.default) }
        }
    }
}
