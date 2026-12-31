package com.code.ide.editor

import android.app.AlertDialog
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.extension.ExtensionCatalogActivity
import com.code.ide.text.Minified
import com.code.ide.tools.BunTool
import com.code.ide.tools.Formatted
import com.code.ide.tools.ToolHost
import com.code.ide.tools.ToolViews
import com.code.ide.tools.ToolsEngine
import com.code.ide.ui.AppUi
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import com.code.ide.util.Prefs
import java.io.File
import org.json.JSONObject

/** „Formatuj”: plik albo zaznaczenie przez narzędzie z rozszerzenia; bez narzędzia JSON formatuje aplikacja ([JsonFormatAction]). */
object FormatAction {
    private const val GROUP = "format"
    private const val LIMIT = 15_000L
    /** Przy zapisie krócej: użytkownik czeka na plik. */
    private const val SAVE_LIMIT = 8_000L
    private const val PROGRESS_AFTER = 300L

    private fun document(a: CodeActivity) = a.compatDocument()

    /** Gdy pasuje kilka, najpierw skrypt, potem program (Bun). */
    private fun tool(a: CodeActivity, d: Document) = ToolsEngine.formatters(a, ToolsEngine.language(d, a)).filter { it.runs }.minByOrNull { if (it.tool.program == null) 0 else 1 }

    private fun json(a: CodeActivity, d: Document) = ToolsEngine.language(d, a) == "json"

    /** Czy przycisk ma co zrobić. */
    fun suits(a: CodeActivity, d: Document) = ToolsEngine.suits(a, d) { it.format } || d.textLength() > 0 && json(a, d)

