package com.code.ide.textops

/**
 * Zakresy pól (tabstopów) po rozwinięciu; przesuwane razem z edycją bieżącego pola.
 * Pole może mieć lustra – kopie tego samego numeru pola (`${1:x}` … `$1`), aktualizowane po każdej edycji pola.
 */
class FieldRanges {
    private var current = 0
    internal val fields = ArrayList<IntArray>()
    internal val mirrors = ArrayList<MutableList<IntArray>>()

    val size: Int get() = fields.size

    fun add(start: Int, end: Int) {
        require(start >= 0 && end >= start)
        fields.add(intArrayOf(start, end))
        mirrors.add(ArrayList())
    }

    /** Lustro ostatnio dodanego pola. */
    fun mirror(start: Int, end: Int) {
        require(fields.isNotEmpty() && start >= 0 && end >= start)
        mirrors.last().add(intArrayOf(start, end))
    }

    fun start(): Int = fields[current][0]
    fun end(): Int = fields[current][1]

    fun contains(start: Int, end: Int): Boolean = start >= start() && end <= end() && end >= start

    /** Wszystkie zakresy poza bieżącym polem (inne pola i wszystkie lustra). */
    private fun others(): List<IntArray> =
        fields.filterIndexed { i, _ -> i != current } + mirrors.flatten()

    /** Edycja [start, start+before) -> count znaków; false, gdy wychodzi poza bieżące pole. */
    fun edit(start: Int, before: Int, count: Int): Boolean {
        if (!contains(start, start + before)) return false
        val cur = fields[current]
        val oldEnd = cur[1]
        val delta = count - before
        val rest = others()
        for (f in rest) if (f[0] < oldEnd && f[1] > start) return false
        cur[1] += delta
        for (f in rest) if (f[0] >= oldEnd) { f[0] += delta; f[1] += delta }
        return true
    }

    /** Zmiany luster bieżącego pola potrzebne, by miały tekst pola: (początek, koniec, tekst), od końca dokumentu. */
    fun mirrorEdits(text: CharSequence): List<Triple<Int, Int, String>> {
        val cur = fields[current]
        if (cur[1] > text.length) return emptyList()
        val value = text.subSequence(cur[0], cur[1]).toString()
        return mirrors[current]
            .filter { it[1] <= text.length && text.subSequence(it[0], it[1]).toString() != value }
            .sortedByDescending { it[0] }
            .map { Triple(it[0], it[1], value) }
    }

    /** Lustro [start, end) bieżącego pola zastąpione tekstem długości [length]; przesuwa zakresy za nim. */
    fun replaced(start: Int, end: Int, length: Int) {
        val m = mirrors[current].firstOrNull { it[0] == start && it[1] == end } ?: return
        val delta = length - (end - start)
        m[1] = start + length
        for (f in fields + mirrors.flatten()) if (f !== m && f[0] >= end) { f[0] += delta; f[1] += delta }
    }

    /** Następne (albo poprzednie) pole; false, gdy nie ma następnego. */
    fun move(back: Boolean): Boolean {
        if (back) { current = maxOf(0, current - 1); return true }
        if (current + 1 >= fields.size) return false
        current++
        return true
    }
}
