package com.code.ide.editor

import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.extension.ExtensionCatalogActivity
import com.code.ide.tools.Problem
import com.code.ide.tools.ToolHost
import com.code.ide.tools.ToolsEngine
import com.code.ide.ui.AppUi
import com.code.ide.ui.BottomSheet
import com.code.ide.ui.Buttons
import com.code.ide.ui.Dialogs
import com.code.ide.ui.ListRows
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import java.lang.ref.WeakReference
import org.json.JSONArray
import org.json.JSONObject

/**
 * Sprawdzanie bieżącego pliku narzędziami z rozszerzeń: podkreślenia w tekście, tło numerów linii, pasek pod edytorem i lista.
 * Biegnie po przerwie w pisaniu; wynik dla starszego tekstu przepada, a pokazane zakresy przesuwają się z tekstem.
 */
class EditorProblems(private val a: CodeActivity) {
    private var list: List<Problem> = emptyList()
    private var doc: WeakReference<Document>? = null
    private var version = -1L
    /** Narzędzia, które w tym dokumencie nie odpowiedziały; bez ponawiania przy każdym znaku. */
    private val failed = HashSet<String>()
    private var generation = 0
    /** Programy sprawdzające starszy tekst; nowe sprawdzanie je kończy, skrypty zostają (zatrzymany worker ładowałby się od nowa). */
    private val running = ArrayList<ToolHost.Job>()
    private var bar: Bar? = null
    private val pending = Runnable { check() }
    /** Sprawdzanie zaplanowane albo w toku. */
    private var due = false

    val count get() = list.size
    /** Czy dla bieżącego pliku jest włączone narzędzie. */
    fun available(): Boolean = a.compatDocument()?.let { ToolsEngine.checkers(a, ToolsEngine.language(it, a)).isNotEmpty() } == true

    private fun line(offset: Int) = a.textEditor.index.lineForOffset(offset)

    /** Nowa treść pola: inny dokument albo powrót do edytora (mogły się zmienić ustawienia). */
    fun reset() {
        val d = a.compatDocument()
        if (d == null || doc?.get() !== d || version != d.textVersion()) show(emptyList())
        doc = d?.let(::WeakReference)
        failed.clear()
        CodeEngine.warm(a)
        schedule(START_DELAY)
    }

    /** Zmiana tekstu pola; wołane w trakcie zmiany, więc widoki odświeża dopiero [schedule]. */
    fun changed(start: Int, before: Int, after: Int) {
        if (list.isNotEmpty()) { list = Problem.shift(list, start, before, after); a.textEditor.showProblems(list) }
        schedule(TYPE_DELAY)
    }

    private fun next(): Int { running.forEach { it.cancel() }; running.clear(); return ++generation }

    private fun schedule(delay: Long) {
        next()
        due = true
        Ui.main.removeCallbacks(pending)
        Ui.main.postDelayed(pending, delay)
    }

    fun stop() { next(); Ui.main.removeCallbacks(pending) }
    /** Powrót na ekran: to, co przerwało [stop]. */
    fun resume() { if (due) schedule(START_DELAY) }

    private fun check(asked: Boolean = false, done: (() -> Unit)? = null) {
        val d = a.compatDocument()
        val editor = a.textEditor
        if (a.isFinishing || d == null) return
        val language = ToolsEngine.language(d, a)
        val tools = if (asked || ToolsEngine.checksWhileTyping(a)) ToolsEngine.checkers(a, language).filter { asked || it.key !in failed } else emptyList()
        if (tools.isEmpty() || editor.length() > ToolsEngine.MAX_TEXT) {
            due = false
            if (asked && tools.isNotEmpty()) Notice.show(a, AppUi.text(a, "tool_too_large", tools[0].name, ToolsEngine.MAX_TEXT / 1024), group = GROUP)
            return show(emptyList())
        }
        Ui.main.removeCallbacks(pending)
        val run = next()
        val at = d.textVersion()
        val text = editor.text.toString()
        val name = d.getName(); val path = if (d.isLocal()) d.getPath() else null
        val unit = a.tabCharacter; val tab = editor.tabSize
        val results = arrayOfNulls<List<Problem>>(tools.size)
        var left = tools.size
        for ((i, tool) in tools.withIndex()) {
            val job = ToolHost.run(a, tool, "check", language, LIMIT, { ToolsEngine.request(tool, text, language, name, path, unit, tab, 0, 0) }) { r ->
                results[i] = (r.value as? JSONArray)?.let { Problem.parse(it, text.length) }
                if (results[i] != null) failed.remove(tool.key)
                else if (r.error != "cancelled") {
                    failed.add(tool.key)
                    if (asked) Notice.show(a, FormatAction.failure(a, tool.name, r.error), group = GROUP)
                }
                if (--left > 0 || a.isFinishing || run != generation || a.compatDocument() !== d || d.textVersion() != at) return@run
                due = false
                doc = WeakReference(d); version = at
                show(Problem.merge(results.filterNotNull(), ::line))
                fixable(d, at)
                if (results.any { it != null }) done?.invoke()
            }
            if (tool.tool.program != null) running.add(job)
        }
    }

