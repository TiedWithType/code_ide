package com.code.ide.snippets

/**
 * Widok złożony: własne snippety + rozszerzenia. Warstwy są osobnymi danymi i niczego sobie nie nadpisują – dzięki temu
 * usunięcie albo wyłączenie rozszerzenia przywraca poprzednie wpisy. Klucz wpisu w zbiorach: "język\nskrót".
 */
class SnippetLayers(val own: SnippetData, val extensions: List<Layer>) {
    /** [replaces] – klucze, w których rozszerzenie wygrywa („Zastąp”). */
    class Layer(val id: String, val name: String, val data: SnippetData, val replaces: Set<String>)

    /** [extensions] – tylko zmienione warstwy (po id); [rejected] – cofnięte zmiany wpisów readonly. */
    class Split(val own: SnippetData, val extensions: Map<String, SnippetData>, val rejected: Set<String>)

    /** Zmiana skrótu albo języka jednego wpisu. Bez tej wskazówki przeniesienie z jednoczesną zmianą treści wygląda jak usunięcie i nowy wpis. */
    class Move(val fromMode: String, val fromKey: String, val toMode: String, val toKey: String)

    private val origins = HashMap<String, Layer>()

    /** Scal: wygrywa własny, a między rozszerzeniami wcześniejszy; Zastąp: rozszerzenie (przy kilku – ostatni). Bez limitu na sumie. */
    val effective: SnippetData = own.copy().also { out ->
        for (p in extensions) {
            for ((mode, m) in p.data.snippets) for ((k, e) in m) {
                val id = id(mode, k)
                if (out[mode, k] != null && id !in p.replaces) continue
                out.put(mode, k, e.body, e.group, e.kind, e.readonly)
                origins[id] = p
            }
            for ((mode, names) in p.data.groups) names.forEach { out.addGroup(mode, it) }
        }
    }

    /** Warstwa widocznego wpisu; null – własny albo brak. */
    fun origin(mode: String, key: String): Layer? = origins[id(mode, key)]

    /** Klucze z [incoming] już zajęte; [except] – warstwa pomijana (aktualizacja rozszerzenia). */
    fun conflicts(incoming: SnippetData, except: String? = null): Set<String> {
        val taken = listOf(own) + extensions.filter { it.id != except }.map { it.data }
        val out = LinkedHashSet<String>()
        for ((mode, m) in incoming.snippets) for (k in m.keys) if (taken.any { it[mode, k] != null }) out.add(id(mode, k))
        return out
    }

    /** Dotychczasowa zawartość tego, co zmienia [s] – zapisana z powrotem cofa zmianę dokładnie tam, gdzie zaszła. */
    fun before(s: Split): Split = Split(own, extensions.filter { it.id in s.extensions }.associate { it.id to it.data }, emptySet())

