package com.code.ide.textops

/** GIT: różnice między dwoma tekstami, wiersz po wierszu (algorytm Myersa). */
object LineDiff {
    /** Wiersze [oldFrom] do [oldTo] zastąpione wierszami [newFrom] do [newTo] (od zera, koniec wyłącznie). */
    class Hunk(val oldFrom: Int, val oldTo: Int, val newFrom: Int, val newTo: Int)

    /** Przy większej liczbie zmian cały różniący się środek jest jedną zmianą. */
    private const val MAX_EDITS = 1000

    /** Wiersze bez znaków końca, jakiekolwiek są; tekst zakończony końcem wiersza nie ma po nim pustego. */
    fun lines(text: String): List<String> = text.lines().let { if (it.last().isEmpty()) it.dropLast(1) else it }

    fun hunks(old: List<String>, new: List<String>): List<Hunk> {
        var top = 0
        while (top < old.size && top < new.size && old[top] == new[top]) top++
        var a = old.size; var b = new.size
        while (a > top && b > top && old[a - 1] == new[b - 1]) { a--; b-- }
        if (a == top && b == top) return emptyList()
        if (a == top || b == top) return listOf(Hunk(top, a, top, b))
        // te same wiersze – te same liczby: szybsze porównania
        val ids = HashMap<String, Int>()
        fun ids(l: List<String>, end: Int) = IntArray(end - top) { ids.getOrPut(l[top + it]) { ids.size } }
        val x = ids(old, a); val y = ids(new, b)
        val pairs = matches(x, y) ?: return listOf(Hunk(top, a, top, b))
        val out = ArrayList<Hunk>(); var i = 0; var j = 0
        fun gap(toX: Int, toY: Int) { if (i < toX || j < toY) out.add(Hunk(top + i, top + toX, top + j, top + toY)) }
        for ((p, q) in pairs) { gap(p, q); i = p + 1; j = q + 1 }
        gap(x.size, y.size)
        return out
    }

    /** Pary takich samych wierszy najdłuższego wspólnego podciągu; null – za dużo zmian. */
    private fun matches(x: IntArray, y: IntArray): List<Pair<Int, Int>>? {
        val max = minOf(x.size + y.size, MAX_EDITS); val zero = max + 1
        val v = IntArray(2 * max + 3); val steps = ArrayList<IntArray>()
        for (d in 0..max) {
            steps.add(v.copyOfRange(zero - d - 1, zero + d + 2))
            for (k in -d..d step 2) {
                var p = if (k == -d || k != d && v[zero + k - 1] < v[zero + k + 1]) v[zero + k + 1] else v[zero + k - 1] + 1
                while (p < x.size && p - k < y.size && x[p] == y[p - k]) p++
                v[zero + k] = p
                if (p >= x.size && p - k >= y.size) return back(x.size, y.size, d, steps)
            }
        }
        return null
    }

    private fun back(endX: Int, endY: Int, edits: Int, steps: List<IntArray>): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>(); var p = endX; var q = endY
        for (d in edits downTo 0) {
            val v = steps[d]; val k = p - q
            fun at(k: Int) = v[k + d + 1]
            val from = if (k == -d || k != d && at(k - 1) < at(k + 1)) k + 1 else k - 1
            val startX = if (d == 0) 0 else at(from); val startY = if (d == 0) 0 else startX - from
            while (p > startX && q > startY) out.add(--p to --q)
            p = startX; q = startY
        }
        return out.asReversed()
    }
}
