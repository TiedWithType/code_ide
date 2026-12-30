package com.code.ide.editor

import android.app.AlertDialog
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.extension.ExtensionCatalogActivity
import com.code.ide.files.FolderResults
import com.code.ide.files.ResultsActivity
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.local.LocalFile
import com.code.ide.tools.CodeEngine
import com.code.ide.tools.Tools
import com.code.ide.ui.AppUi
import com.code.ide.ui.BottomSheet
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import org.json.JSONObject
import java.io.File

/** Nazwa pod kursorem w JavaScripcie i TypeScripcie: opis, definicja, użycia i zmiana w projekcie; odpowiada [CodeEngine]. */
object CodeNav {
    private const val GROUP = "nav"
    /** Ostatnie polecenie; odpowiedzi na wcześniejsze przepadają. */
    private var turn = 0

    /** Miejsce w pliku; wiersz i kolumna od zera. */
    private class Place(val file: FSFile, val line: Int, val column: Int, val length: Int)

    fun suits(a: CodeActivity, d: Document?) = d != null && d.isLocal() && d.getPath() != null && Tools.language(d, a) in Tools.SCRIPTS

    private fun say(a: CodeActivity, id: String, vararg args: Any) = Notice.show(a, AppUi.text(a, id, *args), group = GROUP)

