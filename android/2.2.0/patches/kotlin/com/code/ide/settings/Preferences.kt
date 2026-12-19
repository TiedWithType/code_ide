package com.code.ide.settings

import com.code.ide.update.UpdateInfo
import com.code.ide.update.Updater
import com.code.ide.ui.Ui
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
            SYNTAX -> "custom_modes_title"; DIAGNOSTICS -> "diag_title"; else -> null
        }?.let { title = AppUi.text(this, it) }
        actionBar?.setDisplayHomeAsUpEnabled(true)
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
            DIAGNOSTICS -> diagnostics()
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
        link("ic_menu_view", "custom_modes_title", "custom_modes_summary") { open(SYNTAX) }   // SYN2
        link("ic_sheet_update", "update_title", "update_summary") { open(UPDATES) }
        link("ic_sheet_keys", "diag_title", "diag_summary") { open(DIAGNOSTICS) }
        link("ic_help", "pref_help", "pref_help_summary") { startActivity(Intent(this, HelpPageViewer::class.java)) }
    }

    /** Aktualizacje: wersja stable, tryb (pytaj/automatycznie), sprawdzanie przy starcie, „Sprawdź teraz”. */
    private fun updates() {
        val code = Updater.currentCode(this)
        row(null, t("update_installed"), Updater.currentName(this) + " · " +
            t("update_channel_stable")) {}
        lateinit var notesRow: Row
        notesRow = row(null, t("update_release_notes"), t("update_checking")) {}
        Updater.currentNotes(this) { notes ->
            if (!isFinishing && !isDestroyed) notesRow.sub.text = notes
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
        val builtin = arrayOf(FontTypes.DroidSans) + FontUtils.builtinNames(this)
        val custom = CustomFonts.list(this)
        val labels = builtin.toList() + custom.map { CustomFonts.label(it) }
        val values = builtin.toList() + custom.map { CustomFonts.PREFIX + it }
        choice("fontFace", FontTypes.DroidSans, "pref_font_face", "pref_select_font_face", labels.toTypedArray(), values.toTypedArray(),
            face = { FontUtils.getTypeface(this, values[it]) }) { }
        link(null, "custom_font_manage", "custom_font_manage_summary") { manageFonts(custom) }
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

    // --- własne czcionki ----------------------------------------------------------------------------------------

    private var importingFont = false

    private fun manageFonts(files: List<String>) {
        val add = t("custom_font_add")
        val remove = t("custom_font_remove")
        val labels = mutableListOf(add)
        if (files.isNotEmpty()) labels.add(remove)
        AppUi.show(AlertDialog.Builder(this)
            .setTitle(t("custom_font_manage"))
            .setItems(labels.toTypedArray<CharSequence>()) { _, which ->
                if (which == 0) pickFont() else removeFont(files)
            }.setNegativeButton(android.R.string.cancel, null))
    }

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
        if (requestCode == REQUEST_MODE && resultCode == RESULT_OK && uri != null) { readMode(uri); return }
        if (requestCode == REQUEST_DIAG_EXPORT && resultCode == RESULT_OK && uri != null) { exportDiag(uri); return }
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

    // --- SYN2: własne tryby składni ---------------------------------------------------------------------------

    private fun customModes() {
        val entries = com.code.ide.syntax.CustomModes.list(this)
        row("ic_menu_add_snippet", t("custom_modes_import"), t("custom_modes_import_summary", com.code.ide.syntax.CustomModes.MAX_BYTES / 1024)) {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/xml", "application/xml", "text/plain", "application/octet-stream"))
            @Suppress("DEPRECATION") startActivityForResult(intent, REQUEST_MODE)
        }
        if (entries.isEmpty()) { row(null, t("custom_modes_empty"), null) {}; return }
        header("custom_modes_installed")
        for (e in entries) {
            row(null, e.label, listOf(e.name, e.glob, e.firstLine).filter { it.isNotEmpty() }.joinToString(" · ")) {
                AppUi.show(AppUi.destructive(AlertDialog.Builder(this), android.content.DialogInterface.BUTTON_POSITIVE)
                    .setMessage(AppUi.text(this, "custom_modes_remove_confirm", e.label))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(t("custom_modes_remove")) { _, _ ->
                        com.code.ide.syntax.CustomModes.remove(this, e.name); rebuild()
                    })
            }
        }
    }

    /** Plik z SAF → walidacja w tle → okno nazwy/etykiety/globów → zapis (próbne wczytanie silnikiem). */
    private fun readMode(uri: android.net.Uri) {
        val app = applicationContext
        val fileName = try {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null } } catch (e: Exception) { null } ?: "mode.xml"
        Thread {
            val max = com.code.ide.syntax.CustomModes.MAX_BYTES
            val bytes = try {
                app.contentResolver.openInputStream(uri)?.use { input ->
                    val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192); var n: Int
                    while (input.read(buf).also { n = it } > 0) { out.write(buf, 0, n); if (out.size() > max) break }
                    out.toByteArray() }
            } catch (e: Exception) { null }
            val check = if (bytes == null) null else com.code.ide.syntax.CustomModes.validate(bytes)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                when {
                    bytes == null -> Toast.makeText(this, t("custom_modes_err_read"), Toast.LENGTH_LONG).show()
                    !check!!.ok -> modeError(check.errors.joinToString("\n") { errText(it) })
                    else -> modeForm(bytes, fileName, check)
                }
            }
        }.start()
    }

    private fun errText(e: String) = when (e) {
        "too_big" -> AppUi.text(this, "custom_modes_err_too_big", com.code.ide.syntax.CustomModes.MAX_BYTES / 1024)
        "empty", "root" -> t("custom_modes_err_root"); "no_rules" -> t("custom_modes_err_no_rules")
        "name" -> t("custom_modes_err_name"); "name_taken" -> t("custom_modes_err_name_taken")
        "limit" -> AppUi.text(this, "custom_modes_err_limit", com.code.ide.syntax.CustomModes.MAX_MODES)
        "io" -> t("custom_modes_err_read"); else -> e
    }

    private fun modeError(msg: String) {
        AppUi.show(AlertDialog.Builder(this).setTitle(t("custom_modes_invalid")).setMessage(msg).setPositiveButton(android.R.string.ok, null))
    }

    private fun modeForm(bytes: ByteArray, fileName: String, check: com.code.ide.syntax.CustomModes.Check) {
        val CM = com.code.ide.syntax.CustomModes
        val base = CM.nameFrom(fileName) ?: "custom"
        fun field(hint: String, value: String) = EditText(this).apply { setSingleLine(); this.hint = hint; setText(value) }
        val name = field(t("custom_modes_name"), base)
        val label = field(t("custom_modes_label"), base.replaceFirstChar { it.uppercase() })
        val glob = field(t("custom_modes_glob"), check.props["filenameGlob"] ?: "*.$base")
        val first = field(t("custom_modes_first_line"), check.props["firstlineGlob"] ?: "")
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(8), dp(24), 0)
            addView(TextView(this@Preferences).apply { text = AppUi.text(this@Preferences, "custom_modes_valid", check.ruleSets, check.rules) })
            for (f in listOf(name, label, glob, first)) addView(AppUi.labeled(f))
        }
        AppUi.applyFont(box)
        val dialog = AppUi.show(AlertDialog.Builder(this).setTitle(t("custom_modes_import")).setView(ScrollView(this).apply { addView(box) })
            .setNegativeButton(android.R.string.cancel, null).setPositiveButton(t("custom_modes_save"), null))
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            val n = name.text.toString().trim().lowercase()
            if (!CM.validName(n)) { name.error = t("custom_modes_err_name"); return@setOnClickListener }
            val entry = com.code.ide.syntax.CustomModes.Entry(n, label.text.toString().trim().ifEmpty { n }, glob.text.toString().trim(), first.text.toString().trim())
            val app = applicationContext
            Thread {
                val err = try { CM.save(app, bytes, entry) } catch (e: Exception) { e.toString() }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (err == null) {
                        dialog.dismiss()
                        Toast.makeText(this, AppUi.text(this, "custom_modes_added", entry.label), Toast.LENGTH_SHORT).show()
                        rebuild()
                    } else modeError(err.split('\n').joinToString("\n") { errText(it) })
                }
            }.start()
        }
    }

    // --- Diagnostyka -----------------------------------------------------------------------------------------

    private var diagRunning: java.util.concurrent.atomic.AtomicBoolean? = null
    private var diagLast: java.io.File? = null

    private fun diagnostics() {
        row(null, t("diag_about"), t("diag_about_summary")) {}
        lateinit var status: Row
        status = row("ic_sheet_keys", t("diag_run"), if (diagRunning != null) t("diag_running") else t("diag_run_summary")) {
            if (diagRunning != null) return@row
            val cancel = java.util.concurrent.atomic.AtomicBoolean(false)
            diagRunning = cancel
            status.sub.text = t("diag_running")
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val app = applicationContext
            Thread({
                val result = try { com.code.ide.diag.Diagnostics.run(app, cancel) { step, i, n ->
                    runOnUiThread { if (!isDestroyed) status.sub.text = AppUi.text(this, "diag_progress", i, n, step) } }
                } catch (e: Throwable) { org.json.JSONObject().put("error", e.toString()) }
                val file = try { com.code.ide.diag.Diagnostics.save(app, result) } catch (e: Exception) { null }
                runOnUiThread {
                    diagRunning = null
                    if (isDestroyed) return@runOnUiThread
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    diagLast = file
                    status.sub.text = if (file != null) AppUi.text(this, "diag_done", result.optLong("duration_ms") / 1000, result.optJSONArray("errors")?.length() ?: 0)
                        else t("diag_failed")
                    if (file != null) exportDiagPick(file)
                }
            }, "CodeIDE-Diagnostics").apply { priority = Thread.NORM_PRIORITY; start() }
        }
        val dir = java.io.File(filesDir, "diagnostics")
        val files = dir.listFiles { f -> f.name.startsWith("diag-") }?.sortedByDescending { it.lastModified() }.orEmpty()
        if (files.isNotEmpty()) header("diag_results")
        for (f in files) {
            row(null, android.text.format.DateFormat.getDateFormat(this).format(java.util.Date(f.lastModified())) + " " +
                android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date(f.lastModified())),
                "${f.length() / 1024} KB · ${t("diag_export")}") { exportDiagPick(f) }
        }
    }

    private fun exportDiagPick(f: java.io.File) {
        diagLast = f
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
            .putExtra(Intent.EXTRA_TITLE, "code-ide-" + f.name)
        @Suppress("DEPRECATION") startActivityForResult(intent, REQUEST_DIAG_EXPORT)
    }

    private fun exportDiag(uri: android.net.Uri) {
        val f = diagLast ?: return
        try {
            contentResolver.openOutputStream(uri, "wt")?.use { out -> f.inputStream().use { it.copyTo(out) } }
            Toast.makeText(this, t("diag_exported"), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, t("diag_export_failed"), Toast.LENGTH_LONG).show()
        }
    }

    // --- wiersze ---------------------------------------------------------------------------------------------

    private fun t(name: String) = AppUi.text(this, name)
    private fun t(name: String, vararg args: Any) = String.format(AppUi.text(this, name), *args)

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
        private const val DIAGNOSTICS = "diagnostics"
        private const val REQUEST_FONT = 0x7e03
        private const val REQUEST_MODE = 0x7e04
        private const val REQUEST_DIAG_EXPORT = 0x7e05

        /** Kategorie i skróty z rejestru [EditorKeys.ACTIONS] (klucz, napis, domyślny CSV ctrl,shift,alt,kod). */
        @JvmField
        val SHORTCUT_GROUPS: List<Pair<String, List<ShortcutItem>>> = EditorKeys.GROUPS.map { g ->
            g to EditorKeys.ACTIONS.filter { it.group == g }.map { ShortcutItem(it.key, it.title, it.default) }
        }
    }
}
