package com.code.ide.settings

import com.code.ide.ui.Screen
import com.code.ide.textops.Indents
import com.code.ide.textops.SaveTidy
import com.code.ide.update.Updater
import com.code.ide.ui.Ui
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import com.code.ide.editor.EditorKeys
import com.code.ide.editor.EditorToolbar
import com.code.ide.help.HelpPageViewer
import com.code.ide.extension.Extensions
import com.code.ide.extension.ExtensionsActivity
import com.code.ide.util.FontTypes
import com.code.ide.util.FontUtils
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
import com.code.ide.ui.Notice
import com.code.ide.emmet.EmmetSnippets
import com.code.ide.emmet.CodeBlocksActivity
import com.code.ide.emmet.EmmetSnippetsActivity
import com.code.ide.editor.EditorAssist
import com.code.ide.editor.ExtraKeys
import com.code.ide.storage.StorageActivity
import com.code.ide.extension.ExtensionTool
import com.code.ide.tools.Bun
import com.code.ide.tools.Programs
import com.code.ide.tools.ToolViews
import com.code.ide.tools.Tools
import com.code.ide.util.Prefs

/**
 * Ustawienia (M4c): własny ekran zamiast PreferenceActivity z zagnieżdżonymi PreferenceScreen.
 * Te same klucze i typy w domyślnych SharedPreferences co w 1.0.0 (przełączniki boolean, listy i liczby jako
 * String, skróty jako CSV), więc edytor czyta je bez zmian. Podstrony to ta sama aktywność z [EXTRA_PAGE].
 */
