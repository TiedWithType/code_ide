package com.code.ide.settings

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
import android.widget.Toast
import com.code.ide.editor.EditorKeys
import com.code.ide.help.HelpPageViewer
import com.code.ide.theme.Theme
import com.code.ide.util.CustomFonts
import com.code.ide.util.FontTypes
import com.code.ide.util.FontUtils
import com.code.ide.ui.AppUi
import com.code.ide.emmet.EmmetSnippets
import com.code.ide.emmet.CodeBlocksActivity
import com.code.ide.emmet.EmmetSnippetsActivity
import com.code.ide.editor.EditorAssist
import com.code.ide.ui.ExtraRow
import com.code.ide.settings.ShortcutEditor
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
        link("ic_assist_emmet", "snip_section_emmet", "pref_emmet_list_summary") {
            startActivity(Intent(this, EmmetSnippetsActivity::class.java))
        }
        link("ic_assist_snippet", "snip_section_blocks", "pref_blocks_list_summary") {
            startActivity(Intent(this, CodeBlocksActivity::class.java))
        }
        link("ic_fs_app", "storage_title", "storage_summary") { startActivity(Intent(this, StorageActivity::class.java)) }
        link("ic_help", "pref_help", "pref_help_summary") { startActivity(Intent(this, HelpPageViewer::class.java)) }
    }

    private fun appearance() {
        link(null, "pref_theme", "pref_theme_summary") { pickTheme() }
        link(null, "pref_custom_theme", "pref_custom_theme_summary") {
            startActivity(Intent(this, ThemePreferences::class.java))
        }
        // czcionki wbudowane, własne (files/fonts) i działania „Dodaj…”/„Usuń…” na końcu listy; krój pokazany tą czcionką
        val builtin = arrayOf(FontTypes.DroidSans, FontTypes.SourceCode, FontTypes.Anonymous, FontTypes.DejaVu)
        val custom = CustomFonts.list(this)
        val labels = builtin.toList() + custom.map { CustomFonts.label(it) } + t("custom_font_add") +
            (if (custom.isNotEmpty()) listOf(t("custom_font_remove")) else emptyList())
        val values = builtin.toList() + custom.map { CustomFonts.PREFIX + it } + FONT_ADD +
            (if (custom.isNotEmpty()) listOf(FONT_REMOVE) else emptyList())
        choice("fontFace", FontTypes.DroidSans, "pref_font_face", "pref_select_font_face", labels.toTypedArray(), values.toTypedArray(),
            face = { if (values[it].startsWith("@")) android.graphics.Typeface.DEFAULT else FontUtils.getTypeface(this, values[it]) }) { a ->
            if (a == FONT_ADD) pickFont() else removeFont(custom)
        }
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
        // asystent Emmet / bloków (dawniej na ekranie snippetów)
        val emmetPrefs = getSharedPreferences(EmmetSnippets.PREFS, 0)
        switch("suggestions", true, "pref_emmet_suggestions", "pref_emmet_suggestions_active", "pref_emmet_suggestions_inactive",
            store = emmetPrefs) { EditorAssist.dismiss(this) }
        switch("pairs", true, "pref_emmet_pairs", "pref_emmet_pairs_active", "pref_emmet_pairs_inactive",
            store = emmetPrefs) { EditorAssist.dismiss(this) }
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

    // --- własne czcionki ----------------------------------------------------------------------------------------

    private var importingFont = false

    private fun pickFont() {
        if (importingFont) return
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("font/ttf", "font/otf", "font/sfnt", "font/collection", "application/x-font-ttf",
                "application/x-font-otf", "application/vnd.ms-opentype", "application/octet-stream"))
        @Suppress("DEPRECATION") startActivityForResult(intent, REQUEST_FONT)
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQUEST_FONT || resultCode != RESULT_OK || uri == null || importingFont) return
        importingFont = true
        val app = applicationContext
        Thread {   // odczyt z SAF i wczytanie fontu poza wątkiem interfejsu
            val r = CustomFonts.import(app, uri)
            runOnUiThread {
                importingFont = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (r.file != null) {
                    prefs.edit().putString("fontFace", CustomFonts.PREFIX + r.file).apply()
                    Toast.makeText(this, AppUi.text(this, "custom_font_added", CustomFonts.label(r.file)), Toast.LENGTH_SHORT).show()
                    rebuild()
                } else {
                    val mb = (CustomFonts.MAX_BYTES / (1024 * 1024)).toInt()
                    val message = when (r.error) {
                        CustomFonts.Error.TOO_BIG -> AppUi.text(this, "custom_font_err_too_big", mb)
                        CustomFonts.Error.LIMIT -> AppUi.text(this, "custom_font_err_limit", CustomFonts.MAX_FILES)
                        CustomFonts.Error.WOFF -> t("custom_font_err_woff")
                        CustomFonts.Error.FORMAT -> t("custom_font_err_format")
                        else -> t("custom_font_err_read")
                    }
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    /** Lista własnych czcionek do usunięcia, potem potwierdzenie. */
    private fun removeFont(files: List<String>) {
        AppUi.show(AlertDialog.Builder(this)
            .setTitle(t("custom_font_remove_title"))
            .setItems(files.map { CustomFonts.label(it) }.toTypedArray<CharSequence>()) { _, which ->
                val file = files[which]
                AppUi.show(AppUi.destructive(AlertDialog.Builder(this), android.content.DialogInterface.BUTTON_POSITIVE)
                    .setMessage(AppUi.text(this, "custom_font_remove_confirm", CustomFonts.label(file)))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(t("custom_font_remove_title")) { _, _ ->
                        CustomFonts.remove(this, file)
                        Toast.makeText(this, t("custom_font_removed"), Toast.LENGTH_SHORT).show()
                        rebuild()
                    })
            })
    }

    // --- wiersze ---------------------------------------------------------------------------------------------

    private fun t(name: String) = AppUi.text(this, name)

    private fun switch(key: String, def: Boolean, title: String, on: String, off: String, dependsOn: String? = null,
                       store: android.content.SharedPreferences = prefs, after: (() -> Unit)? = null) {
        val sw = Switch(this).apply { isChecked = store.getBoolean(key, def); isClickable = false; isFocusable = false }
        lateinit var row: Row
        row = row(null, t(title), t(if (sw.isChecked) on else off), sw) {
            sw.isChecked = !sw.isChecked
            store.edit().putBoolean(key, sw.isChecked).apply()
            after?.invoke()
            row.sub.text = t(if (sw.isChecked) on else off)
            updateDependents()
        }
        if (dependsOn != null) dependents.add(dependsOn to row.view)
    }

    /** Lista rozwijana obok tytułu (czcionka, kodowanie, koniec linii); bez opisu – tytuł wystarcza. */
    private fun choice(key: String, def: String, title: String, dialogTitle: String,
                       labels: Array<String>, values: Array<String>, face: ((Int) -> android.graphics.Typeface)? = null,
                       action: ((String) -> Unit)? = null) {
        val spinner = Spinner(this, Spinner.MODE_DROPDOWN).apply {
            prompt = t(dialogTitle)
            adapter = object : ArrayAdapter<String>(this@Preferences, android.R.layout.simple_spinner_item, labels) {
                // wybrana wartość wyrównana do prawej (spinner ma szerokość najdłuższej pozycji)
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                    super.getView(position, convertView, parent).also {
                        (it as? TextView)?.run { gravity = Gravity.END or Gravity.CENTER_VERTICAL; textAlignment = View.TEXT_ALIGNMENT_VIEW_END }
                        typeface(it, position)
                    }
                override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
                    super.getDropDownView(position, convertView, parent).also { typeface(it, position) }
                // własna czcionka pozycji: oznaczona, żeby AppUi.applyFont jej nie nadpisał
                private fun typeface(v: View, position: Int) {
                    val f = face ?: return
                    (v as? TextView)?.typeface = f(position)
                    v.tag = AppUi.KEEP_FONT
                }
            }.apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            setSelection(values.indexOf(prefs.getString(key, def)).coerceAtLeast(0), false)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (values[position].startsWith("@")) {   // działanie, nie wartość: wybór wraca do zapisanego
                        setSelection(values.indexOf(prefs.getString(key, def)).coerceAtLeast(0), false)
                        action?.invoke(values[position])
                        return
                    }
                    if (prefs.getString(key, def) != values[position]) prefs.edit().putString(key, values[position]).apply()
                    if (face == null) view?.let { AppUi.applyFont(it) }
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
    private fun pickTheme() {
        val selected = prefs.getString(THEME, "0")?.toIntOrNull() ?: 0
        val authors = Theme.getThemeAuthors(this)
        com.code.ide.theme.ThemeCarousel.show(this, Theme.getThemeNames(this), { Theme.getTheme(it, this) }, selected, selected,
            t("theme_pick"), { authors.getOrNull(it) }) { prefs.edit().putString(THEME, it.toString()).apply() }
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
        private const val FONT_ADD = "@font-add"
        private const val FONT_REMOVE = "@font-remove"
        private const val REQUEST_FONT = 0x7e03
        private val MODIFIERS = setOf(KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT, KeyEvent.KEYCODE_SHIFT_LEFT,
            KeyEvent.KEYCODE_SHIFT_RIGHT, KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT)

        /** Kategorie i skróty z rejestru [EditorKeys.ACTIONS] (klucz, napis, domyślny CSV ctrl,shift,alt,kod). */
        @JvmField
        val SHORTCUT_GROUPS: List<Pair<String, List<ShortcutItem>>> = EditorKeys.GROUPS.map { g ->
            g to EditorKeys.ACTIONS.filter { it.group == g }.map { ShortcutItem(it.key, it.title, it.default) }
        }
    }
}
