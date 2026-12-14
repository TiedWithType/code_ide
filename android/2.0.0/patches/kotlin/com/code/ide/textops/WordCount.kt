package com.code.ide.textops
import com.code.ide.compat.PieceTable
import com.code.ide.util.Perf

/** Statystyka „linie / słowa / znaki” dla zaznaczenia albo całego dokumentu. */
object WordCount {
    private const val CHUNK = 8192

    /**
     * 2026.12.13: zaznaczenie „od tyłu” (start > end) liczone poprawnie – wcześniej oba końce
     * dostawały wartość end i liczony był cały dokument.
     */
    @JvmStatic
    fun numberWords(text: PieceTable, a: Int, b: Int): String {
        val length = text.length
        var from = minOf(a, b)
        var to = maxOf(a, b)
        if (from == to) { from = 0; to = length }
        val lo = maxOf(0, from)
        val hi = minOf(length, to)
        val (lines, words) = count(text, lo, hi, length)
        return "$lines / $words / ${hi - lo}"
    }

    internal fun count(text: CharSequence, lo: Int, hi: Int, length: Int = text.length): Pair<Int, Int> {
        var lines = 1
        var words = 0
        if (lo >= hi) return lines to words
        val traced = hi - lo > 65536 && Perf.begin("CodeIDE.WordCount")
        try {
            val buf = CharArray(CHUNK + 2)
            var outside = true
            var pos = lo
            while (pos < hi) {
                val end = minOf(hi, pos + CHUNK)
                val base = maxOf(0, pos - 1)
                val stop = minOf(length, end + 1)
                if (text is PieceTable) text.getChars(base, stop, buf, 0)
                else for (i in base until stop) buf[i - base] = text[i]
                for (i in pos until end) {
                    val c = buf[i - base]
                    var letter = Character.isLetter(c)
                    if (!letter && (c == '\'' || c == '-') && i > 0 && i < length - 1) {
                        letter = Character.isLetter(buf[i - 1 - base]) && Character.isLetter(buf[i + 1 - base])
                    }
                    if (outside && letter) words++
                    outside = !letter
                    if (c == '\n') lines++
                }
                pos = end
            }
        } finally {
            Perf.end(traced)
        }
        return lines to words
    }
}