    // --- poprawki ------------------------------------------------------------------------------------------------

    private fun at(all: List<Problem>) = JSONObject().put("at", JSONArray(all.map { JSONObject().put("start", it.start).put("end", it.end).put("rule", it.rule) }))

    /** Zaznacza problemy, które silnik umie poprawić, żeby od razu mieć przy nich „Napraw”. */
    private fun fixable(d: Document, version: Long) {
        val asked = list.filter { it.rule != null }.take(MAX_FIXES)
        val p = (if (asked.isEmpty()) null else CodeEngine.quiet(a)) ?: return
        CodeEngine.ask(a, p, "fixes", a.textEditor.text.toString(), 0, quiet = true, more = at(asked)) { o, _ ->
            val fixes = o?.optJSONArray("fixes")
            if (fixes == null || a.compatDocument() !== d || d.textVersion() != version) return@ask
            for ((i, it) in asked.withIndex()) it.engine = (fixes.optJSONArray(i)?.length() ?: 0) > 0
            updateBar()
        }
    }

    /** Poprawki [problem] dla obecnego tekstu, reguł i silnika: jedna od razu, kilka do wyboru. */
    private fun fix(problem: Problem) {
        val d = a.compatDocument() ?: return
        if (!LineActions.writable(a.textEditor) || d.isLocked()) return Notice.show(a, AppUi.text(a, "format_json_read_only"), group = GROUP)
        val own = problem.fixes.map { CodeEngine.Fix(it.title.ifEmpty { problem.message }, CodeEngine.Edit(it.start, it.end, it.text), AppUi.text(a, "problems_from_rule")) }
        val p = if (problem.engine) CodeEngine.place(a) else null
        if (p == null) return choose(d, d.textVersion(), own)
        val version = d.textVersion(); val text = a.textEditor.text.toString()
        CodeEngine.ask(a, p, "fixes", text, 0, more = at(listOf(problem))) { o, error ->
            if (!same(d, version)) return@ask
            if (o == null && own.isEmpty()) { if (error != "cancelled") Notice.show(a, FormatAction.failure(a, p.tool.name, error), group = GROUP); return@ask }
            choose(d, version, CodeEngine.unique(text, own + o?.optJSONArray("fixes")?.optJSONArray(0)?.let { f -> (0 until f.length()).map { f.getJSONObject(it) } }.orEmpty()
                .mapNotNull { f -> CodeEngine.merge(text, f.getJSONArray("edits"))?.let {
                    CodeEngine.Fix(f.getString("title"), it, if (f.optBoolean("empty")) AppUi.text(a, "problems_from_empty") else "TypeScript") } }))
        }
    }

    private fun same(d: Document, version: Long) = !a.isFinishing && a.compatDocument() === d && d.textVersion() == version

    private fun choose(d: Document, version: Long, all: List<CodeEngine.Fix>) {
        fun apply(i: Int) = if (same(d, version)) EditorAssist.change(a.textEditor, all[i].edit) else Unit
        when (all.size) {
            0 -> Notice.show(a, AppUi.text(a, "problems_no_fix"), group = GROUP)
            1 -> { apply(0); fixed(all[0].title) }
            else -> Dialogs.pick(a, AppUi.text(a, "problems_fix"), all.map { it.title }, -1, all.map { it.group }, ::apply)
        }
    }

    private fun fixed(text: String) = Notice.show(a, text, action = AppUi.text(a, "action_bar_undo"), group = GROUP) { EditorActions.run(a, "action_undo") }

    /** Problemy, które reguły poprawią bez zmiany działania kodu. */
    private fun safe() = list.count { p -> p.fixes.any { it.safe } }

    /** Wszystkie takie poprawki w pliku, jednym krokiem cofania. */
    private fun fixAll() {
        val d = a.compatDocument() ?: return
        val tool = ToolsEngine.checkers(a, ToolsEngine.language(d, a)).firstOrNull { it.tool.program != null } ?: return
        FormatAction.fix(a, d, tool, LIMIT) { r, error -> when {
            a.isFinishing || error == "cancelled" -> {}
            error == "changed" -> Notice.show(a, AppUi.text(a, "format_changed"), group = GROUP)
            r?.text == null -> Notice.show(a, r?.message?.takeIf { it.isNotEmpty() } ?: FormatAction.failure(a, tool.name, error), group = GROUP)
            r.changed -> fixed(AppUi.text(a, "problems_fixed_all"))
            else -> Notice.show(a, AppUi.text(a, "problems_no_fix"), group = GROUP)
        } }
    }

