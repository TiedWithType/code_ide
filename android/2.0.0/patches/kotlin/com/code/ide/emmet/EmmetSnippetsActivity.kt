package com.code.ide.emmet

import android.app.Activity
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RadioButton
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.io.IOException
import com.code.ide.editor.EditorAssist
import com.code.ide.storage.UriBridge
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui

/**
 * Własne snippety: skróty Emmet i bloki kodu. Poziomy (extra "view"): 0 – sekcje (Emmet, bloki kodu,
 * asystent), 1 – grupy w języku, 2 – snippety w grupie. Import ma ekran podglądu (scalanie / zastępowanie).
 */
class EmmetSnippetsActivity : Activity() {
    private class Row(val type: Int, val title: String, val sub: String?) {
        var checked = false
        var click: (() -> Unit)? = null
        var longClick: (() -> Unit)? = null
        var onCheck: ((Boolean) -> Unit)? = null
    }

    private var view = V_ROOT
    private var mode = "html"
    private var group = ""
    private var data = SnippetData()
    private val rows = ArrayList<Row>()
    private lateinit var adapter: Adapter
    private lateinit var inputPanel: LinearLayout
    private lateinit var inputEdit: EditText
    private var inputHandler: ((String) -> String?)? = null
    private lateinit var previewBar: LinearLayout
    private lateinit var undoBar: LinearLayout
    private lateinit var undoText: TextView
    private var undoSnapshot: SnippetData? = null
    private var preview = false
    private var mergeHow = SnippetData.MERGE_KEEP
    private val ui = Handler(Looper.getMainLooper())
    private val hideUndo = Runnable { undoBar.visibility = View.GONE; undoSnapshot = null }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // wstecz zawsze przez onBackPressed (panel/podgląd/niezapisane zmiany) – też przy przewidywanym geście
        com.code.ide.ui.BackHook(this) { @Suppress("DEPRECATION") onBackPressed() }.set(true)
        view = intent.getIntExtra("view", V_ROOT)
        mode = intent.getStringExtra("mode") ?: "html"
        group = intent.getStringExtra("group") ?: ""
        if (view != V_ROOT && !SnippetData.isLanguage(mode)) view = V_ROOT
        buildLayout()
        actionBar?.setDisplayHomeAsUpEnabled(true)
        live = this
        if (state == null) { pending = null; importReady = false }   // CR9: podgląd importu przeżywa odtworzenie
        else { preview = state.getBoolean("preview") && pending != null; mergeHow = state.getInt("mergeHow", mergeHow) }
        takeImport()
        if (state == null && view == V_ROOT) {
            val auto = intent.getIntExtra("auto", 0)
            intent.removeExtra("auto")
            if (auto == 1) startImport() else if (auto == 2) startExport()
        }
    }

    override fun onResume() {
        super.onResume()
        rebuild()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putBoolean("preview", preview)
        out.putInt("mergeHow", mergeHow)
    }

    /** Wynik wątku importu trafia do bieżącej instancji (także po obrocie ekranu w trakcie czytania). */
    private fun takeImport() {
        if (!importReady) return
        importReady = false
        preview = pending != null; mergeHow = SnippetData.MERGE_KEEP; rebuild()
    }

    override fun onDestroy() {
        if (live === this) live = null
        ui.removeCallbacks(hideUndo)
        super.onDestroy()
    }

    private fun t(key: String) = SnippetText.t(this, key)
    private fun dp(v: Int) = Ui.dp(this, v)
    private val primary get() = Ui.appColor(this, "text_primary", Ui.primary(this))
    private val secondary get() = Ui.appColor(this, "text_secondary", Ui.secondary(this))
    private val accent get() = Ui.appColor(this, "accent_primary", Ui.accent(this))

    // ---------------------------------------------------------------- układ

    private fun buildLayout() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val p = dp(12)
        inputPanel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(p, p / 2, p, p / 2)
            visibility = View.GONE
        }
        inputEdit = EditText(this).apply { setSingleLine() }
        inputPanel.addView(inputEdit, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        inputPanel.addView(Ui.button(this, t("ok")) { submitInput() })
        inputPanel.addView(Ui.button(this, t("cancel")) { hideInput() })
        root.addView(inputPanel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val list = ListView(this)
        adapter = Adapter()
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ -> rows[position].click?.invoke() }
        list.setOnItemLongClickListener { _, _, position, _ ->
            val r = rows[position].longClick ?: return@setOnItemLongClickListener false
            r(); true
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        previewBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(p, p / 2, p, p / 2)
            visibility = View.GONE
        }
        previewBar.addView(Ui.button(this, t("apply")) { applyImport() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        previewBar.addView(Ui.button(this, t("cancel")) { endPreview() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(previewBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        undoBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), p / 2, p, p / 2)
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Ui.attrColor(this@EmmetSnippetsActivity, android.R.attr.colorBackgroundFloating, -0xcdcdce))
            }
            elevation = dp(6).toFloat()
            visibility = View.GONE
        }
        undoText = Ui.text(this, "", 15f, false, primary)
        undoBar.addView(undoText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        undoBar.addView(Ui.button(this, t("undo")) { doUndo() }.apply { setTextColor(accent) })
        root.addView(undoBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(dp(8), dp(4), dp(8), dp(8)) })

        setContentView(root)
        AppUi.applyFont(root)
    }

    // ---------------------------------------------------------------- wiersze

    private fun rebuild() {
        data = EmmetSnippets.load(this).copy()
        rows.clear()
        when {
            preview && pending != null -> buildPreviewRows()
            view == V_ROOT -> buildRootRows()
            view == V_LANG -> buildLangRows()
            else -> buildGroupRows()
        }
        title = titleText()
        previewBar.visibility = if (preview) View.VISIBLE else View.GONE
        adapter.notifyDataSetChanged()
        invalidateOptionsMenu()
    }

    private fun titleText(): String = when {
        preview -> t("import_preview")
        view == V_ROOT -> t("title")
        view == V_LANG -> SnippetText.language(this, mode)
        else -> SnippetText.language(this, mode) + " · " + (if (group.isEmpty()) t("ungrouped") else group)
    }

    private fun row(type: Int, title: String, sub: String? = null) = Row(type, title, sub).also { rows.add(it) }

    private fun summary(m: String) = SnippetText.snippets(this, data.count(m)) + " · " + SnippetText.groups(this, data.groupNames(m).size)

    private fun buildRootRows() {
        row(R_HEADER, t("section_emmet"))
        for (m in SnippetData.MODES) row(R_ITEM, SnippetText.language(this, m), summary(m)).click = { openLevel(V_LANG, m, "") }
        row(R_HEADER, t("section_blocks"))
        row(R_NOTE, t("blocks_intro"))
        row(R_ITEM, SnippetText.language(this, SnippetData.ALL), summary(SnippetData.ALL)).click = { openLevel(V_LANG, SnippetData.ALL, "") }
        for (m in data.codeLanguages()) {
            if (m == SnippetData.ALL) continue
            row(R_ITEM, SnippetText.language(this, m), summary(m)).click = { openLevel(V_LANG, m, "") }
        }
        row(R_ACTION, t("add_block")).click = { openEditor(SnippetData.ALL, null, "", SnippetData.KIND_TEXT) }
        row(R_HEADER, t("assistant"))
        addSwitch("suggestions", t("suggestions"))
        addSwitch("pairs", t("pairs"))
    }

    private fun addSwitch(key: String, label: String) {
        val prefs = getSharedPreferences(EmmetSnippets.PREFS, 0)
        row(R_SWITCH, label).apply {
            checked = prefs.getBoolean(key, true)
            onCheck = { on ->
                prefs.edit().putBoolean(key, on).apply()
                EditorAssist.dismiss(this@EmmetSnippetsActivity)
            }
        }
    }

    private fun buildLangRows() {
        row(R_HEADER, t("groups"))
        val names = data.groupNames(mode)
        val ungrouped = data.count(mode, "")
        if (ungrouped > 0 || names.isEmpty()) addGroupRow("", t("ungrouped"), ungrouped)
        for (g in names) addGroupRow(g, g, data.count(mode, g))
        if (data.count(mode) == 0 && names.isEmpty()) row(R_NOTE, t("empty"))
    }

    private fun addGroupRow(g: String, title: String, count: Int) {
        row(R_ITEM, title, SnippetText.snippets(this, count)).click = { openLevel(V_GROUP, mode, g) }
    }

    private fun buildGroupRows() {
        row(R_HEADER, t("snippets"))
        val keys = data.shortcuts(mode, group)
        if (keys.isEmpty()) row(R_NOTE, t("empty"))
        for (k in keys) {
            val e = data[mode, k] ?: continue
            val nl = e.body.indexOf('\n')
            var line = if (nl >= 0) e.body.substring(0, nl) + " …" else e.body
            if (line.length > 90) line = line.substring(0, 90) + "…"
            if (SnippetData.isMode(mode)) line = t(if (e.isText) "kind_text" else "kind_emmet") + " · " + line
            row(R_ITEM, k, line).apply {
                click = { openEditor(mode, k, group, if (e.isText) SnippetData.KIND_TEXT else SnippetData.KIND_EMMET) }
                longClick = { mutate("deleted") { data.remove(mode, k) } }
            }
        }
    }

    private fun buildPreviewRows() {
        val p = pending ?: return
        val d = data.diff(p.data)
        row(R_NOTE, SnippetText.f(this, "import_summary", p.data.count(), d[0], d[1]))
        if (p.skipped > 0) {
            row(R_NOTE, SnippetText.f(this, "import_skipped", p.skipped))
            for (pr in p.problems) row(R_NOTE, "• " + SnippetText.problem(this, pr))
        }
        addRadio(SnippetData.MERGE_KEEP, t("merge_keep"))
        addRadio(SnippetData.MERGE_OVERWRITE, t("merge_overwrite"))
        addRadio(SnippetData.REPLACE_ALL, t("replace_all"))
    }

    private fun addRadio(how: Int, label: String) {
        row(R_RADIO, label).apply {
            checked = mergeHow == how
            click = { mergeHow = how; rebuild() }
        }
    }

    // ---------------------------------------------------------------- nawigacja i akcje

    private fun openLevel(v: Int, m: String, g: String) {
        startActivity(Intent(this, EmmetSnippetsActivity::class.java).putExtra("view", v).putExtra("mode", m).putExtra("group", g))
    }

    private fun openEditor(m: String, shortcut: String?, g: String, kind: String?) {
        val block = (kind ?: shortcut?.let { data[m, it]?.kind } ?: SnippetData.defaultKind(m)) == SnippetData.KIND_TEXT
        val i = Intent(this, if (block) CodeBlockEditActivity::class.java else EmmetSnippetEditActivity::class.java)
            .putExtra("mode", m).putExtra("group", g)
        if (shortcut != null) i.putExtra("shortcut", shortcut)
        startActivity(i)
    }

    private fun saveData(): Boolean = try {
        EmmetSnippets.save(this, data); true
    } catch (e: IOException) {
        toast(t(e.message ?: "err_save")); false
    }

    /** Zmiana z możliwością cofnięcia (zamiast okien potwierdzenia). */
    private fun mutate(messageKey: String, change: () -> Unit) {
        val before = data.copy()
        change()
        if (saveData()) showUndo(t(messageKey), before)
        rebuild()
    }

    private fun showUndo(message: String, before: SnippetData) {
        undoSnapshot = before
        undoText.text = message
        undoBar.visibility = View.VISIBLE
        ui.removeCallbacks(hideUndo)
        ui.postDelayed(hideUndo, 6000)
    }

    private fun doUndo() {
        undoSnapshot?.let { data = it; saveData() }
        ui.removeCallbacks(hideUndo)
        hideUndo.run()
        rebuild()
    }

    private fun showInput(initial: String, handler: (String) -> String?) {
        inputHandler = handler
        inputEdit.hint = t("group_name")
        inputEdit.setText(initial)
        inputEdit.error = null
        inputPanel.visibility = View.VISIBLE
        inputEdit.requestFocus()
        inputEdit.setSelection(inputEdit.text.length)
        (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)?.showSoftInput(inputEdit, 0)
    }

    private fun hideInput() {
        inputPanel.visibility = View.GONE
        inputHandler = null
        (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(inputEdit.windowToken, 0)
    }

    private fun submitInput() {
        val h = inputHandler ?: return
        val err = h(SnippetData.cleanGroup(inputEdit.text.toString()))
        if (err != null) inputEdit.error = t(err) else { hideInput(); rebuild() }
    }

    // ---------------------------------------------------------------- import / eksport

    private fun startImport() {
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_IMPORT)
        } catch (e: Exception) {
            toast(t("import_fail_read"))
        }
    }

    private fun startExport() {
        try {
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, "code-ide-snippets.json"), REQ_EXPORT)
        } catch (e: Exception) {
            toast(t("export_fail"))
        }
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, result: Intent?) {
        super.onActivityResult(requestCode, resultCode, result)
        val uri = result?.data
        if (resultCode != RESULT_OK || uri == null) return
        if (requestCode == REQ_IMPORT) readImport(uri)
        else if (requestCode == REQ_EXPORT) writeExport(uri, EmmetSnippets.load(this).toJson())
    }

    private fun readImport(uri: Uri) {
        val app = applicationContext   // wątek nie trzyma aktywności (CR9)
        val resolver = app.contentResolver
        Thread({
            var error: String? = null
            var parsed: SnippetData.Parsed? = null
            try {
                val input = resolver.openInputStream(uri) ?: throw IOException()
                val bytes = ByteArrayOutputStream()
                input.use {
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = it.read(buf)
                        if (n == -1) break
                        bytes.write(buf, 0, n)
                        if (bytes.size() > SnippetData.MAX_FILE_BYTES) throw SnippetData.FormatException("import_fail_big")
                    }
                }
                parsed = SnippetData.parse(String(bytes.toByteArray(), Charsets.UTF_8))
            } catch (e: SnippetData.FormatException) {
                error = e.message
            } catch (t: Throwable) {
                error = "import_fail_read"
            }
            Handler(Looper.getMainLooper()).post {
                if (error != null) Toast.makeText(app, SnippetText.t(app, error!!), Toast.LENGTH_LONG).show()
                else { pending = parsed; importReady = true; live?.takeImport() }
            }
        }, "SnippetImport").start()
    }

    private fun writeExport(uri: Uri, json: String) {
        val app = applicationContext
        Thread({
            var ok = false
            try {
                UriBridge.openForWrite(app.contentResolver, uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)); it.flush() }
                ok = true
            } catch (ignored: Throwable) {
            }
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(app, SnippetText.t(app, if (ok) "exported" else "export_fail"), Toast.LENGTH_LONG).show()
            }
        }, "SnippetExport").start()
    }

    private fun applyImport() {
        val p = pending ?: return endPreview()
        val next = data.copy()
        val r = next.merge(p.data, mergeHow)
        try {
            EmmetSnippets.save(this, next)
        } catch (e: IOException) {
            toast(t(e.message ?: "err_save")); return
        }
        toast(SnippetText.f(this, "imported", r[0], r[1], r[2]))
        endPreview()
    }

    private fun endPreview() {
        preview = false
        pending = null
        rebuild()
    }

    @Deprecated("Activity API")
    override fun onBackPressed() {
        when {
            inputPanel.visibility == View.VISIBLE -> hideInput()
            preview -> endPreview()
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    // ---------------------------------------------------------------- menu

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        if (preview) return true
        val add = Ui.drawable(this, "ic_menu_add_snippet").takeIf { it != 0 } ?: android.R.drawable.ic_menu_add
        when (view) {
            V_ROOT -> {
                addEntries(menu, add)
                menu.add(0, M_IMPORT, 2, t("import")).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
                menu.add(0, M_EXPORT, 3, t("export")).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
            }
            V_LANG -> {
                addEntries(menu, add)
                menu.add(0, M_NEW_GROUP, 2, t("new_group")).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
            }
            else -> {
                addEntries(menu, add)
                if (group.isNotEmpty()) {
                    menu.add(0, M_RENAME, 1, t("rename_group")).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
                    menu.add(0, M_DELETE_GROUP, 2, t("delete_group")).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
                }
            }
        }
        menu.add(0, M_HELP, 9, t("help")).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        return true
    }

    /** „Dodaj skrót Emmet” (tylko w trybach Emmet) i „Dodaj blok kodu” – rodzaj wybiera się tu, a nie w formularzu. */
    private fun addEntries(menu: Menu, icon: Int) {
        val emmet = view == V_ROOT || SnippetData.isMode(mode)
        if (emmet) {
            menu.add(0, M_ADD, 0, t("add_emmet")).setIcon(icon).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            menu.add(0, M_ADD_BLOCK, 1, t("add_block")).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        } else menu.add(0, M_ADD_BLOCK, 0, t("add_block")).setIcon(icon).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> { @Suppress("DEPRECATION") onBackPressed(); return true }
            M_ADD -> openEditor(if (view == V_ROOT) "html" else mode, null, if (view == V_GROUP) group else "", SnippetData.KIND_EMMET)
            M_ADD_BLOCK -> openEditor(if (view == V_ROOT) SnippetData.ALL else mode, null, if (view == V_GROUP) group else "", SnippetData.KIND_TEXT)
            M_IMPORT -> startImport()
            M_EXPORT -> startExport()
            M_HELP -> EmmetSnippets.openHelp(this, if (view != V_ROOT && !SnippetData.isMode(mode)) "blocks" else "custom")
            M_NEW_GROUP -> showInput("") { name ->
                when {
                    name.isEmpty() -> "err_required"
                    SnippetData.validateGroup(name) != null -> SnippetData.validateGroup(name)
                    data.hasGroup(mode, name) -> "err_group_exists"
                    else -> { data.addGroup(mode, name); if (saveData()) null else "err_save" }
                }
            }
            M_RENAME -> showInput(group) { name ->
                when {
                    name.isEmpty() -> "err_required"
                    SnippetData.validateGroup(name) != null -> SnippetData.validateGroup(name)
                    !name.equals(group, true) && data.hasGroup(mode, name) -> "err_group_exists"
                    else -> { data.renameGroup(mode, group, name); group = name; if (saveData()) null else "err_save" }
                }
            }
            M_DELETE_GROUP -> {
                val g = group
                mutate("group_deleted") { data.deleteGroup(mode, g, false) }
                group = ""
                rebuild()
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    // ---------------------------------------------------------------- adapter

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(i: Int): Any = rows[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun isEnabled(i: Int): Boolean = rows[i].let { it.type != R_HEADER && it.type != R_NOTE || it.click != null }

        override fun getView(i: Int, convert: View?, parent: ViewGroup?): View {
            val r = rows[i]
            val c = this@EmmetSnippetsActivity
            val p = dp(16)
            val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
            when (r.type) {
                R_HEADER -> {
                    box.setPadding(p, dp(20), p, dp(4))
                    box.addView(Ui.text(c, r.title, 13f, true, accent))
                }
                R_NOTE -> {
                    box.setPadding(p, dp(6), p, dp(6))
                    box.addView(Ui.text(c, r.title, 14f, false, secondary))
                }
                R_SWITCH -> {
                    val line = LinearLayout(c).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(p, dp(8), p, dp(8))
                    }
                    line.addView(Ui.text(c, r.title, 16f, false, primary), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    val sw = Switch(c).apply {
                        isChecked = r.checked
                        contentDescription = r.title
                        setOnCheckedChangeListener { _, on -> r.checked = on; r.onCheck?.invoke(on) }
                    }
                    line.addView(sw)
                    box.addView(line)
                    r.click = { sw.toggle() }
                }
                R_RADIO -> {
                    box.setPadding(p, dp(4), p, dp(4))
                    box.addView(RadioButton(c).apply {
                        text = r.title
                        isChecked = r.checked
                        isClickable = false
                        isFocusable = false
                        textSize = 16f
                        setTextColor(primary)
                    })
                }
                R_ACTION -> {
                    box.setPadding(p, dp(12), p, dp(12))
                    box.addView(Ui.text(c, "+  " + r.title, 16f, true, accent))
                }
                else -> {
                    box.setPadding(p, dp(10), p, dp(10))
                    box.addView(Ui.text(c, r.title, 17f, false, primary))
                    r.sub?.let { box.addView(Ui.text(c, it, 13f, false, secondary)) }
                }
            }
            AppUi.applyFont(box)
            return box
        }
    }

    companion object {
        const val V_ROOT = 0
        const val V_LANG = 1
        const val V_GROUP = 2
        private const val REQ_IMPORT = 1
        private const val REQ_EXPORT = 2
        private const val R_HEADER = 0
        private const val R_ITEM = 1
        private const val R_SWITCH = 2
        private const val R_RADIO = 3
        private const val R_NOTE = 4
        private const val R_ACTION = 5
        private const val M_ADD = 1
        private const val M_IMPORT = 2
        private const val M_EXPORT = 3
        private const val M_HELP = 4
        private const val M_NEW_GROUP = 5
        private const val M_RENAME = 6
        private const val M_DELETE_GROUP = 7
        private const val M_ADD_BLOCK = 8
        private var pending: SnippetData.Parsed? = null
        private var importReady = false
        private var live: EmmetSnippetsActivity? = null
    }
}
