package com.code.ide.textops

import android.app.Activity
import android.content.Context
import com.code.ide.syntax.CompiledXml
import com.code.ide.syntax.ModeProvider
import com.code.ide.syntax.ModePack
import android.widget.EditText
import android.widget.Toast
import java.io.File
import java.io.InputStream
import java.util.Locale
import com.code.ide.ui.AppUi

/**
 * Zakomentuj/odkomentuj zaznaczone linie (Ctrl+/ i menu Edycja). Znaki komentarza z trybu składni
 * (PROPERTY lineComment / commentStart / commentEnd w assets/syntax/modes): właściwości trybu nadpisane
 * właściwościami głównego zestawu reguł. W trybach znaczników (komentarz `<!--`) wnętrze `<script>`, `<style>`
 * i `<?php … ?>` dostaje komentarze JS, CSS albo z właściwości trybu.
 */
object LineComments {
    data class Tokens(val line: String?, val start: String?, val end: String?) {
        val usable: Boolean get() = line != null || (start != null && end != null)
    }

    data class Edit(val start: Int, val end: Int, val text: String, val selStart: Int, val selEnd: Int)

    private val SCRIPT = Tokens("//", "/*", "*/")
    private val STYLE = Tokens(null, "/*", "*/")

    // ---------------------------------------------------------------- zmiana tekstu

    /** Zmiana dla zaznaczenia [selStart, selEnd) albo null, gdy brak znaków komentarza. */
    @JvmStatic
    fun toggle(text: CharSequence, selStart: Int, selEnd: Int, t: Tokens): Edit? {
        val lo = minOf(selStart, selEnd).coerceIn(0, text.length)
        var hi = maxOf(selStart, selEnd).coerceIn(0, text.length)
        // zaznaczenie kończące się na początku linii nie obejmuje tej linii
        if (hi > lo && text[hi - 1] == '\n') hi--
        val from = lineStart(text, lo)
        val to = lineEnd(text, hi)
        val block = text.subSequence(from, to).toString()
        val caret = if (selStart == selEnd) selStart - from else -1
        val r = (if (t.line != null) lineToggle(block, t.line, caret) else if (t.start != null && t.end != null) blockToggle(block, t.start, t.end, caret) else null)
            ?: return null
        val (out, newCaret) = r
        return if (newCaret >= 0) Edit(from, to, out, from + newCaret, from + newCaret)
        else Edit(from, to, out, from, from + out.length)
    }

    private fun lineToggle(block: String, token: String, caret: Int): Pair<String, Int>? {
        val lines = block.split('\n')
        val filled = lines.filter { it.isNotBlank() }
        if (filled.isEmpty()) return null
        val commented = filled.all { it.trimStart().startsWith(token) }
        val out = StringBuilder()
        var pos = 0
        var newCaret = caret
        if (commented) {
            for ((i, l) in lines.withIndex()) {
                if (i > 0) out.append('\n')
                val ind = indent(l)
                if (l.isBlank()) { out.append(l); pos += l.length + 1; continue }
                var cut = token.length
                if (l.startsWith(" ", ind + cut)) cut++
                out.append(l, 0, ind).append(l, ind + cut, l.length)
                if (caret >= 0 && caret > pos + ind && caret <= pos + l.length) newCaret = caret - minOf(cut, caret - pos - ind)
                pos += l.length + 1
            }
        } else {
            val col = filled.minOf { indent(it) }
            val add = "$token "
            for ((i, l) in lines.withIndex()) {
                if (i > 0) out.append('\n')
                if (l.isBlank()) { out.append(l); pos += l.length + 1; continue }
                out.append(l, 0, col).append(add).append(l, col, l.length)
                if (caret >= 0 && caret >= pos + col && caret <= pos + l.length) newCaret = caret + add.length
                pos += l.length + 1
            }
        }
        return out.toString() to newCaret
    }

    private fun blockToggle(block: String, open: String, close: String, caret: Int): Pair<String, Int>? {
        if (block.isBlank()) return null
        val ind = indent(block)
        val body = block.trimEnd()
        val tail = block.substring(body.length)
        val inner = body.substring(ind)
        if (inner.startsWith(open) && inner.endsWith(close) && inner.length >= open.length + close.length) {
            var s = inner.substring(open.length, inner.length - close.length)
            val cutHead = if (s.startsWith(" ")) open.length + 1 else open.length
            if (s.startsWith(" ")) s = s.substring(1)
            if (s.endsWith(" ")) s = s.substring(0, s.length - 1)
            val out = block.substring(0, ind) + s + tail
            val c = if (caret < 0) -1 else (caret - cutHead).coerceIn(ind, ind + s.length)
            return out to c
        }
        val out = block.substring(0, ind) + open + " " + inner + " " + close + tail
        val c = if (caret < 0) -1 else if (caret < ind) caret else minOf(caret + open.length + 1, ind + open.length + 1 + inner.length)
        return out to c
    }

    private fun indent(l: String): Int { var i = 0; while (i < l.length && (l[i] == ' ' || l[i] == '\t')) i++; return i }
    private fun lineStart(t: CharSequence, at: Int): Int { var i = at; while (i > 0 && t[i - 1] != '\n') i--; return i }
    private fun lineEnd(t: CharSequence, at: Int): Int { var i = at; while (i < t.length && t[i] != '\n') i++; return i }

