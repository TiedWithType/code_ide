package com.code.ide.extension

/** Zależności między rozszerzeniami: kto dostarcza i czego wymaga (nazwy trybów składni i [key] rozszerzeń z pola `requires`). */
object ExtensionGraph {
    /** Rozszerzenie [id] jako wymaganie; nazwa trybu nie zaczyna się od `@`. */
    fun key(id: String) = "@$id"

    class Node(val id: String, val enabled: Boolean, val provides: Set<String>, val requires: Set<String>)

    fun node(c: ExtensionContent, enabled: Boolean) =
        Node(c.manifest.id, enabled, c.modes.keys + key(c.manifest.id), c.requires + c.manifest.needs.map { key(it.id) })

    /**
     * Włączone węzły, które muszą się wyłączyć → czego im brakuje. Zaczynamy od wszystkich włączonych i odejmujemy
     * (największy punkt stały), dzięki czemu cykl A↔B z oboma obecnymi działa.
     */
    fun missing(nodes: List<Node>, builtin: Set<String>): Map<String, Set<String>> {
        val on = nodes.filter { it.enabled }
        var working = on
        while (true) {
            val provided = working.flatMapTo(HashSet(builtin)) { it.provides }
            val next = working.filter { provided.containsAll(it.requires) }
            if (next.size == working.size) return on.filter { it !in next }.associate { it.id to it.requires - provided }
            working = next
        }
    }

    /** Działające teraz węzły, które wyłączy (także pośrednio) zastąpienie [id] przez [next]; null – usunięcie albo wyłączenie. */
    fun dependents(nodes: List<Node>, builtin: Set<String>, id: String, next: (Node) -> Node? = { null }): Set<String> =
        missing(nodes.mapNotNull { if (it.id == id) next(it) else it }, builtin).keys - missing(nodes, builtin).keys - id

    /** Brakujące wymagania → nazwy rozszerzeń i tryby składni. */
    fun lacks(m: ExtensionManifest, missing: Set<String>): Pair<List<String>, Set<String>> {
        val needs = m.needs.filter { ExtensionGraph.key(it.id) in missing }
        return needs.map { it.name } to missing - needs.map { ExtensionGraph.key(it.id) }.toSet()
    }
}
