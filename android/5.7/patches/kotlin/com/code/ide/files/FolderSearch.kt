package com.code.ide.files

import java.io.InputStream
import java.util.regex.Matcher
import java.util.regex.Pattern

/** Trafienie albo problem w wierszu pliku; [line] i [column] od zera, więc końce linii (CRLF) nie zmieniają miejsca. */
class ResultRow(val line: Int, val column: Int, val length: Int, val text: String, /** Początek trafienia w [text]; -1 = nie wyróżniać. */ val at: Int = -1,
                /** null = trafienie szukania. */ val error: Boolean? = null, val rule: String? = null,
                /** Wiersz wokół trafienia wyrażenia regularnego i miejsce trafienia w nim: podgląd zamiany z grupami. */ val around: String = "", val hit: Int = 0,
                /** Zmiana nazwy: tekst, który tu powstanie. */ val new: String? = null)

/** Szukanie tekstu w pliku, wiersz po wierszu (rdzeń bez Androida). */
object FolderSearch {
    const val MAX_ROWS = 1000
    private const val MAX_FILE = 1 shl 20
    private const val BEFORE = 40
    private const val SHOWN = 200
    private const val AROUND = 1000

    /** Tekst pliku albo null, gdy to nie tekst albo jest za duży. */
    fun text(name: String, open: () -> InputStream): String? {
        if (FileKinds.byName(name) == FileKinds.Kind.BINARY) return null
        val bytes = open().use { it.readNBytes(MAX_FILE + 1) }
        if (bytes.size > MAX_FILE) return null
        val head = minOf(bytes.size, 4096)
        if (if (FileKinds.byName(name) == FileKinds.Kind.TEXT) (0 until head).any { bytes[it].toInt() == 0 } else FileKinds.sniff(bytes, head) == FileKinds.Kind.BINARY) return null
        return String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
    }

    /** Najwyżej [max] trafień; puste są pomijane. Przerwane przez [stop] między wierszami i trafieniami – [InterruptedException]; jednego dopasowania Android nie przerywa. */
    fun find(text: CharSequence, pattern: Pattern, max: Int, stop: () -> Boolean = { false }): List<ResultRow> {
        val out = ArrayList<ResultRow>()
        val m = pattern.matcher(""); val regex = pattern.flags() and Pattern.LITERAL == 0
        lines(text) { line, from, end ->
            if (stop()) throw InterruptedException()
            m.reset(text.subSequence(from, end))
            while (out.size < max && !stop() && m.find()) if (m.end() > m.start()) out.add(row(text.subSequence(from, end), line, m.start(), m.end(), regex))
            out.size < max
        }
        return out
    }

    /** Woła [visit] z numerem, początkiem i końcem (bez znaków końca linii) kolejnych wierszy, aż zwróci false. */
    private inline fun lines(text: CharSequence, visit: (Int, Int, Int) -> Boolean) {
        var from = 0; var line = 0
        while (from <= text.length) {
            var end = from
            while (end < text.length && text[end] != '\n' && text[end] != '\r') end++
            if (!visit(line++, from, end)) return
            from = if (end + 1 < text.length && text[end] == '\r' && text[end + 1] == '\n') end + 2 else end + 1
        }
    }

    /** Tekst po zamianie pierwszych [max] trafień – dokładnie tych, które daje [find]; poza nimi (także końce linii) bez zmian. */
    fun replace(text: String, pattern: Pattern, with: String, max: Int): String {
        val m = pattern.matcher(""); val new = expandable(pattern, with)
        val out = StringBuilder(text.length)
        var kept = 0; var n = 0
        lines(text) { _, from, end ->
            m.reset(text.substring(from, end))
            val part = StringBuffer(); var at = 0
            while (n < max && m.find()) if (m.end() > m.start()) {
                m.appendReplacement(part, new)
                at = m.end(); n++
            }
            if (at > 0) { out.append(text, kept, from).append(part); kept = from + at }
            n < max
        }
        return out.append(text, kept, text.length).toString()
    }

    /** Na co zmieni się trafienie [r]; null = błędny tekst zamiany (np. grupa, której nie ma we wzorcu). */
    fun preview(r: ResultRow, pattern: Pattern, with: String): String? {
        if (pattern.flags() and Pattern.LITERAL != 0) return with
        val m = pattern.matcher(r.around).region(r.hit, r.around.length).useTransparentBounds(true).useAnchoringBounds(false)
        return try {
            if (!m.find() || m.start() != r.hit) null
            else StringBuffer().also { m.appendReplacement(it, with) }.substring(r.hit)
        } catch (e: IllegalArgumentException) { null } catch (e: IndexOutOfBoundsException) { null } catch (e: StackOverflowError) { null }
    }

    /** Miejsce w pliku, w którym jest nazwa długości [length]; [new] – zmiana. */
    class Edit(val line: Int, val column: Int, val length: Int, val new: String? = null)

    /** Wiersze dla [edits]; null, gdy w którymś miejscu nie ma [old] (null = dowolny tekst) (plik zmienił się w międzyczasie). */
    fun edits(text: String, old: String?, edits: List<Edit>): List<ResultRow>? {
        val left = edits.sortedWith(compareBy({ it.line }, { it.column })); val out = ArrayList<ResultRow>()
        lines(text) { line, from, end ->
            while (out.size < left.size && left[out.size].line == line) {
                val e = left[out.size]; val to = e.column + e.length
                if (to > end - from || old != null && !text.startsWith(old, from + e.column) || out.lastOrNull()?.let { it.line == line && it.column + it.length > e.column } == true) return null
                out.add(row(text.subSequence(from, end), line, e.column, to, false, e.new))
            }
            out.size < left.size
        }
        return out.takeIf { it.size == left.size }
    }

    /** Tekst po zmianach z [edits]. */
    fun apply(text: String, rows: List<ResultRow>): String {
        val out = StringBuilder(text.length); var kept = 0; var n = 0
        lines(text) { line, from, _ ->
            while (n < rows.size && rows[n].line == line) rows[n++].let { out.append(text, kept, from + it.column).append(it.new); kept = from + it.column + it.length }
            n < rows.size
        }
        return out.append(text, kept, text.length).toString()
    }

    private fun expandable(p: Pattern, with: String) = if (p.flags() and Pattern.LITERAL != 0) Matcher.quoteReplacement(with) else with

    /** Fragment wiersza wokół trafienia, bez wcięcia. */
    private fun row(s: CharSequence, line: Int, start: Int, end: Int, regex: Boolean, new: String? = null): ResultRow {
        val indent = s.indexOfFirst { !it.isWhitespace() }.coerceIn(0, start)
        var from = if (start - indent > BEFORE) start - BEFORE else indent
        if (from > 0 && s[from].isLowSurrogate()) from--
        val cut = from > indent
        val shown = s.subSequence(from, minOf(s.length, from + SHOWN)).toString().replace('\t', ' ')
        val near = maxOf(0, start - AROUND)
        return ResultRow(line, start, end - start, if (cut) "…$shown" else shown, start - from + if (cut) 1 else 0,
            around = if (regex) s.subSequence(near, minOf(s.length, end + AROUND)).toString() else "", hit = if (regex) start - near else 0, new = new)
    }
}
