package com.code.ide.emmet

import android.app.Activity
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.io.IOException
import com.code.ide.editor.EditorAssist
import com.code.ide.storage.UriBridge
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui

/**
 * Lista własnych wpisów jednego rodzaju ([EmmetSnippetsActivity] – skróty Emmet, [CodeBlocksActivity] – bloki kodu).
 * Jeden przewijany ekran w stylu akordeonu: języki z wpisami → grupy → wpisy, każdy poziom rozwijany dotknięciem.
 * Na start pusto: języki i grupy pojawiają się z pierwszym wpisem; jedyny język (i jego jedyna grupa) jest otwarty,
 * nowo powstały język lub grupa (po dodaniu wpisu) otwiera się sama. Opcje grupy (nazwa, usunięcie) pod „⋮”. Import/eksport obejmuje cały plik snippetów (oba rodzaje), import
 * ma ekran podglądu (scalanie / zastępowanie).
 */
abstract class SnippetListActivity : Activity() {
    /** Rodzaj wpisów na liście ([SnippetData.KIND_EMMET] / [SnippetData.KIND_TEXT]). */
    protected abstract val kind: String
    /** Formularz wpisu tego rodzaju. */
    protected abstract val editor: Class<out Activity>
    /** Tytuł listy i etykieta „Dodaj…” (klucze snip_*). */
    protected abstract val titleKey: String
    protected abstract val addKey: String
    /** Język nowego wpisu dodawanego z poziomu języków. */
    protected abstract val defaultMode: String

    private class Row(val type: Int, val title: String, val sub: String?) {
        var checked = false
        var level = 0
        /** Wiersz rozwijany: null – zwykły, true/false – otwarty/zamknięty (strzałka). */
        var open: Boolean? = null
        /** Opcje wiersza (ikona „⋮”). */
        var more: ((View) -> Unit)? = null
        var click: (() -> Unit)? = null
        var longClick: (() -> Unit)? = null
    }

    private val openLangs = HashSet<String>()
    private val openGroups = HashSet<String>()
    /** Sekcje (języki i grupy) widziane przy poprzednim budowaniu – nowe otwierają się same. */
    private var known: HashSet<String>? = null
    /** Język i grupa ostatnio otwarte – kontekst „Dodaj”. */
    private var focusMode: String? = null
    private var focusGroup = ""
    private var data = SnippetData()
    private val rows = ArrayList<Row>()
    private lateinit var adapter: Adapter
    private lateinit var previewBar: LinearLayout
    private lateinit var undoBar: LinearLayout
    private lateinit var undoText: TextView
    private var undoSnapshot: SnippetData? = null
    private var preview = false
    private var mergeHow = SnippetData.MERGE_KEEP
    private val ui = com.code.ide.ui.Ui.main
    private val hideUndo = Runnable { undoBar.visibility = View.GONE; undoSnapshot = null }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // wstecz zawsze przez onBackPressed (panel/podgląd/niezapisane zmiany) – też przy przewidywanym geście
        com.code.ide.ui.BackHook(this) { @Suppress("DEPRECATION") onBackPressed() }.set(true)
        state?.getStringArrayList("openLangs")?.let { openLangs.addAll(it) }
        state?.getStringArrayList("openGroups")?.let { openGroups.addAll(it) }
        buildLayout()
        actionBar?.setDisplayHomeAsUpEnabled(true)
        live = this
        if (state == null) { pending = null; importReady = false }   // CR9: podgląd importu przeżywa odtworzenie
        else { preview = state.getBoolean("preview") && pending != null; mergeHow = state.getInt("mergeHow", mergeHow) }
        takeImport()
        if (state == null) {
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
        out.putStringArrayList("openLangs", ArrayList(openLangs))
        out.putStringArrayList("openGroups", ArrayList(openGroups))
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
    private val accent get() = Ui.appColor(this, "accent_primary", Ui.accent(this))

    // ---------------------------------------------------------------- układ

    private fun buildLayout() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val p = dp(12)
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
            isBaselineAligned = false
        }
        previewBar.addView(Ui.button(this, t("cancel"), AppUi.BTN_OUTLINED) { endPreview() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        previewBar.addView(Ui.button(this, t("apply"), AppUi.BTN_PRIMARY) { applyImport() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(6) })
        root.addView(previewBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        undoBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), p / 2, p, p / 2)
            background = GradientDrawable().apply {
                cornerRadius = AppUi.radius(this@SnippetListActivity)
                setColor(Ui.attrColor(this@SnippetListActivity, android.R.attr.colorBackgroundFloating, -0xcdcdce))
            }
            elevation = dp(6).toFloat()
            visibility = View.GONE
        }
        undoText = Ui.text(this, "", 15f, false, primary)
        undoBar.addView(undoText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        undoBar.addView(Ui.button(this, t("undo"), AppUi.BTN_OUTLINED) { doUndo() })
        root.addView(undoBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(dp(8), dp(4), dp(8), dp(8)) })

