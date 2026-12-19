package com.code.ide.compat

/**
 * Line table of a text: start offset and length (without `\n`) of each line.
 * With [ofWithEof] an extra sentinel line is appended (start = length + 1, length = 3).
 * [updated] re-scans only the lines touched by an edit.
 */
class LineIndex private constructor(
    private var text: CharSequence,
    private val eof: Boolean,
    prebuilt: Boolean,
) {
    private var starts = IntArray(0)
    private var lens = IntArray(0)
    private var lineCount = 0
    private var textLen = 0

    init {
        if (!prebuilt) build(text)
    }

    /** Growable pair of int arrays. */
    private class Lines(capacity: Int) {
        var starts = IntArray(capacity)
        var lens = IntArray(capacity)
        var size = 0

        fun add(start: Int, len: Int) {
            if (size == starts.size) {
                starts = starts.copyOf(maxOf(1, size * 2))
                lens = lens.copyOf(maxOf(1, size * 2))
            }
            starts[size] = start
            lens[size] = len
            size++
        }
    }

    private fun finish(l: Lines, length: Int) {
        starts = l.starts.copyOf(l.size)
        lens = l.lens.copyOf(l.size)
        lineCount = l.size
        textLen = length
    }

    private fun build(t: CharSequence) {
        val n = t.length
        val l = Lines(maxOf(16, minOf(1024, n / 32 + 1)))
        var lineStart = 0
        if (Chars.blockCopy(t)) {   // BUF3: blokami (PieceTableEditable: 1 blokada na 8 Ki znaków zamiast na znak)
            val buf = CharArray(8192)
            var pos = 0
            while (pos < n) {
                val end = minOf(n, pos + buf.size)
                Chars.get(t, pos, end, buf)
                for (k in 0 until end - pos) {
                    if (buf[k] == '\n') {
                        val i = pos + k
                        l.add(lineStart, i - lineStart)
                        lineStart = i + 1
                    }
                }
                pos = end
            }
        } else for (i in 0 until n) {
            if (t[i] == '\n') {
                l.add(lineStart, i - lineStart)
                lineStart = i + 1
            }
        }
        if (eof || lineStart < n || l.size == 0) l.add(lineStart, n - lineStart)
        if (eof) l.add(n + 1, 3)
        finish(l, n)
    }

    /** Number of entries (including the EOF sentinel, if any). */
    fun count(): Int = lineCount

    fun length(line: Int): Int = lens[line]

    fun start(line: Int): Int = starts[line]

    fun textLength(): Int = textLen

    /** Line containing [offset] (binary search over line starts). */
    fun lineForOffset(offset: Int): Int {
        val lines = if (eof) lineCount - 1 else lineCount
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
            val lines = if (eof) lineCount - 1 else lineCount
            if (lines <= 0) return LineIndex(newText, eof, false)
            val last = lines - 1
            val first = maxOf(0, minOf(lineForOffset(offset), last))
            val endLine = maxOf(first, minOf(lineForOffset(minOf(textLen, end)), last)) + 1
            val scanStart = starts[first]
            val hasTail = endLine < lines
            val scanLimit = if (hasTail) starts[endLine] + delta else newText.length
            val scanEnd = maxOf(scanStart, minOf(newText.length, scanLimit))
            val l = Lines(maxOf(16, (if (hasTail) lines - endLine else 0) + first + 8))
            for (i in 0 until first) l.add(starts[i], lens[i])
            var lineStart = scanStart
            for (i in scanStart until scanEnd) {
                if (newText[i] == '\n') {
                    l.add(lineStart, i - lineStart)
                    lineStart = i + 1
                }
            }
            if (hasTail) {
                for (i in endLine until lines) l.add(starts[i] + delta, lens[i])
            } else {
                val n = newText.length
                if (eof || lineStart < n || l.size == 0) l.add(lineStart, n - lineStart)
            }
            if (eof) l.add(newText.length + 1, 3)
            val result = LineIndex(newText, eof, true)
            result.finish(l, newText.length)
            return result
        }
        return LineIndex(newText ?: "", eof, false)
    }

    companion object {
        @JvmStatic
        fun of(text: CharSequence): LineIndex = LineIndex(text, false, false)

        @JvmStatic
        fun ofWithEof(text: CharSequence): LineIndex = LineIndex(text, true, false)
    }
}
