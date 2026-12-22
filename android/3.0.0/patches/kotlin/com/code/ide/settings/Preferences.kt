package com.code.ide.settings

import com.code.ide.update.Updater
import com.code.ide.ui.Ui
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.preference.PreferenceManager
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.inputmethod.EditorInfo
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.code.ide.editor.EditorKeys
import com.code.ide.help.HelpPageViewer
import com.code.ide.plugin.Plugins
import com.code.ide.theme.ThemeFonts
import com.code.ide.util.CustomFonts
import com.code.ide.util.FontTypes
import com.code.ide.util.FontUtils
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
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
            APPEARANCE -> "pref_cat_appearance"; EDITOR -> "pref_cat_editor"; SHORTCUTS -> "pref_cat_shortcuts"; UPDATES -> "update_title"
            SYNTAX -> "custom_modes_title"; FONTS -> "custom_font_manage"; else -> null
        }?.let { title = AppUi.text(this, it) }
        AppUi.homeBar(this)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // pola liczb w wierszach nie łapią fokusu (ani klawiatury) przy otwarciu ekranu
            isFocusableInTouchMode = true
            descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
        }
        setContentView(ScrollView(this).apply { addView(list) })
        AppUi.applyNavigationBar(this, AppUi.screenBackground(this))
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
            UPDATES -> updates()
            SYNTAX -> customModes()
            FONTS -> customFonts()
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
        link("ic_sheet_update", "update_title", "update_summary") { open(UPDATES) }
        link("ic_help", "pref_help", "pref_help_summary") { startActivity(Intent(this, HelpPageViewer::class.java)) }
    }

    /** Aktualizacje: wersja stable, tryb (pytaj/automatycznie), sprawdzanie przy starcie, „Sprawdź teraz”. */
    private fun updates() {
        val code = Updater.currentCode(this)
        row(null, t("update_installed"), Updater.currentName(this)) {}
        // REL1: w wierszu skrót opisu (bez znaczników), dotknięcie – podgląd Markdown
        var notes: String? = null
        val notesRow = row(null, t("update_release_notes"), t("update_checking")) {
            notes?.let { com.code.ide.update.ReleaseNotes.show(this, t("update_release_notes"), it) }
        }
        notesRow.sub.maxLines = 3
        notesRow.sub.ellipsize = android.text.TextUtils.TruncateAt.END
        Updater.currentNotes(this) { text ->
            if (isFinishing || isDestroyed) return@currentNotes
            notes = text
            notesRow.sub.text = com.code.ide.update.Markdown.plain(text)
        }
        choice(Updater.KEY_MODE, Updater.MODE_ASK, "update_mode", "update_mode",
            arrayOf(t("update_mode_ask"), t("update_mode_auto")), arrayOf(Updater.MODE_ASK, Updater.MODE_AUTO))
        switch(Updater.KEY_ON_START, true, "update_on_start", "update_on_start_on", "update_on_start_off")
        val last = Updater.lastCheck(this)
        lateinit var status: Row
        status = row("ic_sheet_update", t("update_check_now"),
            if (last == 0L) t("update_never") else t("update_last", android.text.format.DateUtils.getRelativeTimeSpanString(last))) {
            status.sub.text = t("update_checking")
            Updater.check(this) { r ->
                if (isFinishing || isDestroyed) return@check
                when (r) {
                    is Updater.Result.Available -> { status.sub.text = t("update_available", r.release.name); Updater.offer(this, r.release) }
                    is Updater.Result.UpToDate -> status.sub.text = t("update_up_to_date", r.name)
                    is Updater.Result.Failed -> status.sub.text = r.message
                }
            }
        }
    }

    private fun appearance() {
        link(null, "pref_theme", "pref_theme_summary") {
            startActivity(Intent(this, ThemePreferences::class.java).putExtra(ThemePreferences.EXTRA_PICK, true))
        }
        link(null, "pref_custom_theme", "pref_custom_theme_summary") {
            startActivity(Intent(this, ThemePreferences::class.java))
        }
        // Czcionka edytora
        FontUtils.selected(this)   // nazwa z 2.x („DM Mono”) → czcionka z pluginu
        val custom = CustomFonts.list(this)
        val plugin = Plugins.fonts(this)
        val labels = listOf(FontTypes.DroidSans) + FontUtils.builtinNames(this) + plugin.map { it.label } + custom.map { CustomFonts.label(it) }
        val values = listOf(FontTypes.DroidSans) + FontUtils.builtinNames(this) + plugin.map { it.value } + custom.map { CustomFonts.PREFIX + it }
        choice("fontFace", FontTypes.DroidSans, "pref_font_face", "pref_select_font_face", labels.toTypedArray(), values.toTypedArray(),
            face = { FontUtils.getTypeface(this, values[it]) },
            gate = { v, done -> com.code.ide.util.GoogleFonts.gate(this, v, done) }) { }
        number(FontUtils.SIZE_KEY, FontUtils.SIZE_DEFAULT, "pref_font_size", "pref_select_font_size")
        switch("infoPanel", false, "pref_info_panel", "pref_info_panel_active", "pref_info_panel_inactive")
        switch("lowProfile", false, "pref_low_profile", "pref_low_profile_active", "pref_low_profile_inactive")
        link(null, "plugins_title", "plugins_summary") { startActivity(Intent(this, com.code.ide.plugin.PluginsActivity::class.java)) }
        link(null, "custom_font_manage", "custom_font_manage_summary") { open(FONTS) }   // FONTS1: osobny ekran jak własne tryby
        link(null, "custom_modes_title", "custom_modes_summary") { open(SYNTAX) }   // SYN2
    }

    private fun editor() {
        switch("lineNumbers", true, "pref_line_numbers", "pref_show_line_numbers", "pref_hide_line_numbers")
        switch("syntaxHighlight", true, "pref_syntax_highlighting", "pref_syntax_highlighting_active",
            "pref_syntax_highlighting_inactive")
        switch("lineWrap", true, "pref_line_wrap", "pref_line_wrap_active", "pref_line_wrap_inactive")
        switch("extraKeys", false, "pref_extra_keys", "pref_extra_keys_active", "pref_extra_keys_inactive")
        switch(ExtraRow.PREF, true, "pref_action_keys", "pref_action_keys_active", "pref_action_keys_inactive")
        switch("readOnly", false, "pref_read_only", "pref_read_only_active", "pref_read_only_inactive")
        switch("spellCheck", false, "pref_spell_check", "pref_spell_check_active", "pref_spell_check_inactive")
        switch("spaceTab", false, "pref_space_tab", "pref_space_tab_active", "pref_space_tab_inactive")
        // asystent Emmet / bloków (dawniej na ekranie snippetów)
        val emmetPrefs = getSharedPreferences(EmmetSnippets.PREFS, 0)
        switch("suggestions", true, "pref_emmet_suggestions", "pref_emmet_suggestions_active", "pref_emmet_suggestions_inactive",
            store = emmetPrefs) { EditorAssist.dismiss(this) }
        switch("pairs", true, "pref_emmet_pairs", "pref_emmet_pairs_active", "pref_emmet_pairs_inactive",
            store = emmetPrefs) { EditorAssist.dismiss(this) }
        // przełączniki → znak końca wiersza → liczby
        choice("lineBreak", "linux", "pref_line_break", "pref_line_break",
            arrayOf("Linux (\\n)", "Windows (\\r\\n)", "Mac OS (\\r)"), arrayOf("linux", "windows", "mac"))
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

    // --- czcionki i składnie spoza aplikacji (tylko lista; dodaje i usuwa ekran Pluginy) -----------------------

    private fun customFonts() {
        val owned = ThemeFonts.allOwned(this)
        val fonts = Plugins.fonts(this).map { it.label to it.plugin } +
            CustomFonts.list(this).filter { it !in owned }.map { CustomFonts.label(it) to t("plugin_legacy") }
        if (fonts.isEmpty()) { row(null, t("custom_font_empty"), null) {}; return }
        header("custom_font_installed")
        for ((label, plugin) in fonts) row(null, label, plugin) {}
    }

    private fun customModes() {
        val modes = Plugins.active(this).flatMap { p -> p.content.modes.map { (name, label) -> Triple(label, name, p.manifest.name to p.content.globs[name]) } } +
            com.code.ide.syntax.CustomModes.list(this).map { Triple(it.label, it.name, t("plugin_legacy") to (it.glob to it.firstLine)) }
        if (modes.isEmpty()) { row(null, t("custom_modes_empty"), null) {}; return }
        header("custom_modes_installed")
        for ((label, name, source) in modes) {
            val (plugin, globs) = source
            row(null, label, listOf(plugin, name, globs?.first.orEmpty(), globs?.second.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · ")) {}
        }
    }

    // --- wiersze ---------------------------------------------------------------------------------------------

    private fun t(name: String) = AppUi.text(this, name)
    private fun t(name: String, vararg args: Any) = String.format(AppUi.text(this, name), *args)

    private fun switch(key: String, def: Boolean, title: String, on: String, off: String, dependsOn: String? = null,
                       store: android.content.SharedPreferences = prefs, after: (() -> Unit)? = null) {
        val sw = AppUi.switch(this).apply { isChecked = store.getBoolean(key, def); isClickable = false; isFocusable = false }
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
                       gate: ((String, (Boolean) -> Unit) -> Boolean)? = null, action: ((String) -> Unit)? = null) {
        var pendingPick = -1   // ostatnio wybrana pozycja (czeka na pobranie czcionki)
        val spinner = Spinner(this, Spinner.MODE_DROPDOWN).apply {
            prompt = t(dialogTitle)
            adapter = object : ArrayAdapter<String>(this@Preferences, android.R.layout.simple_spinner_item, labels) {
                // wybrana wartość wyrównana do prawej (spinner ma szerokość najdłuższej pozycji)
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                    super.getView(position, convertView, parent).also {
                        (it as? TextView)?.run {
                            gravity = Gravity.END or Gravity.CENTER_VERTICAL; textAlignment = View.TEXT_ALIGNMENT_VIEW_END
                            oneLine(this); maxWidth = resources.displayMetrics.widthPixels / 2   // FONT1: długa nazwa nie wypycha tytułu
                        }
                        typeface(it, position)
                    }
                override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
                    super.getDropDownView(position, convertView, parent).also { (it as? TextView)?.let(::oneLine); typeface(it, position) }
                private fun oneLine(v: TextView) { v.isSingleLine = true; v.ellipsize = android.text.TextUtils.TruncateAt.END }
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
                    // FONT2: czcionka do pobrania – zapis i wybór dopiero po pobraniu (bez Usług Google: wybór wraca)
                    val chosen = position
                    pendingPick = chosen
                    if (gate?.invoke(values[position]) { ok ->
                            // zapis tylko, gdy użytkownik nie wybrał w tym czasie innej pozycji (AUD2.3-1)
                            if (ok && pendingPick == chosen) {
                                prefs.edit().putString(key, values[chosen]).apply()
                                setSelection(chosen, false)
                            }
                        } == true) {
                        setSelection(values.indexOf(prefs.getString(key, def)).coerceAtLeast(0), false)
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
        row = row(null, t(s.title), ShortcutEditor.label(this, current(s.key, def))) {
            editShortcut(s, def) { row.sub.text = ShortcutEditor.label(this, current(s.key, def)) }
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

    /** Okno skrótu: ShortcutEditor.show; null = domyślny (wpis usunięty). */
    private fun editShortcut(s: ShortcutItem, def: Shortcut, changed: () -> Unit) {
        ShortcutEditor.show(this, t(s.title), current(s.key, def), prefs.getBoolean("rawKeys", false)) { value ->
            if (value == null) prefs.edit().remove(s.key).apply() else prefs.edit().putString(s.key, value.toCSV()).apply()
            changed()
        }
    }

    // --- widoki ----------------------------------------------------------------------------------------------

    private fun dp(v: Int) = Ui.dp(this, v)

    private fun header(key: String) {
        list.addView(ListRows.header(this, t(key)))
    }

    private fun row(icon: String?, title: String, sub: String?, widget: View? = null,
                    click: () -> Unit): Row {
        val r = ListRows.row(this, icon, title, sub, widget, click = click)
        list.addView(r.view)
        return Row(r.view, r.sub)
    }

    private class Row(val view: View, val sub: TextView)

    class ShortcutItem(val key: String, val title: String, val default: String)

    companion object {
        const val EXTRA_PAGE = "com.code.ide.settings.page"
        private const val APPEARANCE = "appearance"
        private const val EDITOR = "editor"
        private const val SHORTCUTS = "shortcuts"
        const val UPDATES = "updates"
        private const val SYNTAX = "syntax"
        private const val FONTS = "fonts"
        /** Kategorie i skróty z rejestru [EditorKeys.ACTIONS] (klucz, napis, domyślny CSV ctrl,shift,alt,kod). */
        @JvmField
        val SHORTCUT_GROUPS: List<Pair<String, List<ShortcutItem>>> = EditorKeys.GROUPS.map { g ->
            g to EditorKeys.ACTIONS.filter { it.group == g }.map { ShortcutItem(it.key, it.title, it.default) }
        }
    }
}