class Preferences : Screen() {
    private lateinit var prefs: SharedPreferences
    private var page: String? = null
    private val dependents = ArrayList<Pair<String, View>>()
    private var testing = false
    /** Narzędzia na ekranie (Tool.key) i odświeżenie ich wierszy. */
    private val shownTools = LinkedHashMap<String, (Tools.Tool) -> Unit>()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        prefs = Prefs.of(this)
        page = intent.getStringExtra(EXTRA_PAGE)
        when (page) {
            APPEARANCE -> "pref_cat_appearance"; EDITOR -> "pref_cat_editor"; SHORTCUTS -> "pref_cat_shortcuts"; UPDATES -> "update_title"; TOOLS -> "extensions_tools"
            else -> null
        }?.let { title = AppUi.text(this, it) }
        list.apply {
            // pola liczb w wierszach nie łapią fokusu (ani klawiatury) przy otwarciu ekranu
            isFocusableInTouchMode = true
            descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
        }
        showList()
        if (page == APPEARANCE) Extensions.watch(this, ::rebuild)   // lista czcionek
        if (page == TOOLS) Extensions.watch(this, ::refreshTools)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
    }

    override fun onResume() {
        super.onResume()
        if (page == TOOLS) Programs.watcher = ::refreshTools
        rebuild()   // po powrocie z Motywów / Emmet / Pamięci – jak dawne onResume
    }

    override fun onPause() {
        if (page == TOOLS) Programs.watcher = null
        super.onPause()
    }

    private fun rebuild() {
        list.removeAllViews()
        dependents.clear()
        shownTools.clear()
        when (page) {
            APPEARANCE -> appearance()
            EDITOR -> editor()
            SHORTCUTS -> shortcuts()
            UPDATES -> updates()
            TOOLS -> tools()
            else -> root()
        }
        updateDependents()
        styleList()
        list.requestFocus()
    }

    // --- strony ----------------------------------------------------------------------------------------------

    private fun root() {
        link("palette", "pref_cat_appearance", "pref_cat_appearance_summary") { open(APPEARANCE) }
        link("edit", "pref_cat_editor", "pref_cat_editor_summary") { open(EDITOR) }
        link("extension", "extensions_title", "extensions_summary") { startActivity(Intent(this, ExtensionsActivity::class.java)) }
        if (Tools.all(this).isNotEmpty()) link("tools", "extensions_tools", "tools_summary") { open(TOOLS) }
        gap()
        link("command", "pref_cat_shortcuts", "pref_cat_shortcuts_summary") { open(SHORTCUTS) }
        link("emmet", "snip_section_emmet", "pref_emmet_list_summary") {
            startActivity(Intent(this, EmmetSnippetsActivity::class.java))
        }
        link("blocks", "snip_section_blocks", "pref_blocks_list_summary") {
            startActivity(Intent(this, CodeBlocksActivity::class.java))
        }
        gap()
        link("app_storage", "storage_title", "storage_summary") { startActivity(Intent(this, StorageActivity::class.java)) }
        link("update", "update_title", "update_summary") { open(UPDATES) }
        link("help", "pref_help", "pref_help_summary") { startActivity(Intent(this, HelpPageViewer::class.java)) }
    }

    /** Aktualizacje: wersja stable, tryb (pytaj/automatycznie), sprawdzanie przy starcie, „Sprawdź teraz”. */
    private fun updates() {
        val code = Updater.currentCode(this)
        row("info", t("update_installed"), Updater.currentName(this)) {}
        // REL1: w wierszu skrót opisu (bez znaczników), dotknięcie – podgląd Markdown
        var notes: String? = null
        val notesRow = row("notes", t("update_release_notes"), t("update_checking")) {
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
            arrayOf(t("update_mode_ask"), t("update_mode_auto")), arrayOf(Updater.MODE_ASK, Updater.MODE_AUTO), icon = "download")
        switch("launch", Updater.KEY_ON_START, true, "update_on_start", "update_on_start_on", "update_on_start_off")
        gap()
        val last = Updater.lastCheck(this)
        lateinit var status: ListRows.Row
        status = row("update", t("update_check_now"),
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
        header("extensions_themes")
        // pełne nazwy napisów (nie sklejane) – apply.py sprawdza, czy każdy "…_summary" istnieje
        fun theme(icon: String, name: String, summary: String, mode: String) =
            link(icon, name, summary) { startActivity(Intent(this, ThemePreferences::class.java).putExtra(ThemePreferences.EXTRA_MODE, mode)) }
        theme("palette", "theme_pick", "theme_pick_summary", ThemePreferences.PICK)
        theme("add", "theme_create", "theme_create_summary", ThemePreferences.CREATE)
        theme("edit", "theme_edit", "theme_edit_summary", ThemePreferences.EDIT)
        header("pref_font_face")
        // Czcionka edytora
        val fonts = FontPicker(this, t("pref_select_font_face"), FontPicker.Item(FontTypes.DroidSans, t("font_system")), FontPicker.shared(this))
        fun current() = prefs.getString("fontFace", FontTypes.DroidSans)
        lateinit var row: ListRows.Row
        row = row("font", t("pref_font_family"), "") {
            fonts.show(current()) { prefs.edit().putString("fontFace", it).apply(); row.sub.text = fonts.shown(it) }
        }
        row.sub.text = fonts.shown(current())
        row.sub.visibility = View.VISIBLE
        number(FontUtils.SIZE_KEY, FontUtils.SIZE_DEFAULT, "pref_font_size", "pref_select_font_size", icon = "font_size", note = "4–72 sp")
        header("pref_group_screen")
        switch("count", "infoPanel", false, "pref_info_panel", "pref_info_panel_active", "pref_info_panel_inactive")
        switch("awake", "keepScreenOn", false, "pref_keep_screen", "pref_keep_screen_active", "pref_keep_screen_inactive")
    }

    private fun editor() {
        header("pref_group_view")
        switch("lines", "lineNumbers", true, "pref_line_numbers", "pref_show_line_numbers", "pref_hide_line_numbers")
        switch("code", "syntaxHighlight", true, "pref_syntax_highlighting", "pref_syntax_highlighting_active",
            "pref_syntax_highlighting_inactive")
        switch("wrap", "lineWrap", true, "pref_line_wrap", "pref_line_wrap_active", "pref_line_wrap_inactive")
        number(EditorToolbar.SHOWN, EditorToolbar.SHOWN_DEFAULT, "pref_tabs", "pref_tabs", digits = 2, icon = "outline", note = t("pref_tabs_summary"))
        header("pref_group_writing")
        switch("read_only", "readOnly", false, "pref_read_only", "pref_read_only_active", "pref_read_only_inactive")
        switch("spell", "spellCheck", false, "pref_spell_check", "pref_spell_check_active", "pref_spell_check_inactive")
        header("pref_group_keys")
        switch("keys", "extraKeys", false, "pref_extra_keys", "pref_extra_keys_active", "pref_extra_keys_inactive")
        switch("bar", ExtraKeys.PREF, true, "pref_action_keys", "pref_action_keys_active", "pref_action_keys_inactive", dependsOn = "extraKeys")
        header("pref_group_assist")
        val emmetPrefs = getSharedPreferences(EmmetSnippets.PREFS, 0)
        switch("emmet", "suggestions", true, "pref_emmet_suggestions", "pref_emmet_suggestions_active", "pref_emmet_suggestions_inactive",
            store = emmetPrefs) { EditorAssist.dismiss(this) }
        switch("notes", EditorAssist.WORDS, true, "pref_assist_words", "pref_assist_words_active", "pref_emmet_suggestions_inactive",
            store = emmetPrefs) { EditorAssist.dismiss(this) }
        switch("code", EditorAssist.KEYWORDS, true, "pref_assist_keywords", "pref_assist_keywords_active", "pref_emmet_suggestions_inactive",
            store = emmetPrefs) { EditorAssist.dismiss(this) }
        switch("keys", EditorAssist.SPACE, false, "pref_assist_space", "pref_assist_space_active", "pref_assist_space_inactive",
            store = emmetPrefs) { EditorAssist.dismiss(this) }
        switch("pairs", "pairs", true, "pref_emmet_pairs", "pref_emmet_pairs_active", "pref_emmet_pairs_inactive",
            store = emmetPrefs) { EditorAssist.dismiss(this) }
        header("pref_group_indent")
        switch("space", "spaceTab", false, "pref_space_tab", "pref_space_tab_active", "pref_space_tab_inactive")
        number("spaceTabSize", "2", "pref_space_tab_size", "pref_space_tab_size",
            digits = 1, icon = "indent", note = t("pref_space_tab_size_note", Indents.MIN, Indents.MAX))
        switch("save", SaveTidy.PREF, false, "pref_save_tidy", "pref_save_tidy_note", "pref_save_tidy_note")
        header("pref_group_limits")
        number("undoLevel", "100", "pref_undo_level", "pref_undo_level", icon = "undo", note = t("pref_undo_level_summary"))
        number("highlightSize", "50", "pref_highlight_size", "pref_highlight_size", icon = "speed", note = t("pref_highlight_size_summary"))
    }

    /** Narzędzia z włączonych rozszerzeń: kiedy działają, a pod każdym jego ustawienia z manifestu. */
    private fun tools() {
        val all = Tools.all(this)
        if (all.isEmpty()) { list.addView(ListRows.note(this, t("tools_none"))); return }
        if (all.any { it.tool.format.isNotEmpty() || it.tool.check.isNotEmpty() }) header("tools_when")   // sam program nie ma tu nic
        if (all.any { it.tool.format.isNotEmpty() }) switch("save", Tools.ON_SAVE, false, "tools_on_save", "tools_on_save_on", "tools_off")
        if (all.any { it.tool.check.isNotEmpty() }) switch("spell", Tools.CHECK, true, "tools_check", "tools_check_on", "tools_off")
        for (it in all) tool(it)
    }

    /** Wiersze zostają przy zmianie ustawień ([refreshTools]), więc przełączniki się animują. */
    private fun tool(shown: Tools.Tool) {
        var tool = shown
        val store = Extensions.store(this)
        val id = tool.extension.id
        list.addView(ListRows.header(this, tool.name))
        tool.tool.program?.let { return program(shown, it) }
        fun state() = if (tool.extension.approved(tool.name)) ToolViews.summary(this, tool.tool) else t("tool_waiting")
        val sw = AppUi.switch(this).apply { isChecked = tool.runs; isClickable = false; isFocusable = false }
        val main = row("extension", tool.name, state(), sw) {
            val e = tool.extension
            if (tool.runs || e.approved(tool.name)) store.setTool(id, tool.name, !tool.runs)
            else ToolViews.ask(this, tool.tool, e.manifest.name, e.manifest.author, changed = e.tool(tool.name).approved.isNotEmpty()) {
                store.setTool(id, tool.name, true)
            }
        }
        val refresh = arrayListOf({ sw.isChecked = tool.runs; main.sub.text = state() })
        val language = java.util.Locale.getDefault().language
        for (s in tool.tool.settings) {
            val name = s.name[language]
            val icon = when { s.type == ExtensionTool.Type.LIST -> "lines"; s.key == "indent" -> "indent"; s.key == "width" -> "wrap"; else -> "settings" }
            fun save(value: Any) = store.setToolValue(id, tool.name, s.key, value)
            val line: ListRows.Row
            when (s.type) {
                ExtensionTool.Type.SWITCH -> {
                    val box = AppUi.switch(this).apply { isChecked = tool.value(s) == true; isClickable = false; isFocusable = false }
                    line = row(icon, name, s.summary?.get(language), box) { save(tool.value(s) != true) }
                    refresh.add { box.isChecked = tool.value(s) == true }
                }
                ExtensionTool.Type.CHOICE -> {
                    fun at() = s.values.indexOfFirst { it.first == tool.value(s) }
                    line = row(icon, name, s.values[at()].second[language]) { AppUi.pick(this, name, s.values.map { it.second[language] }, at()) { i -> save(s.values[i].first) } }
                    refresh.add { line.sub.text = s.values[at()].second[language] }
                }
                ExtensionTool.Type.LIST -> {
                    fun on() = (tool.value(s) as List<*>).filterIsInstance<String>()
                    line = row(icon, name, t("tools_enabled", on().size)) { ToolViews.pickMany(this, name, s, language, on(), ::save) }
                    refresh.add { line.sub.text = t("tools_enabled", on().size) }
                }
            }
            fun dim() { enable(line.view, tool.runs); ListRows.dim(line.view, tool.runs) }
            dim()
            refresh.add(::dim)
        }
        shownTools[tool.key] = { now -> tool = now; refresh.forEach { it() } }
    }

    /** Program do pobrania: stan i pobieranie, a gdy jest na telefonie – próba działania i usunięcie. */
    private fun program(tool: Tools.Tool, p: ExtensionTool.Program) {
        val e = tool.extension
        fun busy() = Programs.job?.takeIf { it.program.sha256 == p.sha256 }
        fun kept() = Programs.ready(this, p) || Programs.started(this, p) > 0
        val works = Programs.supported(p)
        val before = Programs.ready(this, p) to kept()
        fun state(): String {
            val job = busy()
            return when {
                !works -> t("program_cpu", p.abi, p.cpu.joinToString())
                job != null -> if (job.percent == 100) t("program_checking") else t("program_progress", job.percent)
                Programs.ready(this, p) -> t("program_ready", Programs.size(this, p.size))
                kept() -> t("program_partial", Programs.started(this, p))
                else -> t("program_none", Programs.size(this, p.size))
            }
        }
        val main = row("download", tool.name + " " + p.version, state()) {
            when {
                !works -> Unit
                busy() != null -> Programs.cancel()
                Programs.ready(this, p) -> testProgram(tool.name, p)
                Programs.job != null -> Notice.show(this, t("program_busy"))
                else -> ToolViews.askProgram(this, tool.tool, unknown = !e.approved(tool.name)) {
                    Extensions.store(this).setTool(e.id, tool.name, true)
                    Programs.download(this, p, tool.name)
                }
            }
        }
        if (before.first) row("speed", t("program_test"), t("program_test_note")) { testProgram(tool.name, p) }
        if (before.second) row("app_storage", t("program_delete"), t("program_delete_note")) {
            AppUi.confirmDelete(this, tool.name + " " + p.version) { Programs.delete(this, p); rebuild() }
        }
        shownTools[tool.key] = { if (before != Programs.ready(this, p) to kept() && busy() == null) Ui.main.post(::rebuild) else main.sub.text = state() }
    }

    /** Próba na przykładowych plikach w osobnym wątku; wynik w oknie. */
    private fun testProgram(name: String, p: ExtensionTool.Program) {
        if (testing) return
        testing = true
        Notice.show(this, t("program_testing"), group = "program")
        val app = applicationContext
        Thread({
            val steps = try { Bun.selfTest(app, Programs.file(app, p), p.version) } catch (e: Exception) { com.code.ide.util.AppLog.w("CodeIDE", "program test", e); emptyList() }
            Ui.main.post {
                testing = false
                if (isFinishing || isDestroyed) return@post
                val good = steps.isNotEmpty() && steps.all { it.third }
                val view = ListRows.dialog(this) {
                    addView(ListRows.note(context, t(if (good) "program_test_ok" else "program_test_bad")))
                    for ((step, r, ok) in steps) addView(ListRows.row(context, if (ok) "spell" else "close", step,
                        if (ok) t("program_ms", r.ms) else t("program_step_bad", r.code, r.output.trim().take(300))).view)
                }
                AppUi.show(android.app.AlertDialog.Builder(this).setTitle("$name ${p.version}").setView(view).setPositiveButton(android.R.string.ok, null))
            }
        }, "program-test").start()
    }

    /** Po zmianie w magazynie: te same narzędzia – nowy stan w tych samych wierszach, inne – ekran od nowa. */
    private fun refreshTools() {
        val all = Tools.all(this)
        if (all.isEmpty() || all.map { it.key } != shownTools.keys.toList()) return rebuild()
        for (it in all) shownTools[it.key]?.invoke(it)
    }

    private fun shortcuts() {
        header("shortcut_special_keys")
        switch("volume_up", "volumeUpAsCtrl", false, "pref_volume_up_as_ctrl", "pref_volume_up_as_ctrl_active", "pref_volume_up_as_ctrl_inactive")
        switch("volume_down", "volumeDownAsTab", false, "pref_volume_down_as_tab", "pref_volume_down_as_tab_active",
            "pref_volume_down_as_tab_inactive")
        switch("keyboard", "rawKeys", false, "pref_raw_keys", "pref_raw_keys_active", "pref_raw_keys_inactive")
        for ((category, items) in SHORTCUT_GROUPS) {
            header(category)
            for (s in items) shortcut(s)
        }
    }

    private fun open(target: String) = startActivity(Intent(this, Preferences::class.java).putExtra(EXTRA_PAGE, target))

    // --- wiersze ---------------------------------------------------------------------------------------------

    private fun switch(icon: String?, key: String, def: Boolean, title: String, on: String, off: String, dependsOn: String? = null,
                       store: android.content.SharedPreferences = prefs, after: (() -> Unit)? = null) {
        val sw = AppUi.switch(this).apply { isChecked = store.getBoolean(key, def); isClickable = false; isFocusable = false }
        lateinit var row: ListRows.Row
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
        val arrow = com.code.ide.ui.Icons.get(this, "dropdown")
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
            Ui.onText(this) {
                val v = it.toString()
                if (v.isNotEmpty() && v != prefs.getString(key, def)) prefs.edit().putString(key, v).apply()
            }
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
        lateinit var row: ListRows.Row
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

    /** Koniec grupy kart na stronie bez nagłówków. */
    private fun gap() = list.addView(ListRows.gap(this))

    class ShortcutItem(val key: String, val title: String, val default: String)

    companion object {
        const val EXTRA_PAGE = "com.code.ide.settings.page"
        private const val APPEARANCE = "appearance"
        private const val EDITOR = "editor"
        private const val SHORTCUTS = "shortcuts"
        const val UPDATES = "updates"
        const val TOOLS = "tools"
        /** Kategorie i skróty z rejestru [EditorKeys.ACTIONS] (klucz, napis, domyślny CSV ctrl,shift,alt,kod). */
        @JvmField
        val SHORTCUT_GROUPS: List<Pair<String, List<ShortcutItem>>> = EditorKeys.GROUPS.map { g ->
            g to EditorKeys.ACTIONS.filter { it.group == g }.map { ShortcutItem(it.key, it.title, it.default) }
        }
    }
}
