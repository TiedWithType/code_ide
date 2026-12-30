package com.code.ide.editor

import android.app.AlertDialog
import android.text.InputType
import android.widget.EditText
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.extension.ExtensionCatalogActivity
import com.code.ide.files.FolderResults
import com.code.ide.files.FolderWalk
import com.code.ide.files.ResultsActivity
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FSFolder
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.local.LocalFile
import com.code.ide.tools.BunTool
import com.code.ide.tools.ToolHost
import com.code.ide.tools.Tools
import com.code.ide.ui.AppUi
import com.code.ide.ui.Notice
import org.json.JSONObject
import java.io.File

/** GOTO-DEF: definicja nazwy pod kursorem i zmiana nazwy w projekcie (JavaScript i TypeScript, program z rozszerzenia Bun). */
object CodeNav {
    private const val GROUP = "nav"
    private const val LIMIT = 60_000L
    private var job: ToolHost.Job? = null

    /** Miejsce w pliku; wiersz i kolumna od zera. */
    private class Place(val file: FSFile, val line: Int, val column: Int, val length: Int)
    private class Spot(val d: Document, val tool: Tools.Tool, val fs: FileSystem, val root: FSFolder, val path: String)

    fun suits(a: CodeActivity, d: Document?) = d != null && d.isLocal() && d.getPath() != null && Tools.language(d, a) in Tools.SCRIPTS

    private fun say(a: CodeActivity, id: String, vararg args: Any) = Notice.show(a, AppUi.text(a, id, *args), group = GROUP)

    private fun spot(a: CodeActivity): Spot? {
        val d = a.compatDocument() as? Document
        if (d == null || !suits(a, d)) { say(a, "nav_unsupported"); return null }
        val tool = Tools.all(a).firstOrNull { it.tool.program != null }
        if (tool == null || BunTool.NAV !in tool.tool.scripts) {
            Notice.show(a, AppUi.text(a, if (tool == null) "nav_no_tool" else "nav_old_tool"), action = AppUi.text(a, "extensions_title"), group = GROUP) { ExtensionCatalogActivity.open(a) }
            return null
        }
        if (!tool.runs) { Notice.show(a, AppUi.text(a, "format_off", tool.name), action = AppUi.text(a, "extensions_tools"), group = GROUP) { FormatAction.openTools(a) }; return null }
        if (a.textEditor.length() > Tools.MAX_TEXT) { say(a, "tool_too_large", tool.name, Tools.MAX_TEXT / 1024); return null }
        val file = d.getFile() ?: return null; val fs = file.fileSystem ?: return null
        return Spot(d, tool, fs, FolderWalk.project(fs, file) ?: return null, d.getPath() ?: return null)
    }

    /** Zakres nazwy, na której albo tuż za którą stoi kursor, razem z „#” pola prywatnego. */
    internal fun word(text: CharSequence, cursor: Int): IntRange? {
        fun part(c: Char) = Character.isUnicodeIdentifierPart(c) && c != '\u0000' || c == '$'
        var from = cursor; var to = cursor
        while (from > 0 && part(text[from - 1])) from--
        while (to < text.length && part(text[to])) to++
        if (from == to || text[from].isDigit()) return null
        if (from > 0 && text[from - 1] == '#') from--
        return from until to
    }

    private fun name(a: CodeActivity): IntRange? = word(a.textEditor.text, a.textEditor.selectionStart.coerceAtLeast(0)).also { if (it == null) say(a, "nav_no_name") }

