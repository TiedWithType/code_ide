package com.code.ide.editor

import android.app.AlertDialog
import android.content.Intent
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.extension.ExtensionCatalogActivity
import com.code.ide.settings.Preferences
import com.code.ide.textops.LineActions
import com.code.ide.textops.LineComments
import com.code.ide.tools.Formatted
import com.code.ide.tools.ToolHost
import com.code.ide.tools.Tools
import com.code.ide.ui.AppUi
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import com.code.ide.util.Prefs
import org.json.JSONObject

/** „Formatuj”: plik albo zaznaczenie przez narzędzie z rozszerzenia; bez narzędzia JSON formatuje aplikacja ([JsonFormatAction]). */
object FormatAction {
    private const val GROUP = "format"
    private const val LIMIT = 15_000L
    /** Przy zapisie krócej: użytkownik czeka na plik. */
    private const val SAVE_LIMIT = 8_000L
    private const val PROGRESS_AFTER = 300L

    private fun document(a: CodeActivity) = a.compatDocument()

    /** Gdy pasuje kilka, najpierw skrypt (Prettier), potem program (Bun). */
    private fun tool(a: CodeActivity, d: Document) = Tools.formatters(a, Tools.language(d, a)).filter { it.runs }.minByOrNull { if (it.tool.program == null) 0 else 1 }

    /** Czym sformatuje „Formatuj”: nazwa narzędzia albo null. */
    fun by(a: CodeActivity): String? = document(a)?.let { d -> tool(a, d)?.name ?: if (json(a, d)) "JSON" else null }

    private fun json(a: CodeActivity, d: Document) = Tools.language(d, a) == "json"

    fun show(a: CodeActivity) {
        if (a.isFinishing) return
        val d = document(a) ?: return
        val editor = a.textEditor
        fun t(key: String, vararg args: Any?) = AppUi.text(a, key, *args)
        val tool = tool(a, d) ?: return when {
            json(a, d) -> JsonFormatAction.show(a)
            else -> Tools.formatters(a, Tools.language(d, a)).firstOrNull()?.let { off ->
                Notice.show(a, t("format_off", off.name), action = t("extensions_tools"), group = GROUP) { openTools(a) }
            } ?: Notice.show(a, t("format_none"), action = t("extensions_title"), group = GROUP) { ExtensionCatalogActivity.open(a) }
        }
        if (!LineActions.writable(editor) || d.isLocked()) return Notice.show(a, t("format_json_read_only"), group = GROUP)
        if (editor.length() > Tools.MAX_TEXT) return Notice.show(a, t("tool_too_large", tool.name, Tools.MAX_TEXT / 1024), group = GROUP)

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
        val progress = Runnable { if (!a.isFinishing) { shown = AppUi.show(dialog); shown?.setCanceledOnTouchOutside(false) } }
        Ui.main.postDelayed(progress, PROGRESS_AFTER)
        job = run(a, d, tool, editor.selectionStart, editor.selectionEnd, LIMIT) { result, error ->
            Ui.main.removeCallbacks(progress)
            if (shown?.isShowing == true && !a.isDestroyed) shown?.dismiss()
            when {
                a.isFinishing || error == "cancelled" -> {}
                error == "changed" -> Notice.show(a, t("format_changed"), group = GROUP)
                result == null -> Notice.show(a, failure(a, tool.name, error), group = GROUP)
                result.text == null && result.start >= 0 && result.code == "syntax" ->
                    Notice.show(a, result.message, t("format_syntax", editor.lineIndex().lineForOffset(result.start) + 1), t("base_syntax_show"), group = GROUP) {
                        if (document(a) === d) EditorProblems.jump(a, result.start)
                    }
                result.text == null -> Notice.show(a, message(a, tool, result), t("format_failed"), group = GROUP)
                !result.changed -> Notice.show(a, t("format_same"), group = GROUP)
            }
        }
    }

