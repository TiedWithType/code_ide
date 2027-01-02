package com.code.ide.editor

/** Zwinięte bloki: linia nagłówka i ostatnia ukryta, rosnąco. Tablice, bo „Zwiń wszystko” w dużym pliku daje ich setki tysięcy. */
class Folds {
    private var heads = IntArray(0)
    private var lasts = IntArray(0)
    /** Widoczne nagłówki i ich ostatnie ukryte linie, bez bloków w środku innych. */
    private var tops = heads
    private var ends = lasts

    fun set(starts: IntArray, last: IntArray) {
        heads = starts; lasts = last
        val a = IntArray(starts.size); val b = IntArray(starts.size); var n = 0
        for (i in starts.indices) if (n > 0 && starts[i] <= b[n - 1]) b[n - 1] = maxOf(b[n - 1], last[i]) else { a[n] = starts[i]; b[n++] = last[i] }
        tops = a.copyOf(n); ends = b.copyOf(n)
    }

    fun empty() = heads.isEmpty()
    fun clear() = set(IntArray(0), IntArray(0))
    fun starts(): IntArray = heads
    /** Ostatnia ukryta linia pod nagłówkiem [line] albo -1. */
    fun last(line: Int): Int { val i = heads.binarySearch(line); return if (i < 0) -1 else lasts[i] }

    fun add(line: Int, last: Int) {
        if (last <= line) return
        remove(line)
        val i = heads.binarySearch(line).inv()
        set(insert(heads, i, line), insert(lasts, i, last))
    }
    private fun insert(a: IntArray, i: Int, value: Int) = IntArray(a.size + 1) { if (it < i) a[it] else if (it == i) value else a[it - 1] }

    fun remove(line: Int) { val i = heads.binarySearch(line); if (i >= 0) keep { it != i } }
    /** Otwiera wszystkie bloki, które zasłaniają linię. */
    fun open(line: Int) = keep { !(heads[it] < line && line <= lasts[it]) }
    private fun keep(test: (Int) -> Boolean) { val i = heads.indices.filter(test); set(IntArray(i.size) { heads[i[it]] }, IntArray(i.size) { lasts[i[it]] }) }

    private fun near(line: Int): Int { val i = tops.binarySearch(line); return if (i >= 0) i - 1 else i.inv() - 1 }

    /** Nagłówek, który zasłania linię (najbardziej zewnętrzny); -1 = linia widoczna. */
    fun over(line: Int): Int { val i = near(line); return if (i >= 0 && line <= ends[i]) tops[i] else -1 }

    /** Pierwsza widoczna linia po [line]. */
    fun after(line: Int): Int { val i = near(line + 1); return if (i >= 0 && line < ends[i]) ends[i] + 1 else line + 1 }

    /** Zakresy ukrytych linii, bez powtórzeń. */
    fun ranges(): List<IntRange> = tops.indices.map { tops[it] + 1..ends[it] }

    /** Linie [line]..+[old] zastąpione przez [new]: bloki niżej przesunięte, zmienione w środku otwarte. true = coś się otworzyło. */
    fun edited(line: Int, old: Int, new: Int): Boolean {
        if (heads.isEmpty()) return false
        val was = heads.size; val d = new - old; val same = old == 1 && new == 1
        if (heads.indices.any { !(heads[it] >= line + old || lasts[it] < line || heads[it] == line && same) })
            keep { heads[it] >= line + old || lasts[it] < line || heads[it] == line && same }
        if (d != 0) set(IntArray(heads.size) { heads[it] + if (heads[it] >= line + old) d else 0 }, IntArray(heads.size) { lasts[it] + if (heads[it] >= line + old) d else 0 })
        return heads.size < was
    }
}
