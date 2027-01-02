package com.code.ide.extension

import com.code.ide.snippets.SnippetData

/** Zmiany użytkownika w snippetach i blokach rozszerzenia względem jego oryginału. */
internal object SnippetChanges {
    private fun same(a: SnippetData.Entry, b: SnippetData.Entry) = a.body == b.body && a.group == b.group && a.kind == b.kind && a.readonly == b.readonly

    /** Liczba wpisów innych w [b] niż w [a] (zmienionych, dodanych, usuniętych). */
    fun count(a: SnippetData, b: SnippetData): Int {
        val keys = LinkedHashSet<Pair<String, String>>()
        for (d in listOf(a, b)) for ((mode, m) in d.snippets) m.keys.forEach { keys.add(mode to it) }
        return keys.count { (mode, k) -> val x = a[mode, k]; val y = b[mode, k]; x == null || y == null || !same(x, y) }
    }

    /** Zmiany użytkownika ([edited] względem [base]) przeniesione na nową wersję [now]; wpisy readonly nowej wersji wygrywają. */
    fun rebase(base: SnippetData, edited: SnippetData, now: SnippetData): SnippetData {
        val out = now.copy()
        for ((mode, m) in base.snippets) for (k in m.keys)
            if (edited[mode, k] == null && now[mode, k]?.readonly == false) out.remove(mode, k)
        for ((mode, m) in edited.snippets) for ((k, e) in m) {
            val was = base[mode, k]
            if (was != null && same(was, e) || now[mode, k]?.readonly == true) continue
            out.put(mode, k, e.body, e.group, e.kind, e.readonly)
        }
        for ((mode, names) in edited.groups) for (g in names) if (base.groups[mode]?.contains(g) != true) out.addGroup(mode, g)
        return out
    }
}
