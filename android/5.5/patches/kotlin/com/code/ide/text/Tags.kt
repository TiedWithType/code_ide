package com.code.ide.text

import java.util.Locale

/** Pary znaczników w całym HTML albo XML jednym przejściem: linia zaczynająca się od `<nazwa` → linia z jej `</nazwa>`. Niezamknięte (`<p>`, `<li>`) nie mają pary. */
object Tags {
    /** Dłuższy tekst nie jest czytany przy każdej zmianie: zostają wcięcia. */
    const val MAX = 400_000
    private const val VOID = "|area|base|br|col|embed|hr|img|input|link|meta|param|source|track|wbr|"

    fun pairs(text: CharSequence, index: LineIndex): Map<Int, Blocks.End> {
        val out = HashMap<Int, Blocks.End>()
        if (text.length > MAX) return out
        val t = text.toString()
        val names = ArrayList<String>(); val at = ArrayList<Int>()   // otwarte znaczniki; at = pozycja `<` na początku linii albo -1
        val open = HashMap<String, Int>()
        fun first(i: Int): Boolean { var k = i - 1; while (k >= 0 && (t[k] == ' ' || t[k] == '\t')) k--; return k < 0 || t[k] == '\n' }
        fun after(s: String, from: Int) = t.indexOf(s, from).let { if (it < 0) t.length else it + s.length }
        var i = t.indexOf('<')
        while (i in 0 until t.length - 1) {
            val close = t[i + 1] == '/'
            val s = if (close) i + 2 else i + 1
            var e = s
            when {
                t.startsWith("<!--", i) -> e = after("-->", i + 4)
                t[s - 1] == '<' && t[s] == '?' -> e = after("?>", s)
                t[s - 1] == '<' && t[s] == '%' -> e = after("%>", s)
                s < t.length && t[s].isLetter() -> {
                    while (e < t.length && (t[e].isLetterOrDigit() || t[e] in "-_:.")) e++
                    val name = t.substring(s, e).lowercase(Locale.ROOT)
                    val had = open[name] ?: 0
                    if (!close) {
                        val gt = end(t, e)
                        if (gt > 0) {
                            if (t[gt - 1] != '/' && "|$name|" !in VOID) { names += name; at += if (first(i)) i else -1; open[name] = had + 1 }
                            e = gt
                            if (name == "script" || name == "style") {   // `<` w kodzie nie jest znacznikiem
                                do e = t.indexOf("</", e + 1) while (e >= 0 && !t.startsWith(name, e + 2, ignoreCase = true))
                                if (e < 0) return out
                            }
                        }
                    } else if (had > 0) while (true) {
                        val n = names.removeAt(names.size - 1); val from = at.removeAt(at.size - 1)
                        open[n] = open[n]!! - 1
                        if (n != name) continue
                        if (from >= 0) {
                            val a = index.lineForOffset(from); val b = index.lineForOffset(i)
                            if (b > a) out[a] = Blocks.End(b, first(i))
                        }
                        break
                    }
                }
            }
            i = t.indexOf('<', maxOf(e, i + 1))
        }
        return out
    }

    /** `>` znacznika od [from] z pominięciem cudzysłowów; -1 = niedokończony. */
    private fun end(t: String, from: Int): Int {
        var q = ' '
        for (i in from until minOf(t.length, from + 4096)) {
            val c = t[i]
            if (q != ' ') { if (c == q) q = ' ' } else if (c == '>') return i else if (c == '<') return -1 else if (c == '"' || c == '\'') q = c
        }
        return -1
    }
}