    fun definition(a: CodeActivity) {
        val s = spot(a) ?: return; val word = name(a) ?: return
        val editor = a.textEditor
        val text = editor.text.toString(); val version = s.d.textVersion()
        // kolumna i wiersz, a nie pozycja: plik na dysku może mieć inne końce linii
        val line = editor.lineIndex().let { l -> (0 until l.count()).last { l.start(it) <= word.first } }
        val here = Place(s.d.getFile()!!, line, word.first - editor.lineIndex().start(line), word.last + 1 - word.first)
        val others = JSONObject()
        for (o in a.openDocuments) (o as? Document)?.let { if (it !== s.d && it.changed() && suits(a, it)) others.put(it.getPath()!!, it.getTextSequence().toString()) }
        job?.cancel()
        say(a, "symbols_working")
        job = BunTool.run(a, s.tool, BunTool.DEFINITION, LIMIT, { JSONObject().put("path", s.path).put("root", s.root.getPath()).put("text", text).put("start", word.first).put("files", others) }) { r ->
            if (r.error == "cancelled" || a.isFinishing || a.isDestroyed || a.compatDocument() !== s.d || s.d.textVersion() != version) return@run
            job = null
            val o = r.value as? JSONObject; val found = o?.optJSONArray("found") ?: return@run Notice.show(a, FormatAction.failure(a, s.tool.name, r.error), group = GROUP)
            val all = (0 until found.length()).map { found.getJSONObject(it) }.map { f ->
                val file = f.getString("file").let { if (it.startsWith("/")) File(it) else File(s.root.getPath(), it) }
                Place(LocalFile(file), f.getInt("line"), f.getInt("column"), f.getInt("length"))
            }
            val away = all.filter { it.file.getPath() != s.path || it.line != here.line || it.column != here.column }
            when {
                all.isEmpty() -> say(a, if (o.optBoolean("builtin")) "nav_builtin" else "nav_none", text.substring(word))
                away.isEmpty() -> say(a, "nav_here")
                away.size == 1 -> go(a, s.fs, away[0], here)
                else -> AppUi.show(AlertDialog.Builder(a).setTitle(AppUi.text(a, "nav_definition")).setNegativeButton(AppUi.text(a, "generic_cancel"), null)
                    .setItems(away.map { title(s, it) }.toTypedArray()) { _, i -> go(a, s.fs, away[i], here) })
            }
        }
    }

    private fun title(s: Spot, p: Place) = p.file.getPath().removePrefix(s.root.getPath() + "/") + ":" + (p.line + 1)

    private fun go(a: CodeActivity, fs: FileSystem, to: Place, back: Place?): Unit = FileActions.open(a, fs, to.file) {
        EditCommands.select(a, to.line, to.column, to.length)
        if (back != null) Notice.show(a, to.file.getName() + ":" + (to.line + 1), action = AppUi.text(a, "nav_back"), group = GROUP) { go(a, fs, back, null) }
    }

    fun rename(a: CodeActivity) {
        val s = spot(a) ?: return; val word = name(a) ?: return
        val old = a.textEditor.text.substring(word)
        val field = EditText(a).apply { setText(old); setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD; selectAll() }
        AppUi.input(a, AppUi.text(a, "nav_rename"), field, AppUi.text(a, "replace_show"), AppUi.text(a, "rename_note")) { dialog ->
            val new = field.text.toString().trim()
            if (new.isEmpty() || word(new, new.length) != new.indices) { field.error = AppUi.text(a, "rename_bad", new); return@input }
            dialog.dismiss()
            if (new == old) return@input
            // zmiana zapisuje pliki na dysku, więc najpierw muszą tam być wszystkie własne zmiany
            val unsaved = a.openDocuments.filter { it is Document && it !== s.d && it.changed() && suits(a, it) }
            if (unsaved.isNotEmpty()) return@input say(a, "rename_unsaved", unsaved.joinToString { (it as Document).getName().orEmpty() })
            fun show() {   // „Formatuj przy zapisie” mogło przesunąć nazwę, kursor przesuwa się razem z nią
                val text = a.textEditor.text.toString()
                val now = word(text, a.textEditor.selectionStart.coerceAtLeast(0))?.takeIf { text.substring(it) == old } ?: return say(a, "rename_changed")
                ResultsActivity.rename(a, s.fs, s.root, s.tool, FolderResults.Rename(s.path, text, now.first, old, new))
            }
            if (s.d.changed()) FileActions.save(a) { show() } else show()
        }
    }
}
