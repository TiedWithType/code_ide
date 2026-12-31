package com.code.ide.extension

import com.code.ide.emmet.SnippetData
import com.code.ide.emmet.SnippetLayers
import java.io.File
import java.io.InputStream

/** Instalacja i aktualizacja: [stage] rozpakowuje i sprawdza obok zainstalowanych, a [commit] (po zgodzie użytkownika) podmienia wersję w [store]. */
class ExtensionInstaller internal constructor(private val store: ExtensionStore, private val disk: ExtensionDisk, private val env: ExtensionEnv) {
    /** Rozpakowuje i sprawdza ZIP obok zainstalowanych; [own] – własne snippety (do wykrycia konfliktów). Rzuca [ExtensionError]. Bez blokady: trwa długo (wątek w tle). */
    fun stage(zip: InputStream, own: SnippetData, trusted: Boolean = false): StagedExtension = stage(ExtensionArchive.zip(zip), own, trusted)

    fun stage(entries: ExtensionArchive.Entries, own: SnippetData, trusted: Boolean): StagedExtension {
        val dir = disk.temporary()
        try {
            val content = ExtensionArchive.unpack(entries, File(dir, ExtensionDisk.CONTENT), env.copy(store::takenModes))
            // skrypty programu działają z uprawnieniami aplikacji, nie w izolowanej stronie jak skrypty narzędzi: tylko z podpisu Code IDE
            val programs = content.manifest.tools.values.filter { it.program != null }
            if (!trusted && (programs.isNotEmpty() || content.manifest.parts.isNotEmpty())) throw ExtensionError("program")
            if (!trusted && AppParts.ALL.any { it.id == content.manifest.id }) throw ExtensionError("reserved")   // obcy ZIP nie zajmie miejsca Emmeta ani Pomocy
            if (content.manifest.parts.any { !it.fits }) throw ExtensionError("part")   // nowsza niż aplikacja; działająca zostaje
            if (programs.any { it.scripts.isEmpty() }) throw ExtensionError("manifest_bad", detail = "scripts")
            store.lacking(content.manifest.needs).takeIf { it.isNotEmpty() }?.let { l -> throw ExtensionError("requires", detail = l.joinToString { it.name }) }
            val id = content.manifest.id
            val incoming = disk.snippets(content.manifest) { File(File(dir, ExtensionDisk.CONTENT), it).inputStream() }
            return StagedExtension(dir, content, store.find(id), SnippetLayers(own, store.layers()).conflicts(incoming, except = id), trusted)
        } catch (e: Throwable) { dir.deleteRecursively(); throw e }
    }

    fun cancel(staged: StagedExtension) { staged.dir.deleteRecursively() }

    /** [replace] – „Zastąp” zamiast „Scal”; [keepEdits] – przy aktualizacji zachowuje zmiany użytkownika. */
    fun commit(staged: StagedExtension, replace: Boolean, keepEdits: Boolean) = synchronized(store) {
        val id = staged.content.manifest.id
        val previous = store.find(id)   // nie staged.previous: między sprawdzeniem a zgodą można go było wyłączyć albo zmienić
        val old = previous?.state
        var state = ExtensionState(old?.enabled ?: true, old?.order ?: ((store.list().maxOfOrNull { it.state.order } ?: 0) + 1), if (replace) staged.conflicts else emptySet(),
            tools = tools(staged, old?.tools.orEmpty()), signed = staged.trusted)
        if (old != null && keepEdits) {
            val now = disk.snippets(staged.content.manifest) { File(File(staged.dir, ExtensionDisk.CONTENT), it).inputStream() }
            state = state.copy(snippets = old.snippets?.let { SnippetChanges.rebase(previous.snippets, it, now) },
                themes = old.themes.filterKeys { it in staged.content.themes })
        }
        try { disk.install(id, staged.dir, staged.content, state) } finally { store.invalidate() }
    }

    /** Ustawienia narzędzi zostają zawsze; zgoda na nową treść – tylko z podpisu Code IDE. Wyłączone przez użytkownika zostaje wyłączone. */
    private fun tools(staged: StagedExtension, old: Map<String, ExtensionState.Tool>): Map<String, ExtensionState.Tool> = staged.content.hashes.mapValues { (name, hash) ->
        val was = old[name] ?: ExtensionState.Tool()
        if (staged.trusted) was.copy(approved = hash, on = was.on || was.approved.isEmpty()) else was
    }
}
