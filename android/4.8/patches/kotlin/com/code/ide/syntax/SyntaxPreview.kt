package com.code.ide.syntax

/**
 * Kolorowanie krótkiego tekstu w całości (podgląd motywu): ten sam [Highlighter] i [TokenMarker] co w edytorze.
 * Wynik: trójki [id tokenu, od, do] dla tokenów innych niż NULL (kolor nadaje wywołujący, np. z motywu).
 */
object SyntaxPreview {
    private class Lines(text: CharSequence) : HighlightLines {
        private val starts = ArrayList<Int>()
        private val lens = ArrayList<Int>()

        init {
            var p = 0
            while (true) {
                val nl = (p until text.length).firstOrNull { text[it] == '\n' } ?: text.length
                starts.add(p); lens.add(nl - p)
                if (nl >= text.length) break
                p = nl + 1
            }
        }

        override fun count() = starts.size
        override fun start(line: Int) = starts[line]
        override fun length(line: Int) = lens[line]
        override fun lineForOffset(offset: Int): Int {
            var i = 0
            while (i + 1 < starts.size && starts[i + 1] <= offset) i++
            return i
        }
    }

    @JvmStatic
    fun spans(marker: TokenMarker, text: CharSequence): List<IntArray> {
        val out = ArrayList<IntArray>()
        val lines = Lines(text)
        val sink = object : HighlightSink {
            override fun clear(from: Int, to: Int) {}
            override fun span(color: Int, from: Int, to: Int) {
                val last = out.lastOrNull()
                if (last != null && last[0] == color && last[2] == from) last[2] = to   // sąsiednie tokeny tego typu razem
                else out.add(intArrayOf(color, from, to))
            }
        }
        // kolor = id tokenu (NULL bez spanu); cały tekst widoczny, przebieg od pierwszej linii
        Highlighter.run(marker, text, lines, LineContextCache(), sink, TokenColors { id -> if (id == 0) null else id },
            0, text.length, 0, lines.count() - 1, false, -1, -1)
        return out
    }
}
