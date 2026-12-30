package com.code.ide.editor

import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.extension.ExtensionCatalogActivity
import com.code.ide.textops.LineActions
import com.code.ide.tools.CodeEngine
import com.code.ide.tools.Problem
import com.code.ide.tools.ToolHost
import com.code.ide.tools.Tools
import com.code.ide.ui.AppUi
import com.code.ide.ui.BottomSheet
import com.code.ide.ui.Gutter
import com.code.ide.ui.ListRows
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference

/**
 * Sprawdzanie bieżącego pliku narzędziami z rozszerzeń: podkreślenia w tekście, tło numerów linii ([Gutter]), pasek pod edytorem i lista.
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
    fun available(): Boolean = a.compatDocument()?.let { Tools.checkers(a, Tools.language(it, a)).isNotEmpty() } == true

    private fun line(offset: Int) = a.textEditor.lineIndex().lineForOffset(offset)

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
        if (list.isNotEmpty()) list = Problem.shift(list, start, before, after)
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
        val language = Tools.language(d, a)
        val tools = if (asked || Tools.checksWhileTyping(a)) Tools.checkers(a, language).filter { asked || it.key !in failed } else emptyList()
        if (tools.isEmpty() || editor.length() > Tools.MAX_TEXT) {
            due = false
            if (asked && tools.isNotEmpty()) Notice.show(a, AppUi.text(a, "tool_too_large", tools[0].name, Tools.MAX_TEXT / 1024), group = GROUP)
            return show(emptyList())
        }
        Ui.main.removeCallbacks(pending)
        val run = next()
        val at = d.textVersion()
        val text = editor.text.toString()
        val name = d.getName().orEmpty(); val path = if (d.isLocal()) d.getPath() else null
        val unit = a.tabCharacter; val tab = editor.tabSize
        val results = arrayOfNulls<List<Problem>>(tools.size)
        var left = tools.size
        for ((i, tool) in tools.withIndex()) {
            val job = ToolHost.run(a, tool, "check", language, LIMIT, { Tools.request(tool, text, language, name, path, unit, tab, 0, 0) }) { r ->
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
            for ((i, it) in asked.withIndex()) it.fix = (fixes.optJSONArray(i)?.length() ?: 0) > 0
            updateBar()
        }
    }

    /** Poprawki [problem] dla obecnego tekstu: jedna od razu, kilka do wyboru. */
    private fun fix(problem: Problem) {
        val p = CodeEngine.quiet(a) ?: return; val version = p.doc.textVersion(); val text = a.textEditor.text.toString()
        CodeEngine.ask(a, p, "fixes", text, 0, more = at(listOf(problem))) { o, error ->
            if (a.isFinishing || a.compatDocument() !== p.doc || p.doc.textVersion() != version || !LineActions.writable(a.textEditor)) return@ask
            if (o == null) { if (error != "cancelled") Notice.show(a, FormatAction.failure(a, p.tool.name, error), group = GROUP); return@ask }
            val all = o.optJSONArray("fixes")?.optJSONArray(0)?.let { f -> (0 until f.length()).map { f.getJSONObject(it) } }.orEmpty()
                .mapNotNull { f -> CodeEngine.merge(text, f.getJSONArray("edits"))?.let { f.getString("title") to it } }
            fun apply(i: Int) = if (p.doc.textVersion() == version) EditorAssist.change(a.textEditor, all[i].second) else Unit
            when (all.size) {
                0 -> Notice.show(a, AppUi.text(a, "problems_no_fix"), group = GROUP)
                1 -> { apply(0); Notice.show(a, all[0].first, action = AppUi.text(a, "action_bar_undo"), group = GROUP) { EditorActions.run(a, "action_undo") } }
                else -> AppUi.show(android.app.AlertDialog.Builder(a).setTitle(AppUi.text(a, "problems_fix")).setNegativeButton(AppUi.text(a, "generic_cancel"), null)
                    .setItems(all.map { it.first }.toTypedArray()) { _, i -> apply(i) })
            }
        }
    }

    private fun show(new: List<Problem>) {
        val was = list
        list = new
        if (was.isNotEmpty() || new.isNotEmpty()) { a.textEditor.invalidate(); Gutter.refresh(a) }
        updateBar()
    }

    // --- edytor i numery linii -----------------------------------------------------------------------------------

    private val wave = Path()
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** Faliste podkreślenia widocznych wierszy; [canvas] jak w onDraw pola. */
    fun draw(canvas: Canvas) {
        if (list.isEmpty()) return
        val editor = a.textEditor
        val layout = editor.layout ?: return
        val clip = canvas.clipBounds
        val top = editor.extendedPaddingTop; val left = editor.compoundPaddingLeft
        val firstRow = layout.getLineForVertical(maxOf(0, clip.top - top)); val lastRow = layout.getLineForVertical(maxOf(0, clip.bottom - top))
        val from = layout.getLineStart(firstRow); val to = layout.getLineEnd(lastRow)
        val step = Ui.dp(a, 2).toFloat()
        pen.strokeWidth = step * 0.65f
        // ostrzeżenia pod błędami
        for (error in listOf(false, true)) for (p in list) {
            if (p.error != error || p.end < from || p.start > to || p.end > editor.length()) continue
            pen.color = color(p.error)
            wave.rewind()
            for (row in layout.getLineForOffset(maxOf(p.start, from))..layout.getLineForOffset(minOf(p.end, to))) {
                val s = maxOf(p.start, layout.getLineStart(row)); val e = minOf(p.end, layout.getLineVisibleEnd(row))
                if (e < s || e == s && p.end > p.start) continue
                val x1 = layout.getPrimaryHorizontal(s)
                // koniec na granicy zawiniętego wiersza ma współrzędną następnego
                val x2 = if (e == s) x1 else if (e == layout.getLineEnd(row) && row < layout.lineCount - 1) layout.getLineRight(row) else layout.getPrimaryHorizontal(e)
                val a1 = maxOf(minOf(x1, x2) + left, clip.left - 4 * step); val a2 = minOf(maxOf(maxOf(x1, x2), minOf(x1, x2) + 4 * step) + left, clip.right + 4 * step)
                val y = layout.getLineBaseline(row) + top + 1.5f * step
                var x = a1; var up = true
                wave.moveTo(x, y)
                while (x < a2) { x += step; wave.lineTo(x, if (up) y + step else y); up = !up }
            }
            canvas.drawPath(wave, pen)
        }
    }

    /** Kolory tła numerów: linia (od 0) → true dla błędu, false dla ostrzeżenia. */
    fun lines(): Map<Int, Boolean> {
        if (list.isEmpty()) return emptyMap()
        val size = a.textEditor.length()
        return HashMap<Int, Boolean>().apply { for (p in list) if (p.start <= size) { val l = line(p.start); put(l, p.error || get(l) == true) } }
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
        val secondary = Ui.appColor(a, "text_secondary", Ui.secondary(a))
        val dot = GradientDrawable().apply { shape = GradientDrawable.OVAL }
        val message = Ui.text(a, "", 15f, false, Ui.appColor(a, "text_primary", Ui.primary(a))).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }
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
        if (available()) return check(asked = true) { if (list.isEmpty()) Notice.show(a, AppUi.text(a, "problems_none"), action = if (project() == null) null else AppUi.text(a, "problems_project"), group = GROUP) { openProject() } else showList() }
        val off = Tools.all(a).firstOrNull { Tools.language(d, a) in it.tool.check }
        if (off != null) Notice.show(a, AppUi.text(a, "format_off", off.name), action = AppUi.text(a, "extensions_tools"), group = GROUP) { FormatAction.openTools(a) }
        else Notice.show(a, AppUi.text(a, "problems_no_tool"), action = AppUi.text(a, "extensions_title"), group = GROUP) { ExtensionCatalogActivity.open(a) }
    }

    /** Narzędzie, które sprawdza cały projekt. */
    private fun project() = Tools.checkers(a, "typescript").firstOrNull { it.tool.program != null }
    private fun openProject() { project()?.let { com.code.ide.files.ResultsActivity.problems(a, it) } }

    private fun showList() {
        if (a.isFinishing || list.isEmpty()) return
        val index = a.textEditor.lineIndex()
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
        sheet.content.addView(Ui.text(a, AppUi.text(a, "problems_in", a.compatDocument()?.getName().orEmpty()), 22f, false, Ui.appColor(a, "text_primary", Ui.primary(a))),
            LinearLayout.LayoutParams(-1, -2).apply { setMargins(Ui.dp(a, 24), Ui.dp(a, 4), Ui.dp(a, 24), Ui.dp(a, 8)) })
        // dłuższa lista: połowa ekranu, żeby było widać kod
        sheet.content.addView(rows, LinearLayout.LayoutParams(-1, if (items.size > 6) a.resources.displayMetrics.heightPixels / 2 else ViewGroup.LayoutParams.WRAP_CONTENT))
        if (project() != null) sheet.content.addView(Ui.button(a, AppUi.text(a, "problems_project")) { sheet.dismiss(); openProject() }.also { AppUi.styleButton(it, AppUi.BTN_TONAL) },
            LinearLayout.LayoutParams(-1, -2).apply { setMargins(Ui.dp(a, 24), Ui.dp(a, 12), Ui.dp(a, 24), Ui.dp(a, 12)) })
        sheet.show()
    }

    companion object {
        private const val GROUP = "problems"
        private const val TYPE_DELAY = 700L
        private const val START_DELAY = 400L
        private const val LIMIT = 10_000L
        private const val MAX_FIXES = 50

        fun color(error: Boolean) = if (error) 0xFFFF6B6B.toInt() else 0xFFF2B84B.toInt()

        /** Wiersz problemu z kropką w kolorze ważności. */
        fun row(c: android.content.Context, error: Boolean, message: String, sub: String): View = ListRows.row(c, null, message, sub).view.also { row ->
            (row as LinearLayout).addView(View(c).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color(error)) } }, 0,
                LinearLayout.LayoutParams(Ui.dp(c, 12), Ui.dp(c, 12)).apply { marginStart = Ui.dp(c, 4); marginEnd = Ui.dp(c, 18) })
        }

        /** Najwyższy widok pod edytorem: pasek problemów, a gdy go nie ma – dodatkowe klawisze; nad nim stają komunikaty i podpowiedzi. */
        fun bottom(a: android.app.Activity): View? =
            (a as? CodeActivity)?.problems?.bar?.view?.takeIf { it.isShown && it.height > 0 } ?: a.findViewById(AppUi.id(a, "keyboard", "id"))

        fun jump(a: CodeActivity, offset: Int) {
            val e = a.textEditor
            e.requestFocus()
            e.setSelection(offset.coerceIn(0, e.length()))
        }
    }
}