    // ---------------------------------------------------------------- znaki komentarza z trybu

    private val PROP = Regex("""<PROPERTY\s+NAME="(\w+)"\s+VALUE="([^"]*)"\s*/>""")

    private val XML_COMMENT = Regex("""<!--[\s\S]*?-->""")

    /** Właściwości trybu (przed pierwszym RULES) i głównego zestawu reguł (RULES bez SET). */
    internal fun parseMode(source: String): Pair<Tokens, Tokens> {
        val xml = source.replace(XML_COMMENT, "")   // tryby z pluginów to zwykły XML – właściwość bywa zakomentowana
        val firstRules = xml.indexOf("<RULES").let { if (it < 0) xml.length else it }
        val mode = tokens(props(xml.substring(0, firstRules)))
        var main = mode
        Regex("""<RULES\b([^>]*)>""").findAll(xml).firstOrNull { !it.groupValues[1].contains("SET=") }?.let { m ->
            val after = m.range.last + 1
            val p = xml.indexOf("<PROPS>", after)
            val next = xml.indexOf('<', after).let { if (it < 0) xml.length else it }
            if (p == next) {
                val end = xml.indexOf("</PROPS>", p)
                if (end > p) main = merge(mode, props(xml.substring(p, end)))
            }
        }
        return mode to main
    }

    private fun props(s: String): Map<String, String> =
        PROP.findAll(s).associate { it.groupValues[1] to unescape(it.groupValues[2]) }

    private fun Map<String, String>.tok(k: String) = this[k]?.takeIf { it.isNotBlank() }

    private fun tokens(m: Map<String, String>): Tokens = Tokens(m.tok("lineComment"), m.tok("commentStart"), m.tok("commentEnd"))

    private fun merge(base: Tokens, over: Map<String, String>): Tokens = Tokens(
        if ("lineComment" in over) over.tok("lineComment") else base.line,
        if ("commentStart" in over) over.tok("commentStart") else base.start,
        if ("commentEnd" in over) over.tok("commentEnd") else base.end)

    private fun unescape(v: String) = v.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&apos;", "'").replace("&amp;", "&")

    /** Znaki komentarza w miejscu [at] dla trybu o właściwościach [mode]/[main]. */
    @JvmStatic
    fun at(text: CharSequence, at: Int, mode: Tokens, main: Tokens): Tokens {
        if (main.start != "<!--") return main
        // cały tekst przed kursorem (blok zaczęty dowolnie daleko wyżej), czytany oknem od kursora wstecz (AUD-E: bez toString)
        val r = com.code.ide.compat.Chars.Reader(text)
        fun last(s: String) = r.lastIndexOf(s, at, ignoreCase = true)
        if (last("<?") > last("?>") && mode != main && mode.usable) return mode
        if (last("<script") > last("</script")) return SCRIPT
        if (last("<style") > last("</style")) return STYLE
        return main
    }

    // ---------------------------------------------------------------- edytor

    private val cache = HashMap<String, Pair<Tokens, Tokens>?>()

    /** Plik trybu z [ModeProvider]: wbudowany z modes.bin (pamiętany), z pluginu lub zaimportowany – z dysku, za każdym razem (można go podmienić). */
    internal fun modeTokens(syntax: String, asset: (String) -> InputStream): Pair<Tokens, Tokens>? {
        val file = ModeProvider.instance.getMode(syntax.lowercase(Locale.ROOT))?.getProperty("file") as? String ?: return null
        return try {
            if (file.startsWith("/")) parseMode(File(file).readText())
            else synchronized(cache) { cache.getOrPut(file) { parseMode(CompiledXml.assetText(asset(file))) } }
        } catch (e: Exception) {
            null
        }
    }

    @JvmStatic
    fun toggle(activity: Activity, editor: EditText?, syntax: String?) {
        if (editor == null || !LineActions.writable(editor)) return
        val text = editor.text
        val s = editor.selectionStart
        val e = editor.selectionEnd
        if (s < 0 || e < 0) return
        val pair = syntax?.let { modeTokens(it) { f -> ModePack.open(activity.assets, f) } }
        val t = pair?.let { at(text, minOf(s, e), it.first, it.second) }
        val edit = if (t != null && t.usable) toggle(text, s, e, t) else null
        if (edit == null) {
            if (t == null || !t.usable) Toast.makeText(activity, AppUi.text(activity, "comment_unsupported"), Toast.LENGTH_SHORT).show()
            return
        }
        editor.beginBatchEdit()
        try {
            text.replace(edit.start, edit.end, edit.text)
            editor.setSelection(edit.selStart.coerceIn(0, text.length), edit.selEnd.coerceIn(0, text.length))
        } finally {
            editor.endBatchEdit()
        }
    }

    /** Czy [id] to pozycja menu o nazwie zasobu [name] (id nowych pozycji nadaje aapt przy budowaniu). */
    @JvmStatic
    fun isMenu(context: Context, name: String, id: Int): Boolean = id != 0 && id == AppUi.id(context, name, "id")
}
