package com.code.ide.settings

import com.code.ide.document.LineBreaks
import com.code.ide.textops.Indents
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
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import com.code.ide.editor.EditorKeys
import com.code.ide.help.HelpPageViewer
import com.code.ide.plugin.Plugins
import com.code.ide.plugin.PluginsActivity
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
            else -> null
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
            else -> root()
        }
        updateDependents()
        ListRows.cards(list)
        AppUi.applyFont(list)
        list.requestFocus()
    }

    // --- strony ----------------------------------------------------------------------------------------------

    private fun root() {
        link("ic_set_theme", "pref_cat_appearance", "pref_cat_appearance_summary") { open(APPEARANCE) }
        link("ic_menu_edit", "pref_cat_editor", "pref_cat_editor_summary") { open(EDITOR) }
        link("ic_plugin", "plugins_title", "plugins_summary") { startActivity(Intent(this, PluginsActivity::class.java)) }
        gap()
        link("ic_menu_sort_alphabetically", "pref_cat_shortcuts", "pref_cat_shortcuts_summary") { open(SHORTCUTS) }
        link("ic_assist_emmet", "snip_section_emmet", "pref_emmet_list_summary") {
            startActivity(Intent(this, EmmetSnippetsActivity::class.java))
        }
        link("ic_assist_snippet", "snip_section_blocks", "pref_blocks_list_summary") {
            startActivity(Intent(this, CodeBlocksActivity::class.java))
        }
        gap()
        link("ic_fs_app", "storage_title", "storage_summary") { startActivity(Intent(this, StorageActivity::class.java)) }
        link("ic_sheet_update", "update_title", "update_summary") { open(UPDATES) }
        link("ic_help", "pref_help", "pref_help_summary") { startActivity(Intent(this, HelpPageViewer::class.java)) }
    }

    /** Aktualizacje: wersja stable, tryb (pytaj/automatycznie), sprawdzanie przy starcie, „Sprawdź teraz”. */
    private fun updates() {
        val code = Updater.currentCode(this)
        row("ic_set_info", t("update_installed"), Updater.currentName(this)) {}
        // REL1: w wierszu skrót opisu (bez znaczników), dotknięcie – podgląd Markdown
        var notes: String? = null
        val notesRow = row("ic_set_notes", t("update_release_notes"), t("update_checking")) {
            notes?.let { com.code.ide.preview.PreviewActivity.notes(this, t("update_release_notes"), it,
                com.code.ide.preview.PreviewActivity.Button(getString(android.R.string.ok))) }
        }
        notesRow.sub.maxLines = 3
        notesRow.sub.ellipsize = android.text.TextUtils.TruncateAt.END
        Updater.currentNotes(this) { text ->
            if (isFinishing || isDestroyed) return@currentNotes
            notes = text
            notesRow.sub.text = com.code.ide.update.Markdown.plain(text)
        }
        gap()
        choice(Updater.KEY_MODE, Updater.MODE_ASK, "update_mode",
            arrayOf(t("update_mode_ask"), t("update_mode_auto")), arrayOf(Updater.MODE_ASK, Updater.MODE_AUTO), icon = "ic_set_download")
        switch("ic_set_schedule", Updater.KEY_ON_START, true, "update_on_start", "update_on_start_on", "update_on_start_off")
        gap()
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
        header("plugins_themes")
        // pełne nazwy napisów (nie sklejane) – apply.py sprawdza, czy każdy "…_summary" istnieje
        fun theme(icon: String, name: String, summary: String, mode: String) =
            link(icon, name, summary) { startActivity(Intent(this, ThemePreferences::class.java).putExtra(ThemePreferences.EXTRA_MODE, mode)) }
        theme("ic_set_theme", "theme_pick", "theme_pick_summary", ThemePreferences.PICK)
        theme("ic_menu_add_snippet", "theme_create", "theme_create_summary", ThemePreferences.CREATE)
        theme("ic_menu_edit", "theme_edit", "theme_edit_summary", ThemePreferences.EDIT)
        header("pref_font_face")
        // Czcionka edytora
        FontUtils.selected(this)   // nazwa z 2.x („DM Mono”) → czcionka z pluginu
        val custom = CustomFonts.list(this)
        val plugin = Plugins.fonts(this)
        val labels = listOf(t("font_system")) + FontUtils.builtinNames(this) + plugin.map { it.label } + custom.map { CustomFonts.label(it) }
        val values = listOf(FontTypes.DroidSans) + FontUtils.builtinNames(this) + plugin.map { it.value } + custom.map { CustomFonts.PREFIX + it }
        fun current() = values.indexOf(prefs.getString("fontFace", FontTypes.DroidSans)).coerceAtLeast(0)
        fun named(i: Int) = AppUi.inFace(labels[i], FontUtils.getTypeface(this, values[i]))
        // motyw z własną czcionką ma pierwszeństwo przed tym wyborem
        fun sub(i: Int) = android.text.TextUtils.concat(named(i), " · ", t("pref_font_note"))
        lateinit var row: Row
        var pending = -1   // ostatnio wybrana pozycja (czeka na pobranie czcionki)
        row = row("ic_set_font", t("pref_font_family"), labels[current()]) {
            AppUi.pick(this, t("pref_select_font_face"), labels.indices.map { named(it) }, current()) { i ->
                pending = i
                fun apply() { prefs.edit().putString("fontFace", values[i]).apply(); row.sub.text = sub(i) }
                // FONT2: czcionka do pobrania – zapis po pobraniu, o ile w tym czasie nie wybrano innej (AUD2.3-1)
                if (!com.code.ide.util.GoogleFonts.gate(this, values[i]) { ok -> if (ok && pending == i) apply() }) apply()
            }
        }
        row.sub.text = sub(current())
        number(FontUtils.SIZE_KEY, FontUtils.SIZE_DEFAULT, "pref_font_size", "pref_select_font_size", icon = "ic_set_font_size", note = "4–72 sp")
        header("pref_group_screen")
        switch("ic_set_count", "infoPanel", false, "pref_info_panel", "pref_info_panel_active", "pref_info_panel_inactive")
        switch("ic_set_awake", "keepScreenOn", false, "pref_keep_screen", "pref_keep_screen_active", "pref_keep_screen_inactive")
    }

    private fun editor() {
        header("pref_group_view")
        switch("ic_set_lines", "lineNumbers", true, "pref_line_numbers", "pref_show_line_numbers", "pref_hide_line_numbers")
        switch("ic_set_syntax", "syntaxHighlight", true, "pref_syntax_highlighting", "pref_syntax_highlighting_active",
            "pref_syntax_highlighting_inactive")
        switch("ic_set_wrap", "lineWrap", true, "pref_line_wrap", "pref_line_wrap_active", "pref_line_wrap_inactive")
        header("pref_group_writing")
        switch("ic_sheet_read_only", "readOnly", false, "pref_read_only", "pref_read_only_active", "pref_read_only_inactive")
        switch("ic_sheet_spell", "spellCheck", false, "pref_spell_check", "pref_spell_check_active", "pref_spell_check_inactive")
        header("pref_group_keys")
        switch("ic_sheet_keys", "extraKeys", false, "pref_extra_keys", "pref_extra_keys_active", "pref_extra_keys_inactive")
        switch("ic_set_bar", ExtraRow.PREF, true, "pref_action_keys", "pref_action_keys_active", "pref_action_keys_inactive", dependsOn = "extraKeys")
        header("pref_group_assist")
        val emmetPrefs = getSharedPreferences(EmmetSnippets.PREFS, 0)
        switch("ic_assist_emmet", "suggestions", true, "pref_emmet_suggestions", "pref_emmet_suggestions_active", "pref_emmet_suggestions_inactive",
            store = emmetPrefs) { EditorAssist.dismiss(this) }
        switch("ic_set_pairs", "pairs", true, "pref_emmet_pairs", "pref_emmet_pairs_active", "pref_emmet_pairs_inactive",
            store = emmetPrefs) { EditorAssist.dismiss(this) }
        header("pref_group_indent")
        switch("ic_set_space", "spaceTab", false, "pref_space_tab", "pref_space_tab_active", "pref_space_tab_inactive")
        number("spaceTabSize", "2", "pref_space_tab_size", "pref_space_tab_size",
            dependsOn = "spaceTab", digits = 1, icon = "ic_set_indent", note = "${Indents.MIN}–${Indents.MAX}")
        choice(LineBreaks.PREF, LineBreaks.AUTO, "pref_line_break",
            arrayOf(t("pref_line_break_auto"), "LF (Linux, Android)", "CR+LF (Windows)", t("pref_line_break_cr")),
            arrayOf(LineBreaks.AUTO, LineBreaks.LF, LineBreaks.WINDOWS, LineBreaks.MAC), icon = "ic_set_line_break")
        header("pref_group_limits")
        number("undoLevel", "100", "pref_undo_level", "pref_undo_level", icon = "undo", note = t("pref_undo_level_summary"))
        number("highlightSize", "50", "pref_highlight_size", "pref_highlight_size", icon = "ic_set_speed", note = t("pref_highlight_size_summary"))
    }

    private fun shortcuts() {
        header("shortcut_special_keys")
        switch("ic_set_volume_up", "volumeUpAsCtrl", false, "pref_volume_up_as_ctrl", "pref_volume_up_as_ctrl_active", "pref_volume_up_as_ctrl_inactive")
        switch("ic_set_volume_down", "volumeDownAsTab", false, "pref_volume_down_as_tab", "pref_volume_down_as_tab_active",
            "pref_volume_down_as_tab_inactive")
        switch("ic_set_keyboard", "rawKeys", false, "pref_raw_keys", "pref_raw_keys_active", "pref_raw_keys_inactive")
        for ((category, items) in SHORTCUT_GROUPS) {
            header(category)
            for (s in items) shortcut(s)
        }
    }

    private fun open(target: String) = startActivity(Intent(this, Preferences::class.java).putExtra(EXTRA_PAGE, target))

    // --- wiersze ---------------------------------------------------------------------------------------------

    private fun t(name: String) = AppUi.text(this, name)
    private fun t(name: String, vararg args: Any) = String.format(AppUi.text(this, name), *args)

    private fun switch(icon: String?, key: String, def: Boolean, title: String, on: String, off: String, dependsOn: String? = null,
                       store: android.content.SharedPreferences = prefs, after: (() -> Unit)? = null) {
        val sw = AppUi.switch(this).apply { isChecked = store.getBoolean(key, def); isClickable = false; isFocusable = false }
        lateinit var row: Row
        row = row(icon, t(title), t(if (sw.isChecked) on else off), sw) {
            sw.isChecked = !sw.isChecked
            store.edit().putBoolean(key, sw.isChecked).apply()
            after?.invoke()
            row.sub.text = t(if (sw.isChecked) on else off)
            updateDependents()
        }
        if (dependsOn != null) dependents.add(dependsOn to row.view)
    }

    /** Wartość z listy przy prawej krawędzi, strzałka na końcu; za długa kończy się „…”, nazwa opcji ma pierwszeństwo ([ListRows.row]). */
    private fun choice(key: String, def: String, title: String, labels: Array<String>, values: Array<String>, icon: String? = null) {
        fun index() = values.indexOf(prefs.getString(key, def)).coerceAtLeast(0)
        val arrow = getDrawable(AppUi.id(this, "ic_set_dropdown", "drawable"))
        val value = TextView(this).apply {
            text = labels[index()]
            textSize = 14f
            setTextColor(ListRows.color(context, "text_primary", android.R.attr.textColorPrimary))
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
            setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, arrow, null)
            compoundDrawablePadding = dp(8)
            compoundDrawableTintList = android.content.res.ColorStateList.valueOf(
                ListRows.color(context, "text_secondary", android.R.attr.textColorSecondary))
        }
        row(icon, t(title), null, value) {
            PopupMenu(this, value, Gravity.END).apply {
                labels.forEachIndexed { i, label -> menu.add(1, i, i, label).isChecked = i == index() }
                menu.setGroupCheckable(1, true, true)
                setOnMenuItemClickListener {
                    prefs.edit().putString(key, values[it.itemId]).apply()
                    value.text = labels[it.itemId]
                    true
                }
                show()
            }
        }
    }

    /** Liczba edytowana w polu obok tytułu, [note] = zakres albo jednostka; zapis przy każdej zmianie, puste pole wraca do zapisanej wartości. */
    private fun number(key: String, def: String, title: String, dialogTitle: String, dependsOn: String? = null, digits: Int = 5, icon: String? = null,
                       note: String? = null) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            filters = arrayOf(InputFilter.LengthFilter(digits))
            setSingleLine()
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            minEms = 2
            // tło pola ma 4 dp pustego brzegu: podkreślenie i liczba kończą się równo z przełącznikami
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = dp(12); marginEnd = -dp(4) }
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
        val row = row(icon, t(title), note, input) {
            input.requestFocus()
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(input, 0)
        }
        if (dependsOn != null) dependents.add(dependsOn to row.view)
    }

    private fun link(icon: String?, title: String, summary: String, click: () -> Unit) {
        row(icon, t(title), t(summary), null, click = click)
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
            ListRows.dim(view, on)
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

    /** Koniec grupy kart na stronie bez nagłówków. */
    private fun gap() = list.addView(ListRows.gap(this))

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
        /** Kategorie i skróty z rejestru [EditorKeys.ACTIONS] (klucz, napis, domyślny CSV ctrl,shift,alt,kod). */
        @JvmField
        val SHORTCUT_GROUPS: List<Pair<String, List<ShortcutItem>>> = EditorKeys.GROUPS.map { g ->
            g to EditorKeys.ACTIONS.filter { it.group == g }.map { ShortcutItem(it.key, it.title, it.default) }
        }
    }
}
