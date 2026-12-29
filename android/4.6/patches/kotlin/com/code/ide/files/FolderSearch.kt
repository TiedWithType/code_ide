package com.code.ide.files

import java.io.InputStream
import java.util.regex.Pattern

/** Trafienie albo problem w wierszu pliku; [line] i [column] od zera, więc końce linii (CRLF) nie zmieniają miejsca. */
class ResultRow(val line: Int, val column: Int, val length: Int, val text: String, /** Początek trafienia w [text]; -1 = nie wyróżniać. */ val at: Int = -1,
                /** null = trafienie szukania. */ val error: Boolean? = null, val rule: String? = null)

/** Szukanie tekstu w pliku, wiersz po wierszu (rdzeń bez Androida). */
object FolderSearch {
    const val MAX_ROWS = 1000
    private const val MAX_FILE = 1 shl 20
    private const val BEFORE = 40
    private const val SHOWN = 200

    /** Tekst pliku albo null, gdy to nie tekst albo jest za duży. */
    fun text(name: String, open: () -> InputStream): String? {
        if (FileKinds.byName(name) == FileKinds.Kind.BINARY) return null
        val bytes = open().use { it.readNBytes(MAX_FILE + 1) }
        if (bytes.size > MAX_FILE) return null
        val head = minOf(bytes.size, 4096)
        if (if (FileKinds.byName(name) == FileKinds.Kind.TEXT) (0 until head).any { bytes[it].toInt() == 0 } else FileKinds.sniff(bytes, head) == FileKinds.Kind.BINARY) return null
        return String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
    }

    /** Wzorzec, który długo się cofa, da się przerwać: dopasowanie czyta tekst przez [get]. */
    private class Stoppable(private val s: CharSequence, private val stop: () -> Boolean) : CharSequence {
        override val length get() = s.length
        override fun get(index: Int): Char { if (stop()) throw InterruptedException(); return s[index] }
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = Stoppable(s.subSequence(startIndex, endIndex), stop)
        override fun toString() = s.toString()
    }

    /** Najwyżej [max] trafień; puste są pomijane. Przerwane przez [stop] – [InterruptedException]. */
    fun find(text: CharSequence, pattern: Pattern, max: Int, stop: () -> Boolean = { false }): List<ResultRow> {
        val out = ArrayList<ResultRow>()
        val m = pattern.matcher("")
        var from = 0; var line = 0
        while (from <= text.length && out.size < max) {
            var end = from
            while (end < text.length && text[end] != '\n' && text[end] != '\r') end++
            m.reset(Stoppable(text.subSequence(from, end), stop))
            while (out.size < max && m.find()) if (m.end() > m.start()) out.add(row(text.subSequence(from, end), line, m.start(), m.end()))
            from = if (end + 1 < text.length && text[end] == '\r' && text[end + 1] == '\n') end + 2 else end + 1
            line++
        }
        return out
    }

    /** Fragment wiersza wokół trafienia, bez wcięcia. */
    private fun row(s: CharSequence, line: Int, start: Int, end: Int): ResultRow {
        val indent = s.indexOfFirst { !it.isWhitespace() }.coerceIn(0, start)
        var from = if (start - indent > BEFORE) start - BEFORE else indent
        if (from > 0 && s[from].isLowSurrogate()) from--
        val cut = from > indent
        val shown = s.subSequence(from, minOf(s.length, from + SHOWN)).toString().replace('\t', ' ')
        return ResultRow(line, start, end - start, if (cut) "…$shown" else shown, start - from + if (cut) 1 else 0)
    }
}
