package com.code.ide.extension

import com.code.ide.emmet.SnippetData
import com.code.ide.theme.ThemeJson
import java.io.File
import java.io.InputStream

/** Rozszerzenie z APK: treść sprawdzona przy budowaniu, pliki czytane przez [open]. */
class IntegratedExtension(val content: ExtensionContent, val open: (String) -> InputStream)


/**
 * EXT-FLAGS: wszystko, od czego zależą widoki rozszerzenia, w jednym miejscu: [builtin] – z APK, więc bez przełącznika i „Usuń”, [enabled], powód
 * nieczynnego ([missing]), ikona ([types]). Zmianę ogłasza [ExtensionsEngine.watch].
 */
class ExtensionFlags(val builtin: Boolean, val enabled: Boolean, val missing: Set<String>, val types: Set<String>) {
    val active: Boolean get() = enabled && missing.isEmpty()
}

/** [missing] – czego brakuje ([lacks]; rozszerzenie włączone, ale nieczynne); [snippets] – oryginał z rozszerzenia. */
class Extension(val content: ExtensionContent, val state: ExtensionState, missing: Set<String>, val snippets: SnippetData, val open: (String) -> InputStream,
             /** katalog z plikami; null – rozszerzenie z APK */ val dir: File? = null) {
    val manifest get() = content.manifest
    val id get() = manifest.id
    /** rozszerzenie z APK: wersja jak w aplikacji, aktualizowany razem z nią */
    val flags = ExtensionFlags(dir == null, state.enabled, missing, content.types)
    val active get() = flags.active
    /** Czego brakuje: nazwy rozszerzeń i trybów składni. */
    val lacks get() = ExtensionGraph.lacks(manifest, flags.missing)

    /** Skrypty programu [tool] na dysku; puste – instalacja sprzed 4.5 albo plik zniknął. */
    fun scripts(tool: ExtensionTool): List<File> = dir?.let { tool.scriptsIn(it) }.orEmpty()

    /** Programy mają swoje skrypty, a części aplikacji pasują do niej; inaczej rozszerzenie trzeba pobrać jeszcze raz, więc każda wersja w spisie jest [newer]. */
    val complete: Boolean by lazy { manifest.tools.values.all { it.program == null || scripts(it).isNotEmpty() } && manifest.parts.all { it.fits } }
    val newer: String get() = if (complete) manifest.version else "0"

    /** Miejsce na dysku, z programami narzędzi; 0 – rozszerzenie z APK. */
    fun size(): Long = if (dir == null) 0 else dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } + manifest.tools.values.sumOf { it.program?.size ?: 0 }

    /** Snippety i bloki po zmianach użytkownika. */
    val current get() = state.snippets ?: snippets

    fun tool(name: String): ExtensionState.Tool = state.tools[name] ?: ExtensionState.Tool()

    /** Treść skryptów jest taka, na jaką była zgoda. */
    fun approved(name: String) = tool(name).approved.let { it.isNotEmpty() && it == content.hashes[name] }

    /** Narzędzie działa: rozszerzenie i narzędzie włączone, zgoda aktualna. */
    fun runs(name: String) = active && tool(name).on && approved(name)

    /** Liczba elementów, które zmienił, dodał albo usunął użytkownik. */
    fun changes(): Int = state.themes.size + SnippetChanges.count(snippets, current)

    /** Motywy po zmianach użytkownika; zmienione kolory tylko, gdy motyw można edytować. */
    fun themes(): Map<String, ThemeJson.Data> {
        val out = LinkedHashMap<String, ThemeJson.Data>()
        for ((key, d) in content.themes) {
            val user = state.themes[key]
            when {
                key !in state.themes || user != null && d.allowEdit != true -> out[key] = d
                user != null -> out[key] = user
            }
        }
        return out
    }
}

/** Sprawdzone, jeszcze niezainstalowane rozszerzenie: pytania o konflikt, starszą wersję i zmiany użytkownika przed [ExtensionInstaller.commit]. */
class StagedExtension(internal val dir: File, content: ExtensionContent, val previous: Extension?, val conflicts: Set<String>,
             /** z podpisanego repozytorium Code IDE: narzędzia działają bez pytania */ val trusted: Boolean = false) {
    var content = content
        private set

    /** Pomija czcionki, których nie da się pobrać; false – nic by nie zostało. */
    fun skipFonts(bad: Map<String, ExtensionError>): Boolean {
        content = content.withoutFonts(bad)
        return content.counts.values.sum() > 0
    }

    fun scripts(tool: ExtensionTool): List<File> = tool.scriptsIn(File(dir, ExtensionDisk.CONTENT))

    val downgrade: Boolean get() = previous != null && ExtensionManifest.compareVersions(content.manifest.version, previous.manifest.version) < 0
    val edited: Boolean get() = previous?.state?.edited == true
    /** Plik bez podpisu zastąpi rozszerzenie z podpisem: nazwę i autora może podać każdy. */
    val unsigns: Boolean get() = !trusted && previous?.state?.signed == true
}
