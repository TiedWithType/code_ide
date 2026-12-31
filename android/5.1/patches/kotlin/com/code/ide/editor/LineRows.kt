package com.code.ide.editor

/** Liczby wierszy linii przy zawijaniu: sumy w drzewie Fenwicka, więc zmiana, pozycja linii i linia na pozycji są w O(log n). */
class LineRows(private var count: Int, guess: (Int) -> Int) {
    private var rows = IntArray(count) { guess(it) }
    private var tree = LongArray(0)
    private var sum = 0L
    private var step = 0

    init { build() }

    private fun build() {
        tree = LongArray(count + 1); sum = 0
        step = if (count == 0) 0 else Integer.highestOneBit(count)
        for (i in 1..count) {
            tree[i] += rows[i - 1].toLong(); sum += rows[i - 1]
            val up = i + (i and -i); if (up <= count) tree[up] += tree[i]
        }
    }

    fun total() = sum

    /** Linie [line]..+[old] zastąpione przez [new] linii. */
    fun splice(line: Int, old: Int, new: Int, guess: (Int) -> Int) {
        val r = IntArray(count + new - old)
        System.arraycopy(rows, 0, r, 0, line)
        for (i in line until line + new) r[i] = guess(i)
        System.arraycopy(rows, line + old, r, line + new, count - line - old)
        rows = r; count = r.size; build()
    }

    /** Zwraca zmianę liczby wierszy. */
    fun set(line: Int, value: Int): Int {
        val d = value - rows[line]; if (d == 0) return 0
        rows[line] = value; sum += d
        var i = line + 1
        while (i <= count) { tree[i] += d.toLong(); i += i and -i }
        return d
    }

    /** Linie [range] mają teraz [value] wierszy. */
    fun fill(range: IntRange, value: (Int) -> Int) { for (i in range) if (i < count) rows[i] = value(i); build() }

    /** Wiersze przed linią. */
    fun before(line: Int): Long { var i = line; var s = 0L; while (i > 0) { s += tree[i]; i -= i and -i }; return s }

    /** Linia, w której jest wiersz [row]. */
    fun lineAt(row: Long): Int {
        var at = 0; var left = row; var s = step
        while (s > 0) { if (at + s <= count && tree[at + s] <= left) { at += s; left -= tree[at] }; s = s shr 1 }
        return minOf(at, maxOf(0, count - 1))
    }
}