    private fun show(new: List<Problem>) {
        val was = list
        list = new
        if (was.isNotEmpty() || new.isNotEmpty()) a.textEditor.showProblems(new)
        updateBar()
    }

    // --- pasek ---------------------------------------------------------------------------------------------------

    private class Bar(val view: View, val dot: GradientDrawable, val message: TextView, val details: TextView, val fix: View)

    /** Pasek pod edytorem; w poziomie przy otwartej klawiaturze ekranowej ukryty, bo na tekst zostaje kilka wierszy. */
    fun updateBar() {
        val short = a.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE && ExtraKeys.softKeyboardVisible(a)
        val p = if (short || list.isEmpty()) null else current()
        if (p == null) { bar?.let { if (it.view.visibility != View.GONE) it.view.visibility = View.GONE }; return }
        val b = bar ?: create().also { bar = it }
        val errors = list.count { it.error }; val warnings = list.size - errors
        val details = AppUi.text(a, "problems_line", line(p.start) + 1) + " · " + listOfNotNull(
            AppUi.text(a, "problems_errors", errors).takeIf { errors > 0 }, AppUi.text(a, "problems_warnings", warnings).takeIf { warnings > 0 }).joinToString()
        b.dot.setColor(color(p.error))
        if (b.message.text.toString() != p.message) b.message.text = p.message
        if (b.details.text.toString() != details) b.details.text = details
        (if (p.fix) View.VISIBLE else View.GONE).let { if (b.fix.visibility != it) b.fix.visibility = it }
        if (b.view.visibility != View.VISIBLE) b.view.visibility = View.VISIBLE
    }

    /** Problem pokazany na pasku. */
    private fun current() = Problem.shown(list, a.textEditor.selectionStart.coerceIn(0, a.textEditor.length()), ::line)

