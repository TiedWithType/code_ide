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

    init {
        if (!prebuilt) build(text)
    }

    /** Growable int arrays. */
    private class Lines(capacity: Int) {
        var starts = IntArray(capacity)
        var lens = IntArray(capacity)
        var tabs = IntArray(capacity)
        var size = 0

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
        var lineStart = 0
        var tab = 0
        if (Chars.blockCopy(t)) {   // BUF3: blokami (PieceTableEditable: 1 blokada na 8 Ki znaków zamiast na znak)
            val buf = CharArray(8192)
            var pos = 0
            while (pos < n) {
                val end = minOf(n, pos + buf.size)
                Chars.get(t, pos, end, buf)
                for (k in 0 until end - pos) {
                    if (buf[k] == '\n') {
                        val i = pos + k
                        l.add(lineStart, i - lineStart, tab)
                        lineStart = i + 1
                        tab = 0
                    } else if (buf[k] == '\t') tab++
                }
                pos = end
            }
        } else for (i in 0 until n) {
            val c = t[i]
            if (c == '\n') {
                l.add(lineStart, i - lineStart, tab)
                lineStart = i + 1
                tab = 0
            } else if (c == '\t') tab++
        }
        if (lineStart < n || l.size == 0) l.add(lineStart, n - lineStart, tab)
        finish(l, n)
    }

    /** Number of lines. */
    fun count(): Int = lineCount

    fun length(line: Int): Int = lens[line]

    /** Tabs in the line. */
    fun tabs(line: Int): Int = tabs[line]

    fun start(line: Int): Int = starts[line]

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
                if (starts[mid] <= offset) lo = mid + 1 else hi = mid - 1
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
            val last = lines - 1
            val first = maxOf(0, minOf(lineForOffset(offset), last))
            val endLine = maxOf(first, minOf(lineForOffset(minOf(textLen, end)), last)) + 1
            val scanStart = starts[first]
            val hasTail = endLine < lines
            val scanLimit = if (hasTail) starts[endLine] + delta else newText.length
            val scanEnd = maxOf(scanStart, minOf(newText.length, scanLimit))
            val l = Lines(maxOf(16, (if (hasTail) lines - endLine else 0) + first + 8))
            for (i in 0 until first) l.add(starts[i], lens[i], tabs[i])
            var lineStart = scanStart
            var tab = 0
            for (i in scanStart until scanEnd) {
                val c = newText[i]
                if (c == '\n') {
                    l.add(lineStart, i - lineStart, tab)
                    lineStart = i + 1
                    tab = 0
                } else if (c == '\t') tab++
            }
            if (hasTail) {
                for (i in endLine until lines) l.add(starts[i] + delta, lens[i], tabs[i])
            } else {
                val n = newText.length
                if (lineStart < n || l.size == 0) l.add(lineStart, n - lineStart, tab)
            }
            val result = LineIndex(newText, true)
            result.finish(l, newText.length)
            return result
        }
        return LineIndex(newText ?: "", false)
    }

    companion object {
        @JvmStatic
        fun of(text: CharSequence): LineIndex = LineIndex(text, false)
    }
}
