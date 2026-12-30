package com.code.ide.compat

/**
 * Line table of a text: start offset, length (without `\n`) and number of tabs of each line.
 * [updated] re-scans only the lines touched by an edit.
 */
class LineIndex private constructor(
    private var text: CharSequence,
    prebuilt: Boolean,
) {
    private var starts = IntArray(0)
    private var lens = IntArray(0)
    private var tabs = IntArray(0)
    private var lineCount = 0
    private var textLen = 0
    // [edit]: początki linii od shiftFrom są jeszcze do przesunięcia o shift – pisanie w jednym miejscu nie rusza reszty tablicy
    private var shiftFrom = Int.MAX_VALUE
    private var shift = 0

    init {
        if (!prebuilt) build(text)
    }

    /** Growable int arrays. */
    private class Lines(capacity: Int) {
        var starts = IntArray(capacity)
        var lens = IntArray(capacity)
        var tabs = IntArray(capacity)
        var size = 0
        var open = 0

        /** Początek linii po ostatniej dodanej. */
        fun next() = if (size == 0) 0 else starts[size - 1] + lens[size - 1] + 1

        fun add(start: Int, len: Int, tab: Int) {
            if (size == starts.size) {
                starts = starts.copyOf(maxOf(1, size * 2))
                lens = lens.copyOf(maxOf(1, size * 2))
                tabs = tabs.copyOf(maxOf(1, size * 2))
            }
            starts[size] = start
            lens[size] = len
            tabs[size] = tab
            size++
        }
    }

    private fun finish(l: Lines, length: Int) {
        starts = l.starts.copyOf(l.size)
        lens = l.lens.copyOf(l.size)
        tabs = l.tabs.copyOf(l.size)
        lineCount = l.size
        textLen = length
    }

    private fun build(t: CharSequence) {
        val n = t.length
        val l = Lines(maxOf(16, minOf(1024, n / 32 + 1)))
        scan(t, 0, n, l)
        if (l.size == 0 || l.next() < n) l.add(l.next(), n - l.next(), l.open)
        finish(l, n)
    }

    /** Pełne linie z [from, to); tabulatory niedomkniętej zostają w [Lines.open]. BUF3: blokami (1 blokada bufora na 8 Ki znaków zamiast na znak). */
    private fun scan(t: CharSequence, from: Int, to: Int, l: Lines) {
        val block = Chars.blockCopy(t)
        val buf = if (block) CharArray(minOf(8192, maxOf(0, to - from))) else NONE
        var lineStart = from
        var tab = 0
        var pos = from
        while (pos < to) {
            val end = if (block) minOf(to, pos + buf.size) else to
            if (block) Chars.get(t, pos, end, buf)
            for (i in pos until end) {
                val c = if (block) buf[i - pos] else t[i]
                if (c == '\n') {
                    l.add(lineStart, i - lineStart, tab)
                    lineStart = i + 1
                    tab = 0
                } else if (c == '\t') tab++
            }
            pos = end
        }
        l.open = tab
    }

    /** Linie [from, to) indeksu [o] zastąpione przez [n] nowych; dalsze przesunięte o [delta]. */
    private fun splice(o: LineIndex, from: Int, to: Int, delta: Int, s: IntArray, len: IntArray, tab: IntArray, n: Int) {
        val tail = o.lineCount - to
        lineCount = from + n + tail
        fun join(old: IntArray, new: IntArray): IntArray {
            val a = IntArray(lineCount)
            System.arraycopy(old, 0, a, 0, from); System.arraycopy(new, 0, a, from, n); System.arraycopy(old, to, a, from + n, tail)
            return a
        }
        starts = join(o.starts, s); lens = join(o.lens, len); tabs = join(o.tabs, tab)
        if (delta != 0) for (i in from + n until lineCount) starts[i] += delta
        textLen = o.textLen + delta
    }

    /** Number of lines. */
    fun count(): Int = lineCount

    fun length(line: Int): Int = lens[line]

    /** Tabs in the line. */
    fun tabs(line: Int): Int = tabs[line]

    fun start(line: Int): Int = if (line < shiftFrom) starts[line] else starts[line] + shift

    fun textLength(): Int = textLen

    /** Line containing [offset] (binary search over line starts). */
    fun lineForOffset(offset: Int): Int {
        val lines = lineCount
        if (lines > 1 && offset > 0) {
            val last = lines - 1
            var lo = 0
            var hi = last
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (start(mid) <= offset) lo = mid + 1 else hi = mid - 1
            }
            return maxOf(0, minOf(last, hi))
        }
        return 0
    }

    /**
     * Index for [newText] after replacing [removed] chars at [offset] with [inserted];
     * falls back to a full rebuild when the arguments do not fit this index.
     */
    fun updated(newText: CharSequence?, offset: Int, removed: Int, inserted: CharSequence?): LineIndex {
        if (newText != null && offset >= 0 && removed >= 0 && offset <= textLen && offset + removed <= textLen) {
            val end = offset + removed
            val delta = (inserted?.length ?: 0) - removed
            val lines = lineCount
            if (lines <= 0) return LineIndex(newText, false)
            settle()
            val last = lines - 1
            val first = maxOf(0, minOf(lineForOffset(offset), last))
            val endLine = maxOf(first, minOf(lineForOffset(minOf(textLen, end)), last)) + 1
            val result = LineIndex(newText, true)
            // samo wstawienie w linii (pisanie): bez czytania tekstu, więc długość linii nie ma znaczenia
            if (removed == 0 && inserted != null && offset <= starts[first] + lens[first] && inserted.indexOf('\n') < 0) {
                result.splice(this, first, first + 1, delta, intArrayOf(starts[first]), intArrayOf(lens[first] + delta), intArrayOf(tabs[first] + inserted.count { it == '\t' }), 1)
                return result
            }
            val scanStart = starts[first]
            val hasTail = endLine < lines
            val scanLimit = if (hasTail) starts[endLine] + delta else newText.length
            val scanEnd = maxOf(scanStart, minOf(newText.length, scanLimit))
            val l = Lines(16)
            scan(newText, scanStart, scanEnd, l)
            if (!hasTail) {
                val n = newText.length
                val lineStart = if (l.size == 0) scanStart else l.next()
                if (lineStart < n || (first == 0 && l.size == 0)) l.add(lineStart, n - lineStart, l.open)
            }
            result.splice(this, first, endLine, delta, l.starts, l.lens, l.tabs, l.size)
            return result
        }
        return LineIndex(newText ?: "", false)
    }

    /** Linie [line]..+[old] zastąpione przez [new] linii. */
    class Change(@JvmField val line: Int, @JvmField val old: Int, @JvmField val new: Int)

    private fun settle() {
        if (shift != 0) for (i in shiftFrom until lineCount) starts[i] += shift
        shiftFrom = Int.MAX_VALUE; shift = 0
    }

    /**
     * Jak [updated], ale w miejscu (CodeView): zmiana wewnątrz linii kosztuje O(1) blisko poprzedniej, a nowa linia – przesunięcie tablic.
     * [removedText] to usunięte znaki. Zmiana obejmuje linie od tej z [offset].
     */
    fun edit(newText: CharSequence, offset: Int, removedText: CharSequence, inserted: CharSequence): Change {
        val first = lineForOffset(offset)
        val delta = inserted.length - removedText.length
        text = newText
        if (lineCount > 0 && offset <= start(first) + lens[first] && inserted.indexOf('\n') < 0 && removedText.indexOf('\n') < 0 &&
            (first == 0 || first < lineCount - 1 || lens[first] + delta > 0)) {   // pusta ostatnia linia nie ma wpisu
            lens[first] += delta
            tabs[first] += inserted.count { it == '\t' } - removedText.count { it == '\t' }
            textLen += delta
            val next = first + 1
            if (shift == 0) shiftFrom = next
            else if (next > shiftFrom) { for (i in shiftFrom until minOf(next, lineCount)) starts[i] += shift; shiftFrom = next }
            else for (i in next until minOf(shiftFrom, lineCount)) starts[i] -= shift
            if (shift != 0 || delta != 0) shiftFrom = next
            shift += delta
            return Change(first, 1, 1)
        }
        settle()
        val before = lineCount
        val last = lineForOffset(offset + removedText.length)
        val from = starts[first]; val tail = last + 1 < before
        val to = if (tail) starts[last + 1] + delta else newText.length
        val l = Lines(16); scan(newText, from, maxOf(from, to), l)
        if (!tail) {
            val at = if (l.size == 0) from else l.next()
            if (at < newText.length || first == 0 && l.size == 0) l.add(at, newText.length - at, l.open)
        }
        val count = before - (last + 1 - first) + l.size
        val moved = before - last - 1
        fun place(a: IntArray, new: IntArray): IntArray {
            val r = if (count <= a.size) a else a.copyOf(count + count / 8 + 16)
            System.arraycopy(r, last + 1, r, first + l.size, moved); System.arraycopy(new, 0, r, first, l.size)
            return r
        }
        starts = place(starts, l.starts); lens = place(lens, l.lens); tabs = place(tabs, l.tabs)
        lineCount = count; textLen = newText.length
        if (delta != 0) { shiftFrom = first + l.size; shift = delta }
        return Change(first, last + 1 - first, l.size)
    }

    companion object {
        private val NONE = CharArray(0)

        @JvmStatic
        fun of(text: CharSequence): LineIndex = LineIndex(text, false)
    }
}