        setContentView(root)
        AppUi.applyFont(root)
    }

    // ---------------------------------------------------------------- wiersze

    private fun rebuild() {
        data = EmmetSnippets.load(this).copy()
        rows.clear()
        if (preview && pending != null) buildPreviewRows() else buildTree()
        title = if (preview) t("import_preview") else t(titleKey)
        previewBar.visibility = if (preview) View.VISIBLE else View.GONE
        adapter.notifyDataSetChanged()
        invalidateOptionsMenu()
    }

    private fun row(type: Int, title: String, sub: String? = null) = Row(type, title, sub).also { rows.add(it) }

    private fun groupId(m: String, g: String) = m + "\u0001" + g

    private fun summary(m: String) =
        SnippetText.snippets(this, data.count(m, kind, null)) + " · " + SnippetText.groups(this, data.groupNames(m, kind).size)

    /** Grupy języka w kolejności wyświetlania („bez grupy” na początku, gdy ma wpisy). */
    private fun sections(m: String): List<String> =
        (if (data.count(m, kind, "") > 0) listOf("") else emptyList()) + data.groupNames(m, kind)

    private fun buildTree() {
        val langs = data.languages(kind)
        if (langs.isEmpty()) { row(R_NOTE, t("empty")); return }
        // otwieranie: jedyny język i jego jedyna grupa; nowe sekcje po dodaniu wpisu
        val seen = HashSet<String>()
        for (m in langs) { seen.add(m); sections(m).forEach { seen.add(groupId(m, it)) } }
        val before = known
        if (before == null) {
            if (langs.size == 1 && openLangs.isEmpty()) openLang(langs[0])
        } else for (id in seen) if (id !in before) {
            val cut = id.indexOf('\u0001')
            if (cut < 0) openLangs.add(id) else { openLangs.add(id.substring(0, cut)); openGroups.add(id) }
        }
        known = seen
        for (m in langs) {
            val langOpen = m in openLangs
            row(R_ITEM, SnippetText.language(this, m), summary(m)).apply {
                open = langOpen
                click = { if (!openLangs.remove(m)) { openLang(m); focusMode = m; focusGroup = "" }; rebuild() }
            }
            if (!langOpen) continue
            for (g in sections(m)) addGroup(m, g)
        }
    }

    /** Otwiera język; jego jedyną grupę też (bez zbędnego dotknięcia). */
    private fun openLang(m: String) {
        openLangs.add(m)
        sections(m).singleOrNull()?.let { openGroups.add(groupId(m, it)) }
    }

    private fun addGroup(m: String, g: String) {
        val id = groupId(m, g)
        val groupOpen = id in openGroups
        row(R_ITEM, if (g.isEmpty()) t("ungrouped") else g, SnippetText.snippets(this, data.count(m, kind, g))).apply {
            level = 1
            open = groupOpen
            click = { if (!openGroups.remove(id)) { openGroups.add(id); focusMode = m; focusGroup = g }; rebuild() }
            if (g.isNotEmpty()) more = { anchor -> groupMenu(anchor, m, g) }
        }
        if (!groupOpen) return
        for (k in data.shortcuts(m, kind, g)) {
            val e = data[m, k] ?: continue
            val nl = e.body.indexOf('\n')
            var line = if (nl >= 0) e.body.substring(0, nl) + " …" else e.body
            if (line.length > 90) line = line.substring(0, 90) + "…"
            row(R_ITEM, CodeBlocks.label(k), line).apply {
                level = 2
                click = { openEditor(m, k, g) }
                longClick = { mutate("deleted") { data.remove(m, k) } }
            }
        }
    }

    private fun groupMenu(anchor: View, m: String, g: String) {
        PopupMenu(this, anchor).apply {
            menu.add(0, M_RENAME, 0, t("rename_group"))
            menu.add(0, M_DELETE_GROUP, 1, t("delete_group"))
            setOnMenuItemClickListener { item ->
                if (item.itemId == M_RENAME) renameGroup(m, g)
                else mutate("group_deleted") { data.deleteGroup(m, g, false, kind) }
                true
            }
        }.show()
    }

    private fun renameGroup(m: String, g: String) = showInput(g) { name ->
        when {
            name.isEmpty() -> "err_required"
            name.length > SnippetData.MAX_GROUP_INPUT -> "err_group_long"
            !name.equals(g, true) && data.groupNames(m, kind).any { it.equals(name, true) } -> "err_group_exists"
            else -> {
                data.renameGroup(m, g, name, kind)
                if (openGroups.remove(groupId(m, g))) openGroups.add(groupId(m, name))
                known?.add(groupId(m, name))
                if (focusMode == m && focusGroup == g) focusGroup = name
                if (saveData()) null else "err_save"
            }
        }
    }

    /** SNIP-MERGE: napisy importu ekranu bloków kodu mówią o blokach, nie o snippetach. */
    private fun kindKey(key: String) = if (kind == SnippetData.KIND_TEXT) key + "_blocks" else key

    private fun buildPreviewRows() {
        val p = pending ?: return
        val d = data.diff(p.data, kind)
        row(R_NOTE, SnippetText.f(this, kindKey("import_summary"), p.data.countKind(kind), d[0], d[1]))
        if (p.skipped > 0) {
            row(R_NOTE, SnippetText.f(this, "import_skipped", p.skipped))
            for (pr in p.problems) row(R_NOTE, "• " + SnippetText.problem(this, pr))
        }
        addRadio(SnippetData.MERGE_KEEP, t(kindKey("merge_keep")))
        addRadio(SnippetData.MERGE_OVERWRITE, t(kindKey("merge_overwrite")))
        addRadio(SnippetData.REPLACE_ALL, t(kindKey("replace_all")))
    }

    private fun addRadio(how: Int, label: String) {
        row(R_RADIO, label).apply {
            checked = mergeHow == how
            click = { mergeHow = how; rebuild() }
        }
    }

    // ---------------------------------------------------------------- nawigacja i akcje

    private fun openEditor(m: String, shortcut: String?, g: String) {
        val i = Intent(this, editor).putExtra("mode", m).putExtra("group", g)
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

    /**
     * Nazwa grupy w oknie z polem w ramce (jak „Nazwa folderu SAF”); [handler] zwraca klucz błędu albo null.
     * Przy błędzie okno zostaje otwarte z komunikatem w polu.
     */
    private fun showInput(initial: String, handler: (String) -> String?) {
        val input = EditText(this).apply {
            setSingleLine()
            filters = arrayOf(android.text.InputFilter.LengthFilter(SnippetData.MAX_GROUP_INPUT))
            hint = t("group_name")
            setText(initial)
            setSelection(text.length)
        }
        val pad = dp(20)
        val box = android.widget.FrameLayout(this).apply { setPadding(pad, pad / 2, pad, 0); addView(AppUi.labeled(input)) }
        val dialog = AppUi.show(android.app.AlertDialog.Builder(this)
            .setTitle(t("rename_group"))
            .setView(box)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null))
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        input.requestFocus()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val err = handler(SnippetData.cleanGroup(input.text.toString()))
            if (err != null) input.error = t(err) else { dialog.dismiss(); rebuild() }
        }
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
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, if (kind == SnippetData.KIND_TEXT) "code-blocks.json" else "emmet-snippets.json"), REQ_EXPORT)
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
        else if (requestCode == REQ_EXPORT) writeExport(uri, EmmetSnippets.load(this).toJson(kind))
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
            ui.post {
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
            ui.post {
                Toast.makeText(app, SnippetText.t(app, if (ok) "exported" else "export_fail"), Toast.LENGTH_LONG).show()
            }
        }, "SnippetExport").start()
    }

    private fun applyImport() {
        val p = pending ?: return endPreview()
        val next = data.copy()
        val r = next.merge(p.data, mergeHow, kind)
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
            preview -> endPreview()
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    // ---------------------------------------------------------------- menu

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        if (preview) return true
        val add = Ui.drawable(this, "ic_menu_add_snippet").takeIf { it != 0 } ?: android.R.drawable.ic_menu_add
        menu.add(0, M_ADD, 0, t(addKey)).setIcon(add).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        menu.add(0, M_IMPORT, 2, t("import_all")).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        menu.add(0, M_EXPORT, 3, t("export_all")).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> { @Suppress("DEPRECATION") onBackPressed(); return true }
            M_ADD -> {   // w języku i grupie ostatnio otwartych (jeśli nadal są otwarte)
                val m = focusMode?.takeIf { it in openLangs && data.languages(kind).contains(it) }
                openEditor(m ?: defaultMode, null, if (m != null && groupId(m, focusGroup) in openGroups) focusGroup else "")
            }
            M_IMPORT -> startImport()
            M_EXPORT -> startExport()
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
        override fun isEnabled(i: Int): Boolean = rows[i].let { it.type != R_NOTE || it.click != null }

        override fun getView(i: Int, convert: View?, parent: ViewGroup?): View {
            val r = rows[i]
            val c = this@SnippetListActivity
            val view: View = when (r.type) {
                R_NOTE -> ListRows.note(c, r.title)
                R_RADIO -> LinearLayout(c).apply {
                    setPadding(dp(16), dp(4), dp(16), dp(4))
                    addView(RadioButton(c).apply {
                        text = r.title
                        isChecked = r.checked
                        isClickable = false
                        isFocusable = false
                        textSize = 16f
                        setTextColor(primary)
                    })
                }
                else -> rowView(r)
            }
            AppUi.applyFont(view)
            return view
        }
    }

    /** Wiersz drzewa: jak wiersze Ustawień (16/13 sp, 64 dp), wcięty o poziom, ze strzałką albo „⋮”. */
    private fun rowView(r: Row): View {
        val c = this
        val secondary = ListRows.color(c, "text_secondary", android.R.attr.textColorSecondary)
        val widgets = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        r.more?.let { action ->
            widgets.addView(ImageView(c).apply {
                setImageResource(AppUi.id(c, "ic_more", "drawable"))
                imageTintList = android.content.res.ColorStateList.valueOf(secondary)
                contentDescription = t("group_options")
                isFocusable = false
                val a = c.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackgroundBorderless))
                background = a.getDrawable(0); a.recycle()
                setPadding(dp(8), dp(8), dp(8), dp(8))
                setOnClickListener { action(it) }
            }, LinearLayout.LayoutParams(dp(40), dp(40)))
        }
        r.open?.let { open ->
            widgets.addView(ImageView(c).apply {
                setImageResource(AppUi.id(c, "ic_fs_expand", "drawable"))
                imageTintList = android.content.res.ColorStateList.valueOf(secondary)
                rotation = if (open) 180f else 0f
            }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginStart = dp(8) })
        }
        val row = ListRows.row(c, null, r.title, r.sub, widgets.takeIf { it.childCount > 0 })
        row.view.setPaddingRelative(dp(16 + 20 * r.level), row.view.paddingTop, row.view.paddingEnd, row.view.paddingBottom)
        if (r.level == 0 && r.open != null) row.title.paint.isFakeBoldText = true
        if (r.level == 2) row.sub.apply { typeface = android.graphics.Typeface.MONOSPACE; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        return row.view
    }

    companion object {
        private const val REQ_IMPORT = 1
        private const val REQ_EXPORT = 2
        private const val R_ITEM = 1
        private const val R_RADIO = 3
        private const val R_NOTE = 4
        private const val M_ADD = 1
        private const val M_IMPORT = 2
        private const val M_EXPORT = 3
        private const val M_RENAME = 6
        private const val M_DELETE_GROUP = 7
        private var pending: SnippetData.Parsed? = null
        private var importReady = false
        private var live: SnippetListActivity? = null
    }
}
