package com.code.ide.browser

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.code.ide.CodeActivity
import com.code.ide.editor.CodeEngine
import com.code.ide.editor.EditCommands
import com.code.ide.editor.EditorProblems
import com.code.ide.editor.FileActions
import com.code.ide.editor.SearchReplace
import com.code.ide.files.LocalFileSystem
import com.code.ide.files.Replacement
import com.code.ide.files.ResultRow
import com.code.ide.tools.ToolsEngine
import com.code.ide.ui.AppUi
import com.code.ide.ui.Buttons
import com.code.ide.ui.Dialogs
import com.code.ide.ui.ListRows
import com.code.ide.ui.Notice
import com.code.ide.ui.Screen
import com.code.ide.ui.Ui
import com.code.ide.util.Prefs

/** „Szukaj w folderze”, „Problemy projektu”, „Znajdź użycia” i „Zmień nazwę”: folder, wyniki według plików; dotknięcie wiersza otwiera plik w tym miejscu. */
class ResultsActivity : Screen() {
    private lateinit var results: FolderResults
    private lateinit var status: TextView
    private lateinit var place: ListRows.Row
    private lateinit var go: TextView
    private var field: EditText? = null
    private var bar: View? = null
    private lateinit var page: LinearLayout
    private val changed = { if (!isDestroyed) show() }
    private val adapter by lazy { Rows() }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        results = current ?: return finish()   // proces zaczął się od nowa: wyników już nie ma
        val problems = results.tool != null; val rename = results.rename
        title = if (rename != null) rename.new?.let { rename.old + " → " + it } ?: t("nav_uses_of", rename.old) else t(if (problems) "problems_project" else "search_title")
        val list = ListView(this).apply {
            ListRows.cardList(this)
            adapter = this@ResultsActivity.adapter
            setOnItemClickListener { _, _, i, _ -> (this@ResultsActivity.adapter.items[i] as? Pair<*, *>)?.let { open(it.first as FolderResults.Group, it.second as ResultRow) } }
        }
        place = ListRows.row(this, "folder", "", "") { if (rename == null) pickFolder() }.also { it.view.isClickable = rename == null }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(4))
            addView(ListRows.cardItem(place.view, first = true, last = true, top = true), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(8) })
        }
        if (!problems) {
            val p = Prefs.of(applicationContext)
            fun option(label: String, key: String, on: Boolean) = box.addView(Buttons.switch(this).apply {
                text = t(label); isChecked = p.getBoolean(key, on); minHeight = dp(44)
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
                setTextColor(Ui.appColor(this@ResultsActivity, "text_primary", Ui.primary(this@ResultsActivity)))
                setOnCheckedChangeListener { _, v -> p.edit().putBoolean(key, v).apply() }
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { marginStart = dp(8); marginEnd = dp(8) })
            option("find_switch_regex", REGEX, false)
            option("find_switch_case", CASE, true)
        }
        go = Ui.button(this, "") { if (results.running) results.stop() else start() }
        Buttons.styleButton(go, AppUi.BTN_PRIMARY)
        status = Ui.text(this, "", 14f, false, Ui.secondary(this)).apply { setPadding(dp(24), dp(4), dp(24), dp(8)); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        box.addView(go, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4); bottomMargin = dp(4) })
        val search = if (problems) null else Dialogs.search(this, t("find_pattern"), results.query ?: Prefs.of(applicationContext).getString(QUERY, "")) {}.apply {
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setSelectAllOnFocus(true)
            // Enter z klawiatury fizycznej przychodzi dwa razy – liczy się puszczenie
            setOnEditorActionListener { _, _, e -> if (e == null || e.action == KeyEvent.ACTION_UP) start(); true }
        }
        field = search
        page = page(list, *listOfNotNull(search?.let(::searchBar), box, status).toTypedArray()).also { AppUi.applyFont(it) }
        setContentView(page)
        results.changed = changed
        show()
        if (state == null && !results.running && results.groups.isEmpty()) if (problems) start() else search?.let { it.post { it.requestFocus(); getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(it, 0) } }
    }

    override fun onDestroy() {
        if (::results.isInitialized && results.changed === changed) { results.changed = null; if (isFinishing) results.stop() }   // te same wyniki mógł już przejąć nowy ekran
        super.onDestroy()
    }

    private fun start() {
        if (FolderResults.changing) return
        if (results.rename != null) return results.uses()
        if (results.tool != null) return results.check()
        val f = field ?: return
        val text = f.text.toString(); val p = Prefs.of(applicationContext)
        if (text.isEmpty()) return
        val regex = p.getBoolean(REGEX, false)
        if (!SearchReplace.valid(text, regex)) { f.error = t("find_bad_pattern"); return }
        p.edit().putString(QUERY, text).apply()
        getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(f.windowToken, 0)
        f.clearFocus()
        results.search(text, regex, p.getBoolean(CASE, true))
    }

    private fun pickFolder() = FileDialog(this, FileDialog.DialogType.FOLDER, results.fs, results.folder)
        .pickFolder(t("search_folder_title"), t("search_folder_here"), emptyList()) { to ->
            results.stop()
            results.folder = to
            if (results.tool == null) FolderResults.remember(this, results.fs, to)
            show()
            if (results.tool != null || !field?.text.isNullOrEmpty()) start()
        }

    private fun show() {
        place.title.text = FolderResults.title(results.folder)
        place.sub.text = results.folder.getDisplayPath(); place.sub.visibility = View.VISIBLE
        go.text = t(if (results.running) "run_stop" else if (results.tool != null) "problems_project_again" else "search_go")
        go.visibility = if (results.rename == null || results.running) View.VISIBLE else View.GONE
        status.text = results.status; status.visibility = if (results.status.isEmpty()) View.GONE else View.VISIBLE
        adapter.items = results.groups.flatMap { g -> listOf<Any>(g) + g.rows.map { g to it } }
        adapter.notifyDataSetChanged()
        bar?.let(page::removeView)
        bar = if (results.tool != null && results.rename?.new == null || results.running || FolderResults.changing) null else bar()
        bar?.let { page.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
    }

    /** Zamień… | Cofnij zamianę, a w podglądzie Zamień (pliki) | Anuluj. */
    private fun bar(): View? {
        val undo = Dialogs.Choice(t("replace_undo")) { Dialogs.confirm(this, t("replace_undo"), t("replace_undo_note"), t("action_bar_undo"), danger = false) { results.undo(this) } }
            .takeIf { Replacement.undoable(applicationContext) }
        if (results.with != null) {
            val n = results.chosen.size
            return Buttons.bottomBar(this, Ui.button(this, t("find_do_replace") + " ($n)") { results.replace(this) }.apply { isEnabled = n > 0; alpha = if (n > 0) 1f else 0.4f },
                Dialogs.Choice(t("generic_cancel")) { if (results.rename != null) finish() else results.preview(null) })
        }
        if (results.groups.isEmpty()) return undo?.let { Buttons.bottomBar(this, Ui.button(this, it.text) { it.click() }) }
        return Buttons.bottomBar(this, Ui.button(this, t("replace_go")) { askReplacement() }, *listOfNotNull(undo).toTypedArray())
    }

    private fun askReplacement() {
        val text = EditText(this).apply { hint = t("find_replace_with"); setSingleLine() }
        Dialogs.input(this, t("find_do_replace"), text, t("replace_show"), t("replace_note")) { dialog ->
            if (results.preview(text.text.toString())) dialog.dismiss() else text.error = t("replace_bad")
        }
    }

    private fun open(g: FolderResults.Group, r: ResultRow) {
        val fs = results.fs
        pending = { a ->
            FileActions.open(a, fs, g.file) {
                EditCommands.select(a, r.line, r.column, r.length)?.let { visited = it }
            }
        }
        startActivity(Intent(this, CodeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    private inner class Rows : ListRows.DialogAdapter(this) {
        var items: List<Any> = emptyList()
        private val mark = (AppUi.fill(this@ResultsActivity) and 0xFFFFFF) or 0x66000000
        override fun getCount() = items.size
        override fun isHeader(i: Int) = items[i] is FolderResults.Group
        override fun item(i: Int): View {
            val g = items[i] as? FolderResults.Group
            if (g != null && results.with != null) return choice(g)
            if (g != null) return ListRows.header(this@ResultsActivity, g.path + " · " + g.rows.size).also(AppUi::applyFont)
            val (first, second) = items[i] as Pair<*, *>
            val g0 = first as FolderResults.Group; val r = second as ResultRow
            val where = AppUi.text(this@ResultsActivity, "problems_place", r.line + 1, r.column + 1)
            if (r.error != null) return EditorProblems.row(this@ResultsActivity, r.error, r.text, listOfNotNull(where, r.rule).joinToString(" · ")).also(AppUi::applyFont)
            val new = if (g0.on && results.locked(g0) == null) results.preview(r) else null
            val text = SpannableStringBuilder(r.text)
            val end = (r.at + r.length).coerceAtMost(r.text.length)
            if (r.at in 0 until end) for (span in listOf(BackgroundColorSpan(mark), StyleSpan(Typeface.BOLD))) text.setSpan(span, r.at, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (new != null && r.at in 0..end) {   // stare przekreślone, za nim nowe wyróżnione
                text.clearSpans()
                text.setSpan(StrikethroughSpan(), r.at, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                text.insert(end, new)
                for (span in listOf(BackgroundColorSpan(mark), StyleSpan(Typeface.BOLD))) text.setSpan(span, end, end + new.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            return ListRows.row(this@ResultsActivity, null, text, where).also { it.title.maxLines = 2; it.title.ellipsize = android.text.TextUtils.TruncateAt.END }.view.also(AppUi::applyFont)
        }

        /** Nagłówek pliku z wyborem do zamiany. */
        private fun choice(g: FolderResults.Group): View {
            val c = this@ResultsActivity
            val reason = results.locked(g); val locked = reason != null
            val box = CheckBox(c).apply { isChecked = g.on && !locked; isEnabled = !locked; contentDescription = g.path; setOnClickListener { g.on = isChecked; c.show() } }
            return LinearLayout(c).apply {
                gravity = android.view.Gravity.BOTTOM
                addView(ListRows.header(c, g.path + " · " + if (reason != null) t(reason) else g.rows.size.toString()), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(box, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                if (!locked) setOnClickListener { box.performClick() }
                AppUi.applyFont(this)
            }
        }
    }

    companion object {
        private const val QUERY = "search_query"
        private const val REGEX = "search_regex"
        private const val CASE = "search_ignore_case"
        private var current: FolderResults? = null
        /** Trafienie zaznaczone po otwarciu z wyników: to nie nowe zapytanie, tylko powrót do listy. */
        private var visited: String? = null
        /** Miejsce do otwarcia, gdy edytor wróci na ekran (system mógł go w tym czasie zamknąć i utworzyć od nowa). */
        private var pending: ((CodeActivity) -> Unit)? = null

        /** Pliki zmienione przez zamianę (kopia robocza → czas zapisu), których karty mają jeszcze starą treść. */
        val fresh = HashMap<String, Long>()

        fun deliver(a: CodeActivity) {
            if (fresh.isNotEmpty()) { FileActions.reread(a, fresh.toMap()); fresh.clear() }
            val open = pending ?: return; pending = null
            a.textEditor.post { if (!a.isFinishing) open(a) }
        }

        /** Zaznaczony tekst jednej linii trafia do pola; bez niego wracają ostatnie wyniki. */
        fun search(a: CodeActivity) {
            val (fs, folder) = FolderResults.place(a, search = true)
            val e = a.textEditor
            val lo = minOf(e.selectionStart, e.selectionEnd); val hi = maxOf(e.selectionStart, e.selectionEnd)
            val picked = if (lo in 0 until hi && hi - lo <= 200) e.text.subSequence(lo, hi).toString().takeIf { '\n' !in it && it != visited } else null
            if (picked != null) Prefs.of(a.applicationContext).edit().putString(QUERY, picked).apply()
            val last = current?.takeIf { picked == null && it.tool == null && it.fs.getUID() == fs.getUID() && it.folder.getPath() == folder.getPath() }
            show(a, last ?: FolderResults(a.applicationContext, fs, folder, null))
        }

        fun problems(a: CodeActivity, tool: ToolsEngine.Tool) {
            val (fs, folder) = FolderResults.place(a)
            if (fs !is LocalFileSystem) return Notice.show(a, AppUi.text(a, "problems_project_local"))
            show(a, FolderResults(a.applicationContext, fs, folder, tool))
        }

        /** Użycia nazwy z miejsca [at] albo podgląd jej zmiany. */
        internal fun rename(a: CodeActivity, at: CodeEngine.Place, what: FolderResults.Rename) {
            val folder = CodeEngine.root(at.fs ?: return, at.doc.getFile() ?: return) ?: return
            show(a, FolderResults(a.applicationContext, at.fs, folder, at.tool, what))
        }

        private fun show(a: CodeActivity, r: FolderResults) {
            r.unsaved = FolderResults.unsaved(a)
            if (current !== r) { current?.stop(); visited = null }
            current = r
            a.startActivity(Intent(a, ResultsActivity::class.java))
        }
    }
}
