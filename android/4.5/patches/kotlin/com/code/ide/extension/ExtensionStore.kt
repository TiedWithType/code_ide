package com.code.ide.extension

import com.code.ide.emmet.SnippetData
import com.code.ide.emmet.SnippetLayers
import com.code.ide.syntax.CustomModes
import com.code.ide.theme.ThemeJson
import com.code.ide.util.AppLog
import com.code.ide.util.Config
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Magazyn rozszerzeń: `<root>/<id>/content/` (rozpakowany ZIP, nigdy niezmieniany) i `<root>/<id>/state.json` (włączenie, konflikty,
 * zmiany użytkownika). Rozszerzenia zintegrowane ([integrated], z APK) mają na dysku tylko stan. Listy aplikacji są składane z włączonych
 * rozszerzeń na bieżąco, więc usunięcie albo wyłączenie niczego nie musi cofać. Bez `Context` (testy hosta).
 */
class ExtensionStore(private val root: File, private val integrated: List<Integrated>, private val env: ExtensionEnv,
                  private val onChange: () -> Unit = {}, private val log: (String, Throwable) -> Unit = { what, e -> AppLog.e("CodeIDE", what, e) }) {
    /** Extension z APK: treść sprawdzona przy budowaniu, pliki czytane przez [open]. */
    class Integrated(val content: ExtensionContent, val open: (String) -> InputStream)

    /** TOOL-TRUST: skrypty narzędzia działają tylko, gdy użytkownik (albo podpis Code IDE) zgodził się na tę treść ([approved] = [ExtensionContent.hashes]). */
    class ToolState(val approved: String = "", val on: Boolean = false, /** klucz ustawienia → Boolean, id albo lista id */ val values: Map<String, Any> = emptyMap()) {
        fun copy(approved: String = this.approved, on: Boolean = this.on, values: Map<String, Any> = this.values) = ToolState(approved, on, values)
    }

    /** [replaces] – klucze snippetów „Zastąp”; [snippets] i [themes] – zmiany użytkownika (motyw null = usunięty). */
    class State(val enabled: Boolean = true, val order: Int = 0, val replaces: Set<String> = emptySet(), val snippets: SnippetData? = null,
                val themes: Map<String, ThemeJson.Data?> = emptyMap(), val tools: Map<String, ToolState> = emptyMap()) {
        val edited: Boolean get() = snippets != null || themes.isNotEmpty()
        fun copy(enabled: Boolean = this.enabled, order: Int = this.order, replaces: Set<String> = this.replaces, snippets: SnippetData? = this.snippets,
                 themes: Map<String, ThemeJson.Data?> = this.themes, tools: Map<String, ToolState> = this.tools) = State(enabled, order, replaces, snippets, themes, tools)
    }

    /**
     * EXT-FLAGS: wszystko, od czego zależą widoki rozszerzenia, w jednym miejscu: przełącznik ([canDisable], [enabled]), „Usuń” ([canRemove]), powód
     * nieczynnego ([missing]), ikona ([types]). Zmianę ogłasza [Extensions.watch]. [canRemove] i [canDisable] = false może mieć tylko rozszerzenie z APK.
     */
    class Flags(val builtin: Boolean, val enabled: Boolean, val missing: Set<String>, val canDisable: Boolean, val canRemove: Boolean, val types: Set<String>) {
        val active: Boolean get() = enabled && missing.isEmpty()
    }

    /** [missing] – czego brakuje ([lacks]; rozszerzenie włączone, ale nieczynne); [snippets] – oryginał z rozszerzenia. */
    class Extension(val content: ExtensionContent, val state: State, missing: Set<String>, val snippets: SnippetData, val open: (String) -> InputStream,
                 /** katalog z plikami; null – rozszerzenie z APK */ val dir: File? = null) {
        val manifest get() = content.manifest
        val id get() = manifest.id
        /** rozszerzenie z APK: wersja jak w aplikacji, aktualizowany razem z nią */
        val flags = Flags(dir == null, state.enabled, missing, content.manifest.canDisable, dir != null && content.manifest.canRemove, content.types)
        val active get() = flags.active
        /** Czego brakuje: nazwy rozszerzeń i trybów składni. */
        val lacks get() = lacks(manifest, flags.missing)

        /** Skrypty programu [tool] na dysku; puste – instalacja sprzed 4.5 albo plik zniknął. */
        fun scripts(tool: ExtensionTool): List<File> = dir?.let { scripts(it, tool) }.orEmpty()

        /** Programy mają swoje skrypty, a części aplikacji pasują do niej; inaczej rozszerzenie trzeba pobrać jeszcze raz, więc każda wersja w spisie jest [newer]. */
        val complete: Boolean by lazy { manifest.tools.values.all { it.program == null || scripts(it).isNotEmpty() } && manifest.parts.all { it.fits } }
        val newer: String get() = if (complete) manifest.version else "0"

        /** Snippety i bloki po zmianach użytkownika. */
        val current get() = state.snippets ?: snippets

        fun tool(name: String): ToolState = state.tools[name] ?: ToolState()

        /** Treść skryptów jest taka, na jaką była zgoda. */
        fun approved(name: String) = tool(name).approved.let { it.isNotEmpty() && it == content.hashes[name] }

        /** Narzędzie działa: rozszerzenie i narzędzie włączone, zgoda aktualna. */
        fun runs(name: String) = active && tool(name).on && approved(name)

        /** Liczba elementów, które zmienił, dodał albo usunął użytkownik. */
        fun changes(): Int = state.themes.size + differences(snippets, current)

        /** Motywy po zmianach użytkownika; zmienione kolory tylko, gdy motyw można edytować ([moveEdits]). */
        fun themes(): Map<String, ThemeJson.Data> {
            val out = LinkedHashMap<String, ThemeJson.Data>()
            for ((key, d) in content.themes) {
                val user = state.themes[key]
                when {
                    key !in state.themes || user != null && d.canEdit != true -> out[key] = d
                    user != null -> out[key] = user
                }
            }
            return out
        }
    }

    /** Sprawdzone, jeszcze niezainstalowane rozszerzenie: pytania o konflikt, starszą wersję i zmiany użytkownika przed [commit]. */
    class Staged(internal val dir: File, content: ExtensionContent, val previous: Extension?, val conflicts: Set<String>,
                 /** z podpisanego repozytorium Code IDE: narzędzia działają bez pytania */ val trusted: Boolean = false) {
        var content = content
            private set

        /** Pomija czcionki, których nie da się pobrać; false – nic by nie zostało. */
        fun skipFonts(bad: Map<String, ExtensionError>): Boolean {
            content = content.withoutFonts(bad)
            return content.counts.values.sum() > 0
        }

        fun scripts(tool: ExtensionTool): List<File> = scripts(File(dir, CONTENT), tool)

        val downgrade: Boolean get() = previous != null && ExtensionManifest.compareVersions(content.manifest.version, previous.manifest.version) < 0
        val edited: Boolean get() = previous?.state?.edited == true
    }

    private var cache: List<Extension>? = null

    /** Rośnie przy każdej zmianie; po niej listy złożone z rozszerzeń (motywy, snippety) są nieaktualne. */
    @Volatile var generation = 0
        private set

    @Synchronized
    fun invalidate() { cache = null; generation++; onChange() }

    init { recover() }

    /** Przerwana instalacja (zabity proces): niedokończona znika, a odsunięta poprzednia wersja wraca. */
    private fun recover() {
        for (f in root.listFiles().orEmpty()) when {
            f.name.startsWith(TMP) -> f.deleteRecursively()
            f.name.startsWith(OLD) -> {
                val home = File(root, f.name.removePrefix(OLD))
                if (home.exists() || !f.renameTo(home)) f.deleteRecursively()
            }
        }
    }

    /** Wszystkie rozszerzenia: zintegrowane, potem w kolejności instalacji. Uszkodzony katalog jest pomijany, nie kasowany. */
    @Synchronized
    fun list(): List<Extension> {
        cache?.let { return it }
        class Raw(val content: ExtensionContent, val state: State, val data: SnippetData, val open: (String) -> InputStream, val dir: File?)
        val raws = ArrayList<Raw>()
        for (p in integrated) raws.add(Raw(p.content, state(p.content.manifest.id).let { if (p.content.manifest.canDisable) it else it.copy(enabled = true) }, snippets(p.content.manifest, p.open), p.open, null))
        val own = ArrayList<Raw>()
        for (dir in root.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }.orEmpty()) {
            val content = File(dir, CONTENT)
            if (!content.isDirectory) continue
            try {
                val c = readIndex(File(dir, INDEX), content)
                if (c.manifest.id != dir.name || integrated.any { it.content.manifest.id == dir.name }) continue
                val open = { path: String -> File(content, path).inputStream() }
                own.add(Raw(c, state(dir.name), snippets(c.manifest, open), open, content))
            } catch (e: IOException) { log("rozszerzenie: odczyt", e) }
        }
        raws += own.sortedWith(compareBy({ it.state.order }, { it.content.manifest.id }))
        val missing = ExtensionGraph.missing(raws.map { node(it.content, it.state.enabled) }, env.builtinModes)
        return raws.map { Extension(it.content, it.state, missing[it.content.manifest.id].orEmpty(), it.data, it.open, it.dir) }.also { cache = it }
    }

    fun find(id: String): Extension? = list().firstOrNull { it.id == id }

    /** Tryby składni zajęte przez zainstalowane rozszerzenia (także wyłączone) → nazwa rozszerzenia; bez [except] (aktualizacja). */
    fun takenModes(except: String): Map<String, String> =
        list().filter { it.id != except }.flatMap { p -> p.content.modes.keys.map { it to p.manifest.name } }.toMap()

    /** Działające rozszerzenia, które wyłączy usunięcie albo wyłączenie [id]. */
    fun dependents(id: String): List<Extension> {
        val ids = ExtensionGraph.dependents(list().map { node(it.content, it.state.enabled) }, env.builtinModes, id)
        return list().filter { it.id in ids }
    }

    /** Tryby, których będzie brakować instalowanemu rozszerzeniu (zainstaluje się, ale nieczynne). */
    fun missing(staged: Staged): Set<String> = lacks(staged.content.manifest, missing(staged.content)).second

    private fun missing(c: ExtensionContent): Set<String> {
        val id = c.manifest.id
        return ExtensionGraph.missing(list().filter { it.id != id }.map { node(it.content, it.state.enabled) } + node(c, true), env.builtinModes)[id].orEmpty()
    }

    /** Działające rozszerzenia, które wyłączy aktualizacja (nowa wersja nie ma już trybu, z którego korzystają). */
    fun dependents(staged: Staged): List<Extension> {
        val id = staged.content.manifest.id
        val nodes = list().map { node(it.content, it.state.enabled) }
        val after = nodes.map { if (it.id == id) node(staged.content, it.enabled) else it }
        val ids = ExtensionGraph.missing(after, env.builtinModes).keys - ExtensionGraph.missing(nodes, env.builtinModes).keys - id
        return list().filter { it.id in ids }
    }

    private fun node(c: ExtensionContent, enabled: Boolean) = ExtensionGraph.Node(c.manifest.id, enabled, c.modes.keys + ExtensionGraph.key(c.manifest.id),
        c.requires + c.manifest.needs.map { ExtensionGraph.key(it.id) })

    /** EXT-ID: zależności, które nie działają (nie ma ich, są wyłączone albo same czegoś nie mają); bez nich nie ma pobierania ani instalacji. */
    fun lacking(needs: List<ExtensionManifest.Need>): List<ExtensionManifest.Need> = needs.filter { find(it.id)?.active != true }

    // --- instalacja ---------------------------------------------------------------------------------------------

    /** Rozpakowuje i sprawdza ZIP obok zainstalowanych; [own] – własne snippety (do wykrycia konfliktów). Rzuca [ExtensionError]. Bez blokady: trwa długo (wątek w tle). */
    fun stage(zip: InputStream, own: SnippetData, trusted: Boolean = false): Staged {
        root.mkdirs()
        val dir = File(root, TMP + java.lang.Long.toString(System.nanoTime(), 36))
        try {
            val content = ExtensionArchive.unpack(zip, File(dir, CONTENT), env.copy(::takenModes))
            // skrypty programu działają z uprawnieniami aplikacji, nie w izolowanej stronie jak skrypty narzędzi: tylko z podpisu Code IDE
            val programs = content.manifest.tools.values.filter { it.program != null }
            if (!trusted && (programs.isNotEmpty() || content.manifest.parts.isNotEmpty())) throw ExtensionError("program")
            if (!trusted && AppParts.ALL.any { it.id == content.manifest.id }) throw ExtensionError("reserved")   // obcy ZIP nie zajmie miejsca Emmeta ani Pomocy
            if (content.manifest.parts.any { !it.fits }) throw ExtensionError("part")   // nowsza niż aplikacja; działająca zostaje
            if (programs.any { it.scripts.isEmpty() }) throw ExtensionError("manifest_bad", detail = "scripts")
            lacking(content.manifest.needs).takeIf { it.isNotEmpty() }?.let { l -> throw ExtensionError("requires", detail = l.joinToString { it.name }) }
            val id = content.manifest.id
            val incoming = snippets(content.manifest) { File(File(dir, CONTENT), it).inputStream() }
            return Staged(dir, content, find(id), SnippetLayers(own, layers()).conflicts(incoming, except = id), trusted)
        } catch (e: Throwable) { dir.deleteRecursively(); throw e }
    }

    fun cancel(staged: Staged) { staged.dir.deleteRecursively() }

    /** [replace] – „Zastąp” zamiast „Scal”; [keepEdits] – przy aktualizacji zachowuje zmiany użytkownika. */
    @Synchronized
    fun commit(staged: Staged, replace: Boolean, keepEdits: Boolean) {
        val id = staged.content.manifest.id
        val previous = find(id)   // nie staged.previous: między sprawdzeniem a zgodą można go było wyłączyć albo zmienić
        val old = previous?.state
        var state = State(old?.enabled ?: true, old?.order ?: ((list().maxOfOrNull { it.state.order } ?: 0) + 1), if (replace) staged.conflicts else emptySet(),
            tools = tools(staged, old?.tools.orEmpty()))
        if (old != null && keepEdits) {
            val now = snippets(staged.content.manifest) { File(File(staged.dir, CONTENT), it).inputStream() }
            state = state.copy(snippets = old.snippets?.let { rebase(previous.snippets, it, now) },
                themes = old.themes.filterKeys { it in staged.content.themes })
        }
        val home = File(root, id)
        val aside = File(root, OLD + id)
        try {
            File(staged.dir, STATE).writeText(json(state))
            File(staged.dir, INDEX).writeText(index(staged.content))
            aside.deleteRecursively()
            if (home.exists() && !home.renameTo(aside)) throw IOException("rename $id")
            if (!staged.dir.renameTo(home)) { aside.renameTo(home); throw IOException("rename $id") }
            aside.deleteRecursively()
        } finally { staged.dir.deleteRecursively(); invalidate() }
    }

    /** Ustawienia narzędzi zostają zawsze; zgoda na nową treść – tylko z podpisu Code IDE. Wyłączone przez użytkownika zostaje wyłączone. */
    private fun tools(staged: Staged, old: Map<String, ToolState>): Map<String, ToolState> = staged.content.hashes.mapValues { (name, hash) ->
        val was = old[name] ?: ToolState()
        if (staged.trusted) was.copy(approved = hash, on = was.on || was.approved.isEmpty()) else was
    }

    /** Zmiany użytkownika ([edited] względem [base]) przeniesione na nową wersję [now]; wpisy readonly nowej wersji wygrywają. */
    private fun rebase(base: SnippetData, edited: SnippetData, now: SnippetData): SnippetData {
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

    /** Usuwa rozszerzenie ze wszystkim, także ze zmianami użytkownika; zintegrowanego nie można usunąć. */
    @Synchronized
    fun remove(id: String): Boolean {
        val p = find(id) ?: return false
        if (!p.flags.canRemove) return false
        val gone = File(root, TMP + id)   // najpierw zmiana nazwy: przerwane kasowanie nie zostawia połowy rozszerzenia
        val dir = File(root, id)
        if (!dir.renameTo(gone)) return false
        gone.deleteRecursively()
        invalidate()
        return true
    }

    // --- stan i widoki --------------------------------------------------------------------------------------------

    fun setEnabled(id: String, on: Boolean) { if (on || find(id)?.flags?.canDisable == true) update(id) { it.copy(enabled = on) } }

    /** Przełącznik narzędzia; włączenie to zgoda na jego obecne skrypty. */
    fun setTool(id: String, name: String, on: Boolean) {
        val hash = find(id)?.content?.hashes?.get(name) ?: return
        update(id) { s -> s.copy(tools = s.tools + (name to (s.tools[name] ?: ToolState()).let { if (on) it.copy(approved = hash, on = true) else it.copy(on = false) })) }
    }

    fun setToolValue(id: String, name: String, key: String, value: Any) {
        if (find(id)?.manifest?.tools?.containsKey(name) != true) return
        update(id) { s -> s.copy(tools = s.tools + (name to (s.tools[name] ?: ToolState()).let { it.copy(values = it.values + (key to value)) })) }
    }

    /** Zmieniony ([data]) albo usunięty (null) motyw rozszerzenia; równy oryginałowi to brak zmian użytkownika. Bez `canEdit` – bez zmian. */
    fun setTheme(id: String, key: String, data: ThemeJson.Data?) {
        val p = find(id) ?: return
        val original = p.content.themes[key]
        if (original?.canEdit != true) return
        val same = data != null && original != null && sameTheme(p, original, data)
        update(id) { it.copy(themes = if (same) it.themes - key else it.themes + (key to data)) }
    }

    /** Zmienione kolory motywów, których nie można edytować, oddaje [move] (id, motyw, kolory); true = zapisane gdzie indziej, znikają stąd. */
    fun moveEdits(move: (String, String, ThemeJson.Data) -> Boolean) {
        for (p in list()) {
            val moved = p.state.themes.filter { (key, d) -> d != null && p.content.themes[key]?.canEdit != true && move(p.id, key, d) }.keys
            if (moved.isNotEmpty()) update(p.id) { it.copy(themes = it.themes - moved) }
        }
    }

    /** Edytor zapisuje czcionki już zamienione na `google:…`/`extension:…`. */
    private fun sameTheme(p: Extension, a: ThemeJson.Data, b: ThemeJson.Data): Boolean {
        fun fonts(d: ThemeJson.Data) = d.fonts.map { Extensions.themeFont(p, it) }
        return fonts(a) == fonts(b) && a.background == b.background && a.colors.contentEquals(b.colors) &&
            a.name?.trim().orEmpty() == b.name.orEmpty() && a.author?.trim().orEmpty() == b.author.orEmpty()
    }

    /** Zapis danych warstwy po [SnippetLayers.split]; dane równe oryginałowi („Cofnij”) to brak zmian użytkownika. */
    fun setSnippets(id: String, data: SnippetData) {
        val original = find(id)?.snippets ?: return
        val edited = differences(original, data) > 0 || original.groups.filterValues { it.isNotEmpty() } != data.groups.filterValues { it.isNotEmpty() }
        update(id) { it.copy(snippets = if (edited) data else null) }
    }

    @Synchronized
    private fun update(id: String, change: (State) -> State) {
        val p = find(id) ?: return
        val dir = File(root, id).apply { mkdirs() }
        val tmp = File(dir, "$STATE.tmp")
        tmp.writeText(json(change(p.state)))
        if (!tmp.renameTo(File(dir, STATE))) { tmp.delete(); throw IOException("rename $STATE") }
        invalidate()
    }

    /** Warstwy snippetów działających rozszerzeń, w kolejności [list]. */
    fun layers(): List<SnippetLayers.Layer> = list().filter { it.active }.map { SnippetLayers.Layer(it.id, it.manifest.name, it.state.snippets ?: it.snippets, it.state.replaces) }

    private fun snippets(m: ExtensionManifest, open: (String) -> InputStream): SnippetData {
        val out = SnippetData()
        for ((dir, files, kind) in listOf(Triple("snippets", m.snippets, SnippetData.KIND_EMMET), Triple("blocks", m.blocks, SnippetData.KIND_TEXT)))
            for (f in files.values) try {
                out.merge(SnippetData.parse(open("$dir/$f").use { it.readBytes() }.toString(Charsets.UTF_8), kind).data, SnippetData.MERGE_KEEP)
            } catch (e: SnippetData.FormatException) { log("rozszerzenie: snippety", e) }
        return out
    }

    /** Wynik walidacji zapisany przy instalacji: start aplikacji nie parsuje składni ani czcionek od nowa. */
    private fun index(c: ExtensionContent): String = JSONObject().put("modes", JSONObject(c.modes)).put("requires", JSONArray(c.requires.toList()))
        .put("counts", JSONObject(c.counts)).put("skip", JSONArray(c.problems.keys.toList()))
        .put("globs", JSONObject().apply { c.globs.forEach { (k, v) -> put(k, JSONArray(listOf(v.first, v.second))) } }).put("tools", JSONObject(c.hashes)).toString()

    private fun readIndex(f: File, content: File): ExtensionContent = try {
        val o = JSONObject(f.readText())
        val skip = o.optJSONArray("skip") ?: JSONArray()   // brak: instalacja sprzed 3.4.0
        val m = ExtensionManifest.parse(modern(File(content, Config.Extensions.MANIFEST))).without((0 until skip.length()).mapTo(HashSet()) { skip.getString(it) })
        val modes = o.getJSONObject("modes"); val requires = o.getJSONArray("requires"); val counts = o.getJSONObject("counts")
        ExtensionContent(m, m.themes.mapValues { (label, file) -> ThemeJson.parse(File(content, "themes/$file").readText())?.let { ExtensionArchive.knownFonts(label, it, m, env) } ?: throw IOException(file) },
            m.syntax.values.mapNotNull { file -> CustomModes.nameFrom(file)?.let { it to modes.getString(it) } }.toMap(),
            (0 until requires.length()).mapTo(LinkedHashSet()) { requires.getString(it) }, counts.keys().asSequence().associateWith { counts.getInt(it) },
            o.getJSONObject("globs").let { g -> g.keys().asSequence().associateWith { k -> g.getJSONArray(k).let { it.getString(0) to it.getString(1) } } },
            hashes = o.optJSONObject("tools").let { t -> m.tools.keys.associateWith { t?.optString(it).orEmpty() } })
            .let { it.withoutFonts(ExtensionArchive.badFonts(m)) }
    } catch (e: org.json.JSONException) { throw IOException(e) }

    /** EXT-OLD: manifest rozszerzenia zainstalowanego do 3.5.0 w dawnym zapisie (nazwa → plik, lista plików) przepisany raz na listy `{ name, source }`. */
    private fun modern(f: File): String {
        val text = f.readText().removePrefix("\uFEFF")
        val o = JSONObject(text)
        var old = false
        for (field in listOf("themes", "fonts", "syntax", "snippets", "blocks")) {
            val v = o.opt(field)
            val items = if (v is JSONObject) v.keys().asSequence().map { JSONObject().put("name", it).put("source", v.opt(it)) }.toList()
                else if (v is JSONArray && v.opt(0) is String) (0 until v.length()).map { JSONObject().put("source", v.opt(it)) } else continue
            o.put(field, JSONArray(items)); old = true
        }
        if (!old) return text
        val tmp = File(f.path + ".tmp")
        tmp.writeText(o.toString())
        if (!tmp.renameTo(f)) tmp.delete()
        return o.toString()
    }

    private fun state(id: String): State {
        val f = File(File(root, id), STATE)
        if (!f.isFile) return State()
        return try {
            val o = JSONObject(f.readText())
            val r = o.optJSONArray("replaces") ?: JSONArray()
            val themes = LinkedHashMap<String, ThemeJson.Data?>()
            o.optJSONObject("themes")?.let { t ->
                for (k in t.keys()) if (t.isNull(k)) themes[k] = null else ThemeJson.parse(t.getJSONObject(k).toString())?.let { themes[k] = it }
            }
            State(o.optBoolean("enabled", true), o.optInt("order"), (0 until r.length()).mapTo(LinkedHashSet()) { r.getString(it) },
                o.optJSONObject("snippets")?.let { SnippetData.fromStored(it.toString()) }, themes,
                o.optJSONObject("tools")?.let { t -> t.keys().asSequence().associateWith { toolState(t.getJSONObject(it)) } }.orEmpty())
        } catch (e: Exception) {
            log("rozszerzenie: stan", e)
            f.renameTo(File(f.path + ".bad"))   // następny zapis nie nadpisze zmian użytkownika
            State()
        }
    }

    private fun toolState(o: JSONObject): ToolState {
        val v = o.optJSONObject("values") ?: JSONObject()
        return ToolState(o.optString("approved"), o.optBoolean("on"), v.keys().asSequence().associateWith { k ->
            v.get(k).let { if (it is JSONArray) (0 until it.length()).map(it::getString) else it }
        })
    }

    private fun json(s: State): String = JSONObject().put("enabled", s.enabled).put("order", s.order).put("replaces", JSONArray(s.replaces.toList())).apply {
        s.snippets?.let { put("snippets", JSONObject(it.toJson())) }
        if (s.themes.isNotEmpty()) put("themes", JSONObject().also { t ->
            for ((k, d) in s.themes) t.put(k, if (d == null) JSONObject.NULL else JSONObject(ThemeJson.toJson(d)))
        })
        if (s.tools.isNotEmpty()) put("tools", JSONObject().also { o ->
            for ((k, t) in s.tools) o.put(k, JSONObject().put("approved", t.approved).put("on", t.on)
                .put("values", JSONObject().also { v -> t.values.forEach { (key, x) -> v.put(key, if (x is Collection<*>) JSONArray(x) else x) } }))
        })
    }.toString()

    companion object {
        private fun same(a: SnippetData.Entry, b: SnippetData.Entry) = a.body == b.body && a.group == b.group && a.kind == b.kind && a.readonly == b.readonly

        /** Liczba wpisów innych w [b] niż w [a] (zmienionych, dodanych, usuniętych). */
        private fun differences(a: SnippetData, b: SnippetData): Int {
            val keys = LinkedHashSet<Pair<String, String>>()
            for (d in listOf(a, b)) for ((mode, m) in d.snippets) m.keys.forEach { keys.add(mode to it) }
            return keys.count { (mode, k) -> val x = a[mode, k]; val y = b[mode, k]; x == null || y == null || !same(x, y) }
        }

        /** Brakujące wymagania → nazwy rozszerzeń i tryby składni. */
        private fun lacks(m: ExtensionManifest, missing: Set<String>): Pair<List<String>, Set<String>> {
            val needs = m.needs.filter { ExtensionGraph.key(it.id) in missing }
            return needs.map { it.name } to missing - needs.map { ExtensionGraph.key(it.id) }.toSet()
        }

        private fun scripts(content: File, tool: ExtensionTool): List<File> = tool.scripts.map { File(content, "tools/$it") }.takeIf { all -> all.all { it.isFile } }.orEmpty()
        private const val CONTENT = "content"
        private const val STATE = "state.json"
        private const val INDEX = "index.json"
        private const val TMP = ".tmp-"
        private const val OLD = ".old-"
    }
}
