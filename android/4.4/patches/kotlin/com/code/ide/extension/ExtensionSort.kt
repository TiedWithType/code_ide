package com.code.ide.extension

import java.text.Collator

/** Kolejność rozszerzeń na liście zainstalowanych ([INSTALLED]) i w przeglądarce ([CATALOG]); wybór pamiętany osobno. */
enum class ExtensionSort {
    NAME, TYPE, AUTHOR, /** ostatnio dodane najpierw */ ADDED, /** największe najpierw */ SIZE;

    /** Klucz napisu i wartość ustawienia. */
    val key = name.lowercase(java.util.Locale.ROOT)

    /** To, po czym można sortować; [added] – numer instalacji. */
    class Fields(val name: String, val author: String, val types: Set<String>, val added: Int = 0, val size: Long = 0)

    /** Równe elementy według nazwy, w porządku języka telefonu. */
    fun <T> sort(items: List<T>, fields: (T) -> Fields): List<T> {
        val text = Collator.getInstance().apply { strength = Collator.SECONDARY }   // bez różnicy wielkości liter
        val byName = Comparator<Pair<T, Fields>> { a, b -> text.compare(a.second.name, b.second.name) }
        val first: Comparator<Pair<T, Fields>> = when (this) {
            NAME -> byName
            TYPE -> compareBy { (_, f) -> ExtensionCatalog.TYPES.indexOfFirst { it in f.types }.let { if (it < 0) Int.MAX_VALUE else it } }
            AUTHOR -> Comparator { a, b -> text.compare(a.second.author, b.second.author) }
            ADDED -> compareByDescending { it.second.added }
            SIZE -> compareByDescending { it.second.size }
        }
        return items.map { it to fields(it) }.sortedWith(first.then(byName)).map { it.first }
    }

    companion object {
        val INSTALLED = listOf(NAME, TYPE, AUTHOR, ADDED)
        val CATALOG = listOf(NAME, TYPE, AUTHOR, SIZE)
        /** Zapisany wybór; brak albo nieznany = według nazwy. */
        fun of(saved: String?, options: List<ExtensionSort>) = options.firstOrNull { it.key == saved } ?: NAME
    }
}