    /** Rozdziela zapis edytowanej kopii [effective] na własne i warstwy; wpisy przesłonięte zostają bez zmian. */
    fun split(edited: SnippetData, moved: Move? = null): Split {
        val newOwn = own.copy()
        val changed = LinkedHashMap<String, SnippetData>()
        val rejected = LinkedHashSet<String>()
        val renamed = HashMap<String, Layer>()   // nowy skrót wpisu z rozszerzenia -> jego warstwa
        fun target(p: Layer?): SnippetData = if (p == null) newOwn else changed.getOrPut(p.id) { p.data.copy() }

        // wpis przeniesiony w formularzu zostaje w swojej warstwie
        val move = moved?.takeIf { effective[it.fromMode, it.fromKey] != null && edited[it.fromMode, it.fromKey] == null &&
            effective[it.toMode, it.toKey] == null && edited[it.toMode, it.toKey] != null }

        // zmiana skrótu = jedyne usunięcie i jedyne dodanie o tej samej treści w języku
        val removed = HashMap<List<String>, MutableList<String>>()
        val added = HashMap<List<String>, MutableList<String>>()
        fun signature(mode: String, e: SnippetData.Entry) = listOf(mode, e.body, e.group, e.kind)
        for ((mode, m) in effective.snippets) for ((k, e) in m)
            if (edited[mode, k] == null && !(move != null && mode == move.fromMode && k == move.fromKey)) removed.getOrPut(signature(mode, e)) { ArrayList() }.add(k)
        for ((mode, m) in edited.snippets) for ((k, e) in m)
            if (effective[mode, k] == null && !(move != null && mode == move.toMode && k == move.toKey)) added.getOrPut(signature(mode, e)) { ArrayList() }.add(k)

        for ((mode, m) in effective.snippets) for ((k, was) in m) {
            val now = edited[mode, k]
            if (now != null && same(was, now)) continue
            if (was.readonly) { rejected.add(id(mode, k)); continue }
            val to = target(origin(mode, k))
            if (now == null) to.remove(mode, k) else to.put(mode, k, now.body, now.group, now.kind, now.readonly)
        }
        for ((sig, keys) in added) {
            val mode = sig[0]
            val from = removed[sig]?.singleOrNull()?.takeIf { keys.size == 1 }
            // przemianowany wpis readonly: cofnięty w całości, bez kopii we własnych
            if (from != null && effective[mode, from]!!.readonly) { rejected.add(id(mode, keys[0])); continue }
            val layer = from?.let { origin(mode, it) }
            if (layer != null) renamed[id(mode, keys[0])] = layer
            val to = target(layer)
            for (k in keys) edited[mode, k]!!.let { to.put(mode, k, it.body, it.group, it.kind, it.readonly) }
        }
        if (move != null) {
            val to = id(move.toMode, move.toKey)
            if (effective[move.fromMode, move.fromKey]!!.readonly) rejected.add(to) else {
                val layer = origin(move.fromMode, move.fromKey)
                if (layer != null) renamed[to] = layer
                edited[move.toMode, move.toKey]!!.let { target(layer).put(move.toMode, move.toKey, it.body, it.group, it.kind, it.readonly) }
            }
        }
        splitGroups(edited, newOwn, rejected, renamed, ::target)
        return Split(newOwn, changed, rejected)
    }

    /** Puste grupy: usunięta znika z warstw, które ją miały; nowa trafia tam, gdzie jej wpisy, a bez wpisów – do własnych. */
    private fun splitGroups(edited: SnippetData, newOwn: SnippetData, rejected: Set<String>, renamed: Map<String, Layer>,
                            target: (Layer?) -> SnippetData) {
        for ((mode, names) in effective.groups) for (name in names) {
            if (edited.groups[mode]?.contains(name) == true) continue
            // grupa z cofniętymi wpisami readonly zostaje
            if (effective.snippets[mode]?.any { it.value.group == name && id(mode, it.key) in rejected } == true) continue
            newOwn.groups[mode]?.remove(name)
            for (p in extensions) if (p.data.groups[mode]?.contains(name) == true) target(p).groups[mode]?.remove(name)
        }
        for ((mode, names) in edited.groups) for (name in names) {
            if (effective.groups[mode]?.contains(name) == true) continue
            val keys = edited.snippets[mode]?.filterValues { it.group == name }?.keys.orEmpty()
            val kept = keys.filter { id(mode, it) !in rejected }
            if (keys.isNotEmpty() && kept.isEmpty()) continue
            // wpisy, które były w tej grupie już wcześniej, nie są powodem do zmiany ich warstwy
            val owners = kept.filter { effective[mode, it]?.group != name }.mapTo(LinkedHashSet()) { renamed[id(mode, it)] ?: origin(mode, it) }
            if (owners.isEmpty()) newOwn.addGroup(mode, name) else owners.forEach { target(it).addGroup(mode, name) }
        }
    }

    private fun same(a: SnippetData.Entry, b: SnippetData.Entry) =
        a.body == b.body && a.group == b.group && a.kind == b.kind && a.readonly == b.readonly

    private fun id(mode: String, key: String) = mode + "\n" + key
}
