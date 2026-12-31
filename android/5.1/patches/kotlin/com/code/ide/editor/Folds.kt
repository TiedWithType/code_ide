package com.code.ide.editor

import java.util.TreeMap

/** Zwinięte bloki: linia nagłówka → ostatnia ukryta. Bloki są rozłączne albo jeden w drugim. */
class Folds {
    private val ends = TreeMap<Int, Int>()

    fun empty() = ends.isEmpty()
    fun clear() = ends.clear()
    fun starts(): IntArray = ends.keys.toIntArray()
    /** Ostatnia ukryta linia pod nagłówkiem [line] albo -1. */
    fun last(line: Int) = ends[line] ?: -1
    fun add(line: Int, last: Int) { if (last > line) ends[line] = last }
    fun remove(line: Int) = ends.remove(line)

    /** Nagłówek, który zasłania linię (najbardziej zewnętrzny); -1 = linia widoczna. */
    fun over(line: Int): Int {
        for ((a, b) in ends) { if (a >= line) break; if (line <= b) return a }
        return -1
    }

    /** Pierwsza widoczna linia po [line]. */
    fun after(line: Int): Int { var n = line + 1; while (true) { val h = over(n); if (h < 0) return n; n = ends[h]!! + 1 } }

    /** Zakresy ukrytych linii, bez powtórzeń. */
    fun ranges(): List<IntRange> { val r = ArrayList<IntRange>(); for ((a, b) in ends) if (r.isEmpty() || a > r.last().last) r += a + 1..b; return r }

    /** Linie [line]..+[old] zastąpione przez [new]: bloki niżej przesunięte, zmienione w środku otwarte. true = coś się otworzyło. */
    fun edited(line: Int, old: Int, new: Int): Boolean {
        if (ends.isEmpty()) return false
        val was = ArrayList(ends.entries.map { it.key to it.value }); val d = new - old
        ends.clear()
        for ((a, b) in was) when {
            a >= line + old -> ends[a + d] = b + d
            b < line || a == line && old == 1 && new == 1 -> ends[a] = b
        }
        return ends.size < was.size
    }
}
