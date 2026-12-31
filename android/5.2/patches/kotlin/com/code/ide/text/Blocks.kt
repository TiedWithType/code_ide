package com.code.ide.text

/**
 * Bloki kodu z wcięć, wspólne dla wszystkich składni: linia zaczyna blok, gdy następna niepusta jest wcięta głębiej. Kończy go linia z zamknięciem
 * (nawias, znacznik, `end`) na tym samym wcięciu albo ostatnia głębsza. Po [LineIndex] wystarczają liczby, więc nie ma tu czytania całego tekstu.
 * [markup] = HTML i XML: znacznik na początku linii kończy się tam, gdzie jego para ([Tags]), bez względu na wcięcia.
 */
class Blocks(private val text: CharSequence, private val index: LineIndex, private val markup: Boolean = false) {
    /** Ostatnia linia bloku i czy jest jego zamknięciem. */
    class End(@JvmField val line: Int, @JvmField val closing: Boolean) {
        /** Ile linii ukrywa zwinięcie bloku z początkiem w [from], bez zamknięcia pisanego w nagłówku. */
        fun hides(from: Int) = line - from - if (closing) 1 else 0
    }

    private val tags by lazy { if (markup) Tags.pairs(text, index) else emptyMap() }

    private val ends = HashMap<Int, End?>()

    private fun next(line: Int): Int {
        for (n in line + 1 until minOf(index.count(), line + GAP)) if (index.indent(n) != LineIndex.BLANK) return n
        return -1
    }

    fun starts(line: Int): Boolean {
        if (line !in 0 until index.count()) return false
        val own = index.indent(line)
        if (own != LineIndex.BLANK && line in tags) return true
        return own != LineIndex.BLANK && next(line).let { it > 0 && index.indent(it) > own }
    }

    /** null = linia nie zaczyna bloku. */
    fun end(line: Int): End? = if (ends.containsKey(line)) ends[line] else (if (starts(line)) find(line) else null).also { ends[line] = it }

    /** Blok ukrywa co najmniej [min] linii; długi nie jest czytany do końca. */
    fun tall(line: Int, min: Int): Boolean = starts(line) && (ends[line] ?: find(line, min)).hides(line) >= min

    /** Początki i ostatnie linie wszystkich bloków, które ukrywają co najmniej [min] linii. */
    fun all(min: Int): Pair<IntArray, IntArray> {
        var a = IntArray(64); var b = IntArray(64); var size = 0
        for (n in 0 until index.count()) {
            if (!starts(n)) continue
            val end = find(n); if (end.hides(n) < min) continue
            if (size == a.size) { a = a.copyOf(size * 2); b = b.copyOf(size * 2) }
            a[size] = n; b[size++] = end.line
        }
        return a.copyOf(size) to b.copyOf(size)
    }

    /** [enough]: wystarczy wiedzieć, że blok ukrywa tyle linii. */
    private fun find(line: Int, enough: Int = Int.MAX_VALUE): End {
        tags[line]?.let { return it }
        val own = index.indent(line); val open = last(line) in "{[("
        var last = line; var stop = -1; var n = line + 1
        while (n < index.count()) {
            val d = index.indent(n)
            if (d > own) { last = n; if (stop < 0 && n - line >= enough) break }
            else if (d != LineIndex.BLANK) {
                if (closes(n)) return if (d < own || tags.isNotEmpty() && first(n) == '<') break else if (starts(n)) End(n - 1, false) else End(n, true)
                // otwarty nawias: tekst przy lewej krawędzi (napis wielowierszowy, #if) nie kończy bloku, o ile zamknięcie jest dalej
                if (!open || d == own && first(n) != '#' && last(last) == '}') break
                if (stop < 0) stop = last else if (n - stop > FAR) break
            }
            n++
        }
        return End(if (stop < 0) last else stop, false)
    }

    private fun first(line: Int): Char { var i = index.start(line); while (text[i] == ' ' || text[i] == '\t') i++; return text[i] }
    private fun last(line: Int): Char {
        val from = index.start(line); var i = from + index.length(line) - 1
        while (i > from && text[i].isWhitespace()) i--
        return text[i]
    }

    private fun closes(line: Int): Boolean {
        val c = first(line)
        if (c in "}])") return true
        if (c != '<' && c !in "edf") return false
        val s = line(line, 12)
        return if (c == '<') s.startsWith("</") else s.trimEnd(';', ')', ',') in WORDS
    }

    /** Początek linii z wcięciem, najwyżej [max] znaków. */
    fun raw(line: Int, max: Int) = index.start(line).let { text.subSequence(it, it + minOf(index.length(line), max)).toString() }

    /** Początek linii bez wcięcia i końcowych odstępów, najwyżej [max] znaków. */
    fun line(line: Int, max: Int): String {
        var i = index.start(line); val end = i + index.length(line)
        while (i < end && (text[i] == ' ' || text[i] == '\t')) i++
        return text.subSequence(i, minOf(end, i + max)).toString().trimEnd()
    }

    /** Najbliższy blok z linią [line], którego początek pasuje do [fits]; gdy żaden nie pasuje – najbliższy, który nie jest komentarzem; -1 = poza blokami. */
    fun around(line: Int, fits: (Int) -> Boolean): Int {
        if (line !in 0 until index.count()) return -1
        val at = if (index.indent(line) != LineIndex.BLANK) line else next(line)
        if (at < 0) return -1
        // blisko liczy się tylko zasięg bloku (napis przy lewej krawędzi), dalej już wcięcie, więc bloki obok nie są sprawdzane
        var room = Int.MAX_VALUE
        var near = -1; var low = index.indent(at) + if (closes(at)) 1 else 0; var n = line - 1
        while (n >= 0 && room > 0) {
            if (n == line - CLOSE) room = low
            val d = index.indent(n)
            if (d != LineIndex.BLANK && d < room && (end(n)?.line ?: -1) >= line) {
                val head = head(n)
                if (fits(head)) return head
                if (near < 0 && line(head, 2) !in COMMENTS) near = head
                low = minOf(low, d); if (room != Int.MAX_VALUE) room = d
            }
            n--
        }
        return near
    }

    /** Nawias w osobnej linii: blok nazywa linia nad nim. */
    private fun head(line: Int): Int {
        if (index.length(line) - index.indent(line) > 2 || line(line, 2) != "{") return line
        for (n in line - 1 downTo maxOf(0, line - GAP)) if (index.indent(n) != LineIndex.BLANK) return if (index.indent(n) == index.indent(line)) n else line
        return line
    }

    private companion object {
        /** Tyle pustych linii pod rząd przerywa szukanie. */
        const val GAP = 200
        const val CLOSE = 100
        /** Tyle linii za blokiem bez zamknięcia jest jeszcze szukane. */
        const val FAR = 2000
        val COMMENTS = listOf("/*", "//", "<!")
        val WORDS = setOf("end", "endif", "esac", "done", "fi")
    }
}
