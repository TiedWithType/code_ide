package com.code.ide.extension

import com.code.ide.emmet.SnippetData
import com.code.ide.syntax.CustomModes
import com.code.ide.theme.ThemeJson
import com.code.ide.util.Config
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Pliki rozszerzeń: `<root>/<id>/content/` (rozpakowany ZIP, nigdy niezmieniany), `index.json` (wynik walidacji) i `state.json`
 * ([ExtensionState]). Zamiana całego katalogu idzie przez zmianę nazwy, więc przerwana nie zostawia połowy rozszerzenia ([recover]).
 */
internal class ExtensionDisk(private val root: File, private val env: ExtensionEnv, private val log: (String, Throwable) -> Unit) {
    /** Zainstalowane rozszerzenie: katalog z plikami i jego sprawdzona treść. */
    class Installed(val dir: File, val content: ExtensionContent)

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

    /** Uszkodzony katalog jest pomijany, nie kasowany. */
    fun installed(): List<Installed> = root.listFiles { f -> f.isDirectory && !f.name.startsWith(".") && File(f, CONTENT).isDirectory }.orEmpty().mapNotNull { dir ->
        val content = File(dir, CONTENT)
        try { Installed(content, readIndex(File(dir, INDEX), content)).takeIf { it.content.manifest.id == dir.name } } catch (e: IOException) { log("rozszerzenie: odczyt", e); null }
    }

    /** Pusty katalog na rozpakowanie obok zainstalowanych. */
    fun temporary(): File { root.mkdirs(); return File(root, TMP + java.lang.Long.toString(System.nanoTime(), 36)) }

    /** Sprawdzone rozszerzenie z [dir] zajmuje miejsce [id]; po błędzie poprzednie wraca. [dir] znika zawsze. */
    fun install(id: String, dir: File, content: ExtensionContent, state: ExtensionState) {
        val home = File(root, id)
        val aside = File(root, OLD + id)
        try {
            File(dir, STATE).writeText(state.toJson())
            File(dir, INDEX).writeText(index(content))
            aside.deleteRecursively()
            if (home.exists() && !home.renameTo(aside)) throw IOException("rename $id")
            if (!dir.renameTo(home)) { aside.renameTo(home); throw IOException("rename $id") }
            aside.deleteRecursively()
        } finally { dir.deleteRecursively() }
    }

    /** Najpierw zmiana nazwy: przerwane kasowanie nie zostawia połowy rozszerzenia. */
    fun remove(id: String): Boolean {
        val gone = File(root, TMP + id)
        if (!File(root, id).renameTo(gone)) return false
        gone.deleteRecursively()
        return true
    }

    fun snippets(m: ExtensionManifest, open: (String) -> InputStream): SnippetData {
        val out = SnippetData()
        for ((dir, files, kind) in listOf(Triple("snippets", m.snippets, SnippetData.KIND_EMMET), Triple("blocks", m.blocks, SnippetData.KIND_TEXT)))
            for (f in files.values) try {
                out.merge(SnippetData.parse(open("$dir/$f").use { it.readBytes() }.toString(Charsets.UTF_8), kind).data, SnippetData.MERGE_KEEP)
            } catch (e: SnippetData.FormatException) { log("rozszerzenie: snippety", e) }
        return out
    }

    fun state(id: String): ExtensionState {
        val f = File(File(root, id), STATE)
        if (!f.isFile) return ExtensionState()
        return try {
            ExtensionState.parse(f.readText())
        } catch (e: Exception) {
            log("rozszerzenie: stan", e)
            f.renameTo(File(f.path + ".bad"))   // następny zapis nie nadpisze zmian użytkownika
            ExtensionState()
        }
    }

    fun save(id: String, state: ExtensionState) {
        val dir = File(root, id).apply { mkdirs() }
        val tmp = File(dir, "$STATE.tmp")
        tmp.writeText(state.toJson())
        if (!tmp.renameTo(File(dir, STATE))) { tmp.delete(); throw IOException("rename $STATE") }
    }

    /** Wynik walidacji zapisany przy instalacji: start aplikacji nie parsuje składni ani czcionek od nowa. */
    private fun index(c: ExtensionContent): String = JSONObject().put("modes", JSONObject(c.modes)).put("requires", JSONArray(c.requires.toList()))
        .put("counts", JSONObject(c.counts)).put("skip", JSONArray(c.problems.keys.toList()))
        .put("globs", JSONObject().apply { c.globs.forEach { (k, v) -> put(k, JSONArray(listOf(v.first, v.second))) } }).put("tools", JSONObject(c.hashes)).toString()

    private fun readIndex(f: File, content: File): ExtensionContent = try {
        val o = JSONObject(f.readText())
        val skip = o.getJSONArray("skip")
        val m = ExtensionManifest.parse(File(content, Config.Extensions.MANIFEST).readText()).without((0 until skip.length()).mapTo(HashSet()) { skip.getString(it) })
        val modes = o.getJSONObject("modes"); val requires = o.getJSONArray("requires"); val counts = o.getJSONObject("counts")
        ExtensionContent(m, m.themes.mapValues { (label, file) -> ThemeJson.parse(File(content, "themes/$file").readText())?.let { ExtensionCheck.knownFonts(label, it, m, env) } ?: throw IOException(file) },
            m.syntax.values.mapNotNull { file -> CustomModes.nameFrom(file)?.let { it to modes.getString(it) } }.toMap(),
            (0 until requires.length()).mapTo(LinkedHashSet()) { requires.getString(it) }, counts.keys().asSequence().associateWith { counts.getInt(it) },
            o.getJSONObject("globs").let { g -> g.keys().asSequence().associateWith { k -> g.getJSONArray(k).let { it.getString(0) to it.getString(1) } } },
            hashes = o.optJSONObject("tools").let { t -> m.tools.keys.associateWith { t?.optString(it).orEmpty() } })
            .let { it.withoutFonts(ExtensionCheck.badFonts(m)) }
    } catch (e: org.json.JSONException) { throw IOException(e) }

    companion object {
        const val CONTENT = "content"
        private const val STATE = "state.json"
        private const val INDEX = "index.json"
        private const val TMP = ".tmp-"
        private const val OLD = ".old-"
    }
}
