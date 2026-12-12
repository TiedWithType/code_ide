package com.code.ide.compat

/** Zakresy pól (tabstopów) po rozwinięciu; przesuwane razem z edycją bieżącego pola. */
class FieldRanges {
    private var current = 0
    internal val fields = ArrayList<IntArray>()

    val size: Int get() = fields.size

    fun add(start: Int, end: Int) {
        require(start >= 0 && end >= start)
        fields.add(intArrayOf(start, end))
    }

    fun start(): Int = fields[current][0]
    fun end(): Int = fields[current][1]

    fun contains(start: Int, end: Int): Boolean = start >= start() && end <= end() && end >= start

    /** Edycja [start, start+before) -> count znaków; false, gdy wychodzi poza bieżące pole. */
    fun edit(start: Int, before: Int, count: Int): Boolean {
        if (!contains(start, start + before)) return false
        val cur = fields[current]
        val oldEnd = cur[1]
        val delta = count - before
        for (i in fields.indices) {
            if (i == current) continue
            val f = fields[i]
            if (f[0] < oldEnd && f[1] > start) return false
        }
        cur[1] += delta
        for (i in fields.indices) {
            if (i == current) continue
            val f = fields[i]
            if (f[0] >= oldEnd) { f[0] += delta; f[1] += delta }
        }
        return true
    }

    /** Następne (albo poprzednie) pole; false, gdy nie ma następnego. */
    fun move(back: Boolean): Boolean {
        if (back) { current = maxOf(0, current - 1); return true }
        if (current + 1 >= fields.size) return false
        current++
        return true
    }
}
