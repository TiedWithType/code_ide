package com.code.ide.extension

import com.code.ide.snippets.SnippetData
import com.code.ide.snippets.SnippetLayers
import com.code.ide.theme.ThemeJson
import com.code.ide.util.AppLog
import java.io.File
import java.io.InputStream

/**
 * Rozszerzenia na liście i zmiany użytkownika: zintegrowane ([integrated], z APK, na dysku mają tylko stan) i zainstalowane ([ExtensionDisk]).
 * Listy aplikacji są składane z włączonych rozszerzeń na bieżąco, więc usunięcie albo wyłączenie niczego nie musi cofać. Bez `Context` (testy hosta).
 */
class ExtensionStore(root: File, private val integrated: List<IntegratedExtension>, private val env: ExtensionEnv,
                  private val onChange: () -> Unit = {}, log: (String, Throwable) -> Unit = { what, e -> AppLog.e("CodeIDE", what, e) }) {
    private val disk = ExtensionDisk(root, env, log)
    /** Instalacja i aktualizacja. */
    val installer = ExtensionInstaller(this, disk, env)

    private var cache: List<Extension>? = null

    /** Rośnie przy każdej zmianie; po niej listy złożone z rozszerzeń (motywy, snippety) są nieaktualne. */
    @Volatile var generation = 0
        private set

    @Synchronized
    fun invalidate() { cache = null; generation++; onChange() }

    /** Wszystkie rozszerzenia: zintegrowane, potem w kolejności instalacji. */
    @Synchronized
    fun list(): List<Extension> {
        cache?.let { return it }
        class Raw(val content: ExtensionContent, val state: ExtensionState, val data: SnippetData, val open: (String) -> InputStream, val dir: File?)
        val raws = integrated.mapTo(ArrayList()) { p -> Raw(p.content, disk.state(p.content.manifest.id).copy(enabled = true), disk.snippets(p.content.manifest, p.open), p.open, null) }
        val builtin = raws.map { it.content.manifest.id }
        val own = disk.installed().filter { it.content.manifest.id !in builtin }.map { p ->
            val open = { path: String -> File(p.dir, path).inputStream() }
            Raw(p.content, disk.state(p.content.manifest.id), disk.snippets(p.content.manifest, open), open, p.dir)
        }
        raws += own.sortedWith(compareBy({ it.state.order }, { it.content.manifest.id }))
        val missing = ExtensionGraph.missing(raws.map { ExtensionGraph.node(it.content, it.state.enabled) }, env.builtinModes)
        return raws.map { Extension(it.content, it.state, missing[it.content.manifest.id].orEmpty(), it.data, it.open, it.dir) }.also { cache = it }
    }

    fun find(id: String): Extension? = list().firstOrNull { it.id == id }

    /** Tryby składni zajęte przez zainstalowane rozszerzenia (także wyłączone) → nazwa rozszerzenia; bez [except] (aktualizacja). */
    fun takenModes(except: String): Map<String, String> =
        list().filter { it.id != except }.flatMap { p -> p.content.modes.keys.map { it to p.manifest.name } }.toMap()

    /** Działające rozszerzenia, które wyłączy usunięcie albo wyłączenie [id]. */
    fun dependents(id: String): List<Extension> {
        val ids = ExtensionGraph.dependents(nodes(), env.builtinModes, id)
        return list().filter { it.id in ids }
    }

    /** Tryby, których będzie brakować instalowanemu rozszerzeniu (zainstaluje się, ale nieczynne). */
    fun missing(staged: StagedExtension): Set<String> = ExtensionGraph.lacks(staged.content.manifest, missing(staged.content)).second

    private fun missing(c: ExtensionContent): Set<String> {
        val id = c.manifest.id
        return ExtensionGraph.missing(nodes().filter { it.id != id } + ExtensionGraph.node(c, true), env.builtinModes)[id].orEmpty()
    }

    /** Działające rozszerzenia, które wyłączy aktualizacja (nowa wersja nie ma już trybu, z którego korzystają). */
    fun dependents(staged: StagedExtension): List<Extension> {
        val id = staged.content.manifest.id
        val ids = ExtensionGraph.dependents(nodes(), env.builtinModes, id) { ExtensionGraph.node(staged.content, it.enabled) }
        return list().filter { it.id in ids }
    }

    private fun nodes() = list().map { ExtensionGraph.node(it.content, it.state.enabled) }

    /** EXT-ID: zależności, które nie działają (nie ma ich, są wyłączone albo same czegoś nie mają); bez nich nie ma pobierania ani instalacji. */
    fun lacking(needs: List<ExtensionManifest.Need>): List<ExtensionManifest.Need> = needs.filter { find(it.id)?.active != true }

    /** Usuwa rozszerzenie ze wszystkim, także ze zmianami użytkownika; zintegrowanego nie można usunąć. */
    @Synchronized
    fun remove(id: String): Boolean {
        val p = find(id) ?: return false
        if (p.flags.builtin) return false
        if (!disk.remove(id)) return false
        invalidate()
        return true
    }

    // --- stan i widoki --------------------------------------------------------------------------------------------

    fun setEnabled(id: String, on: Boolean) { if (on || find(id)?.flags?.builtin == false) update(id) { it.copy(enabled = on) } }

    /** Przełącznik narzędzia; włączenie to zgoda na jego obecne skrypty. */
    fun setTool(id: String, name: String, on: Boolean) {
        val hash = find(id)?.content?.hashes?.get(name) ?: return
        update(id) { s -> s.copy(tools = s.tools + (name to (s.tools[name] ?: ExtensionState.Tool()).let { if (on) it.copy(approved = hash, on = true) else it.copy(on = false) })) }
    }

    fun setToolValue(id: String, name: String, key: String, value: Any) {
        if (find(id)?.manifest?.tools?.containsKey(name) != true) return
        update(id) { s -> s.copy(tools = s.tools + (name to (s.tools[name] ?: ExtensionState.Tool()).let { it.copy(values = it.values + (key to value)) })) }
    }

    /** Zmieniony ([data]) albo usunięty (null) motyw rozszerzenia; równy oryginałowi to brak zmian użytkownika. Bez `allowEdit` – bez zmian. */
    fun setTheme(id: String, key: String, data: ThemeJson.Data?) {
        val p = find(id) ?: return
        val original = p.content.themes[key]
        if (original?.allowEdit != true) return
        val same = data != null && sameTheme(p, original, data)
        update(id) { it.copy(themes = if (same) it.themes - key else it.themes + (key to data)) }
    }

    /** Edytor zapisuje czcionki już zamienione na `google:…`/`extension:…`. */
    private fun sameTheme(p: Extension, a: ThemeJson.Data, b: ThemeJson.Data): Boolean {
        fun fonts(d: ThemeJson.Data) = d.fonts.map { ExtensionsEngine.themeFont(p, it) }
        return fonts(a) == fonts(b) && a.background == b.background && a.colors.contentEquals(b.colors) &&
            a.name?.trim().orEmpty() == b.name.orEmpty() && a.author?.trim().orEmpty() == b.author.orEmpty()
    }

    /** Zapis danych warstwy po [SnippetLayers.split]; dane równe oryginałowi („Cofnij”) to brak zmian użytkownika. */
    fun setSnippets(id: String, data: SnippetData) {
        val original = find(id)?.snippets ?: return
        val edited = SnippetChanges.count(original, data) > 0 || original.groups.filterValues { it.isNotEmpty() } != data.groups.filterValues { it.isNotEmpty() }
        update(id) { it.copy(snippets = if (edited) data else null) }
    }

    @Synchronized
    private fun update(id: String, change: (ExtensionState) -> ExtensionState) {
        val p = find(id) ?: return
        disk.save(id, change(p.state))
        invalidate()
    }

    /** Warstwy snippetów działających rozszerzeń, w kolejności [list]. */
    fun layers(): List<SnippetLayers.Layer> = list().filter { it.active }.map { SnippetLayers.Layer(it.id, it.manifest.name, it.state.snippets ?: it.snippets, it.state.replaces) }
}