    private fun create(): Bar {
        fun dp(v: Int) = Ui.dp(a, v)
        val secondary = Ui.color(a, "text_secondary")
        val dot = GradientDrawable().apply { shape = GradientDrawable.OVAL }
        val message = Ui.text(a, "", 15f, false, Ui.color(a, "text_primary")).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }
        val details = Ui.text(a, "", 13f, false, secondary).apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END }
        val fix = ListRows.iconButton(a, "tools", AppUi.text(a, "problems_fix")) { current()?.let(::fix) }
        val card = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(4), dp(8))
            addView(View(a).apply { background = dot }, LinearLayout.LayoutParams(dp(12), dp(12)).apply { marginEnd = dp(14) })
            addView(LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; addView(message); addView(details) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(fix)
            addView(ListRows.iconButton(a, "outline", AppUi.text(a, "problems_title")) { showList() })
            ListRows.card(this, true, true)
            setOnClickListener { current()?.let { jump(a, it.start) } }
        }
        val frame = LinearLayout(a).apply {
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setStroke(dp(1), (secondary and 0xFFFFFF) or 0x59000000) }
            addView(card, LinearLayout.LayoutParams(-1, -2))
        }
        val view = LinearLayout(a).apply {
            setPadding(dp(8), dp(6), dp(8), dp(8))
            addView(frame, LinearLayout.LayoutParams(-1, -2))
            AppUi.applyFont(this)
        }
        a.keyboardLayout.addView(view, a.keyboardLayout.indexOfChild(a.keyboard), LinearLayout.LayoutParams(-1, -2))
        return Bar(view, dot, message, details, fix)
    }

    // --- lista ---------------------------------------------------------------------------------------------------

    /** „Problemy” z menu i skrótu: sprawdza teraz (także przy wyłączonym sprawdzaniu podczas pisania) i otwiera listę. */
    fun open() {
        val d = a.compatDocument() ?: return
        if (!suits(a, d)) return
        if (available()) return check(asked = true) { if (list.isEmpty()) Notice.show(a, AppUi.text(a, "problems_none"), action = if (project() == null) null else AppUi.text(a, "problems_project"), group = GROUP) { openProject() } else showList() }
        val off = ToolsEngine.all(a).firstOrNull { ToolsEngine.language(d, a) in it.tool.check }
        if (off != null) Notice.show(a, AppUi.text(a, "format_off", off.name), action = AppUi.text(a, "extensions_tools"), group = GROUP) { FormatAction.openTools(a) }
        else Notice.show(a, AppUi.text(a, "problems_no_tool"), action = AppUi.text(a, "extensions_title"), group = GROUP) { ExtensionCatalogActivity.open(a) }
    }

    /** Narzędzie, które sprawdza cały projekt. */
    private fun project() = ToolsEngine.checkers(a, "typescript").firstOrNull { it.tool.program != null }
    private fun openProject() { project()?.let { com.code.ide.browser.ResultsActivity.problems(a, it) } }

    private fun showList() {
        if (a.isFinishing || list.isEmpty()) return
        val index = a.textEditor.index
        val items = ArrayList<Any>()
        for ((key, part) in listOf("problems_group_errors" to list.filter { it.error }, "problems_group_warnings" to list.filter { !it.error }))
            if (part.isNotEmpty()) { items.add(key); items.addAll(part) }
        val sheet = BottomSheet(a)
        val rows = ListRows.dialogList(a, object : ListRows.DialogAdapter(a) {
            override fun getCount() = items.size
            override fun isHeader(i: Int) = items[i] is String
            override fun item(i: Int): View = when (val it = items[i]) {
                is Problem -> {
                    val l = index.lineForOffset(it.start)
                    val place = AppUi.text(a, "problems_place", l + 1, it.start - index.start(l) + 1)
                    row(a, it.error, it.message, listOfNotNull(place, it.rule).joinToString(" · ")).also { v ->
                        if (it.fix) (v as LinearLayout).addView(ListRows.iconButton(a, "tools", AppUi.text(a, "problems_fix")) { _ -> sheet.dismiss(); fix(it) }.apply { isFocusable = false })
                    }
                }
                else -> ListRows.header(a, AppUi.text(a, it as String))
            }.also(AppUi::applyFont)
        })
        rows.setOnItemClickListener { _, _, i, _ -> (items[i] as? Problem)?.let { sheet.dismiss(); jump(a, it.start) } }
        sheet.content.addView(Ui.text(a, AppUi.text(a, "problems_in", a.compatDocument()?.getName().orEmpty()), 22f, false, Ui.color(a, "text_primary")),
            LinearLayout.LayoutParams(-1, -2).apply { setMargins(Ui.dp(a, 24), Ui.dp(a, 4), Ui.dp(a, 24), Ui.dp(a, 8)) })
        // dłuższa lista: połowa ekranu, żeby było widać kod
        sheet.content.addView(rows, LinearLayout.LayoutParams(-1, if (items.size > 6) a.resources.displayMetrics.heightPixels / 2 else ViewGroup.LayoutParams.WRAP_CONTENT))
        fun button(text: String, style: Int, run: () -> Unit) = sheet.content.addView(Ui.button(a, text) { sheet.dismiss(); run() }.also { Buttons.styleButton(it, style) },
            LinearLayout.LayoutParams(-1, -2).apply { setMargins(Ui.dp(a, 24), Ui.dp(a, 12), Ui.dp(a, 24), 0) })
        safe().let { if (it > 0) button(AppUi.text(a, "problems_fix_all", it), AppUi.BTN_PRIMARY, ::fixAll) }
        if (project() != null) button(AppUi.text(a, "problems_project"), AppUi.BTN_TONAL, ::openProject)
        sheet.content.addView(View(a), LinearLayout.LayoutParams(-1, Ui.dp(a, 12)))
        sheet.show()
    }

    companion object {
        fun suits(a: CodeActivity, d: Document) = ToolsEngine.suits(a, d) { it.check }

        private const val GROUP = "problems"
        private const val TYPE_DELAY = 700L
        private const val START_DELAY = 400L
        private const val LIMIT = 20_000L   // pierwsze sprawdzenie typów dużego projektu
        private const val MAX_FIXES = 50

        fun color(error: Boolean) = if (error) 0xFFFF6B6B.toInt() else 0xFFF2B84B.toInt()

        /** Wiersz problemu z kropką w kolorze ważności. */
        fun row(c: android.content.Context, error: Boolean, message: String, sub: String): View = ListRows.row(c, null, message, sub).view.also { row ->
            row.addView(View(c).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color(error)) } }, 0,
                LinearLayout.LayoutParams(Ui.dp(c, 12), Ui.dp(c, 12)).apply { marginStart = Ui.dp(c, 4); marginEnd = Ui.dp(c, 18) })
        }

        /** Najwyższy widok pod edytorem: pasek problemów, a gdy go nie ma – dodatkowe klawisze, w terminalu jego klawisze; nad nim stają komunikaty i podpowiedzi. */
        fun bottom(a: android.app.Activity): View? =
            (a as? CodeActivity)?.takeIf { it.terminal.shown }?.findViewById<View>(android.R.id.content)?.findViewWithTag(TerminalTab.KEYS_TAG)
                ?: (a as? CodeActivity)?.problems?.bar?.view?.takeIf { it.isShown && it.height > 0 } ?: a.findViewById(AppUi.id(a, "keyboard", "id"))

        fun jump(a: CodeActivity, offset: Int) {
            val e = a.textEditor
            e.requestFocus()
            e.setSelection(offset.coerceIn(0, e.length()))
        }
    }
}