    fun show(a: CodeActivity) {
        if (a.isFinishing) return
        val d = document(a) ?: return
        if (!suits(a, d)) return
        val editor = a.textEditor
        fun t(key: String, vararg args: Any?) = AppUi.text(a, key, *args)
        val tool = tool(a, d) ?: return when {
            json(a, d) -> JsonFormatAction.show(a)
            else -> ToolsEngine.formatters(a, ToolsEngine.language(d, a)).firstOrNull()?.let { off ->
                Notice.show(a, t("format_off", off.name), action = t("extensions_tools"), group = GROUP) { openTools(a) }
            } ?: Notice.show(a, t("format_none"), action = t("extensions_title"), group = GROUP) { ExtensionCatalogActivity.open(a) }
        }
        if (!LineActions.writable(editor) || d.isLocked()) return Notice.show(a, t("format_json_read_only"), group = GROUP)
        if (editor.length() > tool.formatLimit) return Notice.show(a, tooLarge(a, tool), group = GROUP)

        var job: ToolHost.Job? = null
        val dialog = AlertDialog.Builder(a).setTitle(t("format_title"))
            .setView(LinearLayout(a).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(Ui.dp(a, 24), Ui.dp(a, 20), Ui.dp(a, 24), Ui.dp(a, 20))
                addView(ProgressBar(a), LinearLayout.LayoutParams(Ui.dp(a, 32), Ui.dp(a, 32)))
                addView(Ui.text(a, tool.name, 14f, false, Ui.secondary(a)), LinearLayout.LayoutParams(-2, -2).apply { marginStart = Ui.dp(a, 16) })
                AppUi.applyFont(this)
            })
            .setNegativeButton(t("generic_cancel")) { d, _ -> d.cancel() }.setOnCancelListener { job?.cancel() }
        var shown: AlertDialog? = null
        val progress = Runnable { if (!a.isFinishing) { shown = Dialogs.show(dialog); shown?.setCanceledOnTouchOutside(false) } }
        Ui.main.postDelayed(progress, PROGRESS_AFTER)
        job = run(a, d, tool, editor.selectionStart, editor.selectionEnd, LIMIT) { result, error ->
            Ui.main.removeCallbacks(progress)
            if (shown?.isShowing == true && !a.isDestroyed) shown?.dismiss()
            when {
                a.isFinishing || error == "cancelled" -> {}
                error == "changed" -> Notice.show(a, t("format_changed"), group = GROUP)
                result == null -> Notice.show(a, failure(a, tool.name, error), group = GROUP)
                result.text == null && result.start >= 0 && result.code == "syntax" ->
                    Notice.show(a, result.message, t("format_syntax", editor.index.lineForOffset(result.start) + 1), t("base_syntax_show"), group = GROUP) {
                        if (document(a) === d) EditorProblems.jump(a, result.start)
                    }
                result.text == null -> Notice.show(a, message(a, tool, result), t("format_failed"), group = GROUP)
                !result.changed -> Notice.show(a, t("format_same"), group = GROUP)
            }
        }
    }

    private fun tooLarge(a: CodeActivity, tool: ToolsEngine.Tool) = AppUi.text(a, "tool_too_large", tool.name, tool.formatLimit / 1024)

    private fun message(a: CodeActivity, tool: ToolsEngine.Tool, r: Formatted): String = when (r.code) {
        "config" -> AppUi.text(a, "format_config", tool.tool.projectFile.orEmpty()) + (if (r.message.isEmpty()) "" else "\n" + r.message)
        "selection" -> AppUi.text(a, "format_selection")
        else -> r.message.ifEmpty { AppUi.text(a, "tool_failed", tool.name) }
    }

    /** Powód, dla którego narzędzie nie dało wyniku ([ToolHost.Answer.error]). */
    fun failure(a: CodeActivity, tool: String, error: String): String = when (error) {
        "timeout" -> AppUi.text(a, "tool_timeout", tool)
        BunTool.OLD -> AppUi.text(a, "nav_old_tool")
        "webview" -> AppUi.text(a, "tool_webview", tool, ToolHost.MIN_WEBVIEW)
        else -> AppUi.text(a, "tool_failed", tool)
    }

    /** Strona „Narzędzia” ustawień. */
    fun openTools(a: CodeActivity) = ToolViews.settings(a)

    /** „Formatuj przy zapisie”: true – [then] wywoła się po formatowaniu (także nieudanym); błąd nigdy nie wstrzymuje zapisu. */
    fun onSave(a: CodeActivity, d: Document, name: String, path: String?, then: () -> Unit): Boolean {
        if (!Prefs.of(a).getBoolean(ToolsEngine.ON_SAVE, false) || document(a) !== d || d.isLocked() || !LineActions.writable(a.textEditor)) return false
        val tool = tool(a, d) ?: return false
        if (a.textEditor.length() > tool.formatLimit) return false
        run(a, d, tool, 0, 0, SAVE_LIMIT, name, path) { result, error ->
            // błąd składni widać w edytorze; reszty bez komunikatu nie dałoby się zauważyć
            if (error == "timeout" || error == "webview" || error == "script") Notice.show(a, failure(a, tool.name, error), group = GROUP)
            else if (result != null && result.code == "config") Notice.show(a, message(a, tool, result), group = GROUP)
            then()
        }
        return true
    }

    /** Poprawki reguł z programu [tool] ([BunTool.FIX]) wstawione jak wynik formatowania. */
    fun fix(a: CodeActivity, d: Document, tool: ToolsEngine.Tool, limit: Long, done: (Formatted?, String) -> Unit) {
        if (!LineActions.writable(a.textEditor) || d.isLocked()) return Notice.show(a, AppUi.text(a, "format_json_read_only"), group = GROUP)
        run(a, d, tool, 0, 0, limit, method = BunTool.FIX, done = done)
    }

    /** Formatuje i wstawia wynik jednym krokiem cofania; tekst zmieniony w trakcie zostaje bez zmian (błąd changed). */
    private fun run(a: CodeActivity, d: Document, tool: ToolsEngine.Tool, from: Int, to: Int, limit: Long, name: String = d.getName().orEmpty(),
                    path: String? = if (d.isLocal()) d.getPath() else null, method: String = "format", done: (Formatted?, String) -> Unit): ToolHost.Job {
        val editor = a.textEditor
        val version = d.textVersion()
        val text = editor.text.toString()
        val start = minOf(from, to).coerceAtLeast(0); val end = maxOf(from, to).coerceAtLeast(0)
        val language = ToolsEngine.language(d, a)
        val unit = a.tabCharacter; val tab = editor.tabSize
        return ToolHost.run(a, tool, method, language, limit, { ToolsEngine.request(tool, text, language, name, path, unit, tab, start, end) }) { r ->
            val result = (r.value as? JSONObject)?.let { Formatted.parse(it, text.length) }
            if (result == null) return@run done(null, r.error.ifEmpty { "script" })
            val new = result.text ?: return@run done(result, "")
            val inserted = insert(a, d, version, text, new) ?: return@run done(null, "changed")
            result.changed = inserted
            done(result, "")
        }
    }

    /** Wstawia [new] zamiast [text] jednym krokiem cofania; false – bez różnicy, null – karta albo tekst już inne niż w [version]. */
    private fun insert(a: CodeActivity, d: Document, version: Long, text: String, new: String): Boolean? {
        val editor = a.textEditor
        if (a.isFinishing || document(a) !== d || d.textVersion() != version || !LineActions.writable(editor)) return null
        val (x, y, z) = Formatted.difference(text, new) ?: return false
        val at = editor.selectionStart.coerceIn(0, text.length); val until = editor.selectionEnd.coerceIn(0, text.length)
        val caret = Formatted.caret(text, new, at)
        LineActions.apply(editor, LineComments.Edit(x, y, new.substring(x, z), caret, if (until == at) caret else Formatted.caret(text, new, until)))
        return true
    }

    // --- pliki zminifikowane -------------------------------------------------------------------------------------

    private var suggested = false

    /** Wersje treści powstałe tylko z rozwinięcia: „Uruchom” bierze wtedy plik z dysku, bez zapisywania go. */
    private val expandedVersions = HashSet<Long>()

    fun onlyExpanded(d: Document) = d.textVersion() in expandedVersions

    /**
     * Po otwarciu pliku z dysku: zminifikowany rozwija się formatowaniem. Na dysku zmienia się dopiero przy zapisie. Błąd składni, limit czasu
     * i pisanie w trakcie zostawiają plik bez komunikatu: „Formatuj” powie, co się stało.
     */
    fun expand(a: CodeActivity, d: Document) {
        val size = d.textLength()
        if (size < Minified.LONG || !Prefs.of(a).getBoolean(ToolsEngine.EXPAND, true) || d.isLocked() || !LineActions.writable(a.textEditor)) return
        d.tokenMarker(a)   // wybiera składnię, także przy wyłączonym kolorowaniu
        val language = ToolsEngine.language(d, a)
        if (!Minified.supports(language)) return
        val tool = tool(a, d)
        val inApp = tool == null && language == "json"
        if (tool == null && !inApp && (suggested || ToolsEngine.formatters(a, language).isNotEmpty())) return   // wyłączone przez użytkownika
        val max = tool?.formatLimit ?: EditorKeyFeatures.MAX_JSON_BYTES
        val version = d.textVersion(); val content = d.getTextSequence(); val unit = a.tabCharacter
        Thread({
            val text = content.subSequence(0, minOf(size, max)).toString()
            if (!Minified.looks(text, language)) return@Thread
            val json = if (inApp && size <= max) try { EditorKeyFeatures.formatJson(text, unit) } catch (e: Exception) { return@Thread } else null
            Ui.main.post {
                if (a.isFinishing || document(a) !== d || d.textVersion() != version) return@post
                when {
                    tool == null && !inApp -> {
                        suggested = true
                        Notice.show(a, AppUi.text(a, "minified_tool"), action = AppUi.text(a, "extensions_title"), group = GROUP) { ExtensionCatalogActivity.open(a) }
                    }
                    size > max -> Notice.show(a, if (tool == null) AppUi.text(a, "format_json_too_large") else tooLarge(a, tool), AppUi.text(a, "minified_kept"), group = GROUP)
                    json != null -> if (insert(a, d, version, text, json) == true) expanded(a, d)
                    tool != null -> run(a, d, tool, 0, 0, LIMIT) { r, _ -> if (r?.changed == true) expanded(a, d) }
                }
            }
        }, "minified").start()
    }

    private fun expanded(a: CodeActivity, d: Document) {
        expandedVersions += d.textVersion()
        val file = d.getFile()?.localPath?.let(::File)
        val saved = file?.lastModified()
        Notice.show(a, AppUi.text(a, "minified_expanded"), action = AppUi.text(a, "action_bar_undo"), group = GROUP) {
            if (a.isFinishing || document(a) !== d) return@show
            while (d.canUndo()) EditorChanges.undo(a)   // historia zaczyna się od wczytania pliku; późniejsze zmiany wracają przez „Ponów”
            if (file?.lastModified() == saved) d.setChanged(false)
            a.textEditor.setSelection(0)
            EditorDocs.undoRedo(a)
            EditorDocs.save(a)
            EditorToolbar.tabs(a)
        }
    }
}
