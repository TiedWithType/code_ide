package com.code.ide.files

import com.code.ide.fs.implementation.FSElement

/**
 * Kiedy lista plików ma się odświeżyć: jedno wczytywanie naraz, zmiany z krótkiego czasu razem, a przy [blocked] (dotyk, zaznaczone pliki,
 * zamknięta szuflada) żądanie czeka na [retry]. [later] – uruchomienie po chwili, [load] – ciche wczytanie między [begin] i [end]. Wątek główny.
 */
class RefreshGate(private val blocked: () -> Boolean, private val later: (() -> Unit) -> Unit, private val load: () -> Unit) {
    private var busy = false
    private var wanted = false
    private var scheduled = false

    /** Folder się zmienił (może przyjść wiele razy na sekundę). */
    fun request() { wanted = true; retry() }

    fun now() {
        if (busy || blocked()) wanted = true
        else { begin(); load() }
    }

    fun begin() { busy = true; wanted = false }
    fun end() { busy = false; retry() }

    fun retry() {
        if (!wanted || scheduled || busy || blocked()) return
        scheduled = true
        later { scheduled = false; if (wanted) now() }
    }

    companion object {
        /** Miejsce w [new] pierwszej widocznej pozycji [first] listy [old] (albo następnej, która została); null = przewinięcie bez zmian. */
        fun place(old: List<FSElement>, new: List<FSElement>, first: Int): Int? {
            if (first == 0) return null
            val at = new.withIndex().associate { (i, f) -> f.getPath() to i }
            return old.drop(first).firstNotNullOfOrNull { at[it.getPath()] }?.takeIf { it != first }
        }
    }
}