    private fun spot(a: CodeActivity): CodeEngine.Place? {
        val d = a.compatDocument() as? Document
        if (d == null || !suits(a, d)) { say(a, "nav_unsupported"); return null }
        val tool = Tools.all(a).firstOrNull { it.tool.program != null }
        if (tool == null || !CodeEngine.has(tool)) {
            Notice.show(a, AppUi.text(a, if (tool == null) "nav_no_tool" else "nav_old_tool"), action = AppUi.text(a, "extensions_title"), group = GROUP) { ExtensionCatalogActivity.open(a, id = tool?.extension?.id) }
            return null
        }
        if (!tool.runs) { Notice.show(a, AppUi.text(a, "format_off", tool.name), action = AppUi.text(a, "extensions_tools"), group = GROUP) { FormatAction.openTools(a) }; return null }
        if (a.textEditor.length() > Tools.MAX_TEXT) { say(a, "tool_too_large", tool.name, Tools.MAX_TEXT / 1024); return null }
        val file = d.getFile() ?: return null; val fs = file.fileSystem ?: return null
        return CodeEngine.Place(d, tool, fs, CodeEngine.root(fs, file)?.getPath() ?: return null, d.getPath() ?: return null)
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

    /** Pyta silnik o nazwę [word]; [done] tylko z odpowiedzią dla tego samego tekstu. */
    private fun ask(a: CodeActivity, s: CodeEngine.Place, command: String, text: String, at: Int, done: (JSONObject) -> Unit) {
        val version = s.doc.textVersion(); val id = ++turn
        say(a, "symbols_working")
        CodeEngine.ask(a, s, command, text, at) { o, error ->
            if (id != turn || a.isFinishing || a.isDestroyed || a.compatDocument() !== s.doc || s.doc.textVersion() != version) return@ask
            if (o != null) done(o) else if (error != "cancelled") Notice.show(a, FormatAction.failure(a, s.tool.name, error), group = GROUP)
        }
    }

    fun definition(a: CodeActivity) {
        val s = spot(a) ?: return; val word = name(a) ?: return
        val editor = a.textEditor
        val text = editor.text.toString()
        // kolumna i wiersz, a nie pozycja: plik na dysku może mieć inne końce linii
        val line = editor.lineIndex().let { l -> (0 until l.count()).last { l.start(it) <= word.first } }
        val here = Place(s.doc.getFile()!!, line, word.first - editor.lineIndex().start(line), word.last + 1 - word.first)
        ask(a, s, "definition", text, word.first) { o ->
            val found = o.getJSONArray("found")
            val all = (0 until found.length()).map { found.getJSONObject(it) }.map { f ->
                val file = f.getString("file").let { if (it.startsWith("/")) File(it) else File(s.root, it) }
                Place(LocalFile(file), f.getInt("line"), f.getInt("column"), f.getInt("length"))
            }
            val away = all.filter { it.file.getPath() != s.path || it.line != here.line || it.column != here.column }
            when {
                all.isEmpty() -> say(a, if (o.optBoolean("builtin")) "nav_builtin" else "nav_none", text.substring(word))
                away.isEmpty() -> say(a, "nav_here")
                away.size == 1 -> go(a, s.fs!!, away[0], here)
                else -> AppUi.show(AlertDialog.Builder(a).setTitle(AppUi.text(a, "nav_definition")).setNegativeButton(AppUi.text(a, "generic_cancel"), null)
                    .setItems(away.map { title(s, it) }.toTypedArray()) { _, i -> go(a, s.fs!!, away[i], here) })
            }
        }
    }

    private fun title(s: CodeEngine.Place, p: Place) = p.file.getPath().removePrefix(s.root + "/") + ":" + (p.line + 1)

    private fun go(a: CodeActivity, fs: FileSystem, to: Place, back: Place?): Unit = FileActions.open(a, fs, to.file) {
        EditCommands.select(a, to.line, to.column, to.length)
        if (back != null) Notice.show(a, to.file.getName() + ":" + (to.line + 1), action = AppUi.text(a, "nav_back"), group = GROUP) { go(a, fs, back, null) }
    }

    /** Typ i opis nazwy pod kursorem. */
    fun info(a: CodeActivity) {
        val s = spot(a) ?: return; val word = name(a) ?: return
        val text = a.textEditor.text.toString()
        ask(a, s, "info", text, word.first) { o ->
            val type = o.optString("type")
            if (type.isEmpty()) return@ask say(a, "nav_no_info", text.substring(word))
            Notice.drop(GROUP)
            val sheet = BottomSheet(a)
            val primary = Ui.appColor(a, "text_primary", Ui.primary(a))
            val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
            fun part(value: String, size: Float, color: Int) = Ui.text(a, value, size, false, color).also {
                it.setTextIsSelectable(true)
                box.addView(it, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = Ui.dp(a, 12) })
            }
            val head = part(type, 15f, primary)
            for ((key, color) in listOf("note" to primary, "tags" to sheet.secondary)) o.optString(key).takeIf { it.isNotEmpty() }?.let { part(it, 14f, color) }
            val scroll = ScrollView(a).apply { setPadding(Ui.dp(a, 24), 0, Ui.dp(a, 24), 0); addView(box) }
            // długi opis: najwyżej połowa ekranu
            box.measure(View.MeasureSpec.makeMeasureSpec(a.resources.displayMetrics.widthPixels - Ui.dp(a, 48), View.MeasureSpec.EXACTLY), 0)
            sheet.content.addView(scroll, LinearLayout.LayoutParams(-1, minOf(box.measuredHeight, a.resources.displayMetrics.heightPixels / 2)))
            fun button(label: String, click: () -> Unit) = sheet.content.addView(Ui.button(a, AppUi.text(a, label)) { sheet.dismiss(); click() }.also { AppUi.styleButton(it, AppUi.BTN_TONAL) },
                LinearLayout.LayoutParams(-1, -2).apply { setMargins(Ui.dp(a, 24), Ui.dp(a, 4), Ui.dp(a, 24), Ui.dp(a, 4)) })
            button("nav_uses") { uses(a) }
            button("nav_definition") { definition(a) }
            sheet.show()
            head.typeface = a.textEditor.typeface
        }
    }

    /** Miejsca, w których projekt używa nazwy pod kursorem; także w niezapisanych kartach. */
    fun uses(a: CodeActivity) {
        val s = spot(a) ?: return; val word = name(a) ?: return
        val text = a.textEditor.text.toString()
        ResultsActivity.rename(a, s, FolderResults.Rename(s.path, text, word.first, text.substring(word), null, CodeEngine.unsaved(a, s.doc)))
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
            val unsaved = a.openDocuments.filter { it is Document && it !== s.doc && it.changed() && suits(a, it) }
            if (unsaved.isNotEmpty()) return@input say(a, "rename_unsaved", unsaved.joinToString { (it as Document).getName().orEmpty() })
            fun show() {   // „Formatuj przy zapisie” mogło przesunąć nazwę, kursor przesuwa się razem z nią
                val text = a.textEditor.text.toString()
                val now = word(text, a.textEditor.selectionStart.coerceAtLeast(0))?.takeIf { text.substring(it) == old } ?: return say(a, "rename_changed")
                ResultsActivity.rename(a, s, FolderResults.Rename(s.path, text, now.first, old, new))
            }
            if (s.doc.changed()) FileActions.save(a) { show() } else show()
        }
    }
}