    private fun message(a: CodeActivity, tool: Tools.Tool, r: Formatted): String = when (r.code) {
        "config" -> AppUi.text(a, "format_config", tool.tool.projectFile.orEmpty()) + (if (r.message.isEmpty()) "" else "\n" + r.message)
        "selection" -> AppUi.text(a, "format_selection")
        else -> r.message.ifEmpty { AppUi.text(a, "tool_failed", tool.name) }
    }

    /** Powód, dla którego narzędzie nie dało wyniku ([ToolHost.Answer.error]). */
    fun failure(a: CodeActivity, tool: String, error: String): String = when (error) {
        "timeout" -> AppUi.text(a, "tool_timeout", tool)
        "webview" -> AppUi.text(a, "tool_webview", tool, ToolHost.MIN_WEBVIEW)
        else -> AppUi.text(a, "tool_failed", tool)
    }

    /** Strona „Narzędzia” ustawień. */
    fun openTools(a: CodeActivity) = a.startActivity(Intent(a, Preferences::class.java).putExtra(Preferences.EXTRA_PAGE, Preferences.TOOLS))

    /** „Formatuj przy zapisie”: true – [then] wywoła się po formatowaniu (także nieudanym); błąd nigdy nie wstrzymuje zapisu. */
    fun onSave(a: CodeActivity, d: Document, name: String, path: String?, then: () -> Unit): Boolean {
        if (!Prefs.of(a).getBoolean(Tools.ON_SAVE, false) || document(a) !== d || d.isLocked() || !LineActions.writable(a.textEditor)) return false
        val tool = tool(a, d) ?: return false
        if (a.textEditor.length() > Tools.MAX_TEXT) return false
        run(a, d, tool, 0, 0, SAVE_LIMIT, name, path) { result, error ->
            // błąd składni widać w edytorze; reszty bez komunikatu nie dałoby się zauważyć
            if (error == "timeout" || error == "webview" || error == "script") Notice.show(a, failure(a, tool.name, error), group = GROUP)
            else if (result != null && result.code == "config") Notice.show(a, message(a, tool, result), group = GROUP)
            then()
        }
        return true
    }

    /** Formatuje i wstawia wynik jednym krokiem cofania; tekst zmieniony w trakcie zostaje bez zmian (błąd changed). */
    private fun run(a: CodeActivity, d: Document, tool: Tools.Tool, from: Int, to: Int, limit: Long, name: String = d.getName().orEmpty(),
                    path: String? = if (d.isLocal()) d.getPath() else null, done: (Formatted?, String) -> Unit): ToolHost.Job {
        val editor = a.textEditor
        val version = d.textVersion()
        val text = editor.text.toString()
        val start = minOf(from, to).coerceAtLeast(0); val end = maxOf(from, to).coerceAtLeast(0)
        val language = Tools.language(d, a)
        val unit = a.tabCharacter; val tab = editor.tabSize
        return ToolHost.run(a, tool, "format", language, limit, { Tools.request(tool, text, language, name, path, unit, tab, start, end) }) { r ->
            val result = (r.value as? JSONObject)?.let { Formatted.parse(it, text.length) }
            if (result == null) return@run done(null, r.error.ifEmpty { "script" })
            val new = result.text ?: return@run done(result, "")
            if (a.isFinishing || document(a) !== d || d.textVersion() != version || !LineActions.writable(editor)) return@run done(null, "changed")
            val (x, y, z) = Formatted.difference(text, new) ?: return@run done(result, "")
            val at = editor.selectionStart.coerceIn(0, text.length); val until = editor.selectionEnd.coerceIn(0, text.length)
            val caret = Formatted.caret(text, new, at)
            LineActions.apply(editor, LineComments.Edit(x, y, new.substring(x, z), caret, if (until == at) caret else Formatted.caret(text, new, until)))
            result.changed = true
            done(result, "")
        }
    }
}
