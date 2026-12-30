package com.code.ide.extension

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.format.Formatter
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import com.code.ide.emmet.EmmetSnippets
import com.code.ide.emmet.SnippetData
import com.code.ide.emmet.SnippetText
import com.code.ide.tools.Programs
import com.code.ide.tools.ToolViews
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import java.io.IOException

/**
 * Ustawienia → Rozszerzenia: import ZIP-a, lista z przełącznikami; z [EXTRA_ID] – szczegóły jednego rozszerzenia.
 * Instalacja: [ExtensionInstallActivity].
 */
class ExtensionsActivity : ExtensionInstallActivity() {
    /** Wiersz z przełącznikiem rozszerzenia: po zmianie odświeżany w miejscu (przebudowa listy ucinała animację przełącznika). */
    private class Toggle(val row: ListRows.Row, val switch: Switch, val info: String)
    private val toggles = HashMap<String, Toggle>()

    private val id: String? by lazy { intent.getStringExtra(EXTRA_ID) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = if (id != null) Extensions.store(this).find(id!!)?.manifest?.name else t("extensions_title")
        showList()
        // ta sama lista: tylko przełączniki i opisy (przebudowa ucięłaby animację)
        Extensions.watch(this) { if (id == null && toggled() == toggles.keys) refreshToggles() else rebuild() }
    }

    /** Rozszerzenia z przełącznikiem. */
    private fun toggled() = Extensions.store(this).list().filter { it.flags.canDisable }.mapTo(HashSet()) { it.id }

    override fun rebuild() {
        catalogsReady()   // lista nie czeka: aktualizacje dochodzą po odczycie spisów
        list.removeAllViews(); toggles.clear()
        if (id != null) Extensions.store(this).find(id!!)?.let(::details) ?: run { finish(); return }
        else overview()
        styleList()
    }

    // --- lista ------------------------------------------------------------------------------------------------

    private fun overview() {
        val updates = ExtensionRepos.updates(this)
        row("search", t("catalog_title"), if (updates.isEmpty()) t("catalog_summary") else t("catalog_updates", updates.size)) { ExtensionCatalogActivity.open(this) }
        row("download", t("extensions_import"), t(if (busy) "extensions_checking" else "extensions_import_summary")) {
            if (!busy && !pickFile(REQ_IMPORT, ZIP_TYPES)) toast(t("extension_err_read"))
        }
        row("extension_export", t("extension_export_title"), t("extension_export_summary")) { startActivity(Intent(this, ExtensionExportActivity::class.java)) }
        val sort = sortRow("extensionSort", ExtensionSort.INSTALLED, ::rebuild)
        val installed = Extensions.store(this).list().filterNot { it.flags.builtin }   // motyw domyślny to część aplikacji
        if (installed.isEmpty()) header("extensions_installed")
        if (installed.isEmpty()) list.addView(ListRows.note(this, t("extensions_empty")))
        val sorted = sort.sort(installed) { ExtensionSort.Fields(it.manifest.name, it.manifest.author, it.state.order) }
        for ((c, items) in ExtensionSort.categories(sorted) { it.flags.types }) {
            header(category(c))
            for (p in items) extensionRow(p, p.manifest.description) { open(this, p.id) }   // jak w przeglądarce: nazwa i opis, reszta w szczegółach
        }
    }

    /** Dlaczego włączone rozszerzenie nie działa; null – działa albo wyłączony ręcznie. */
    private fun reason(p: ExtensionStore.Extension): String? = p.lacks.let { (extensions, modes) -> when {
        extensions.isNotEmpty() -> t("extensions_needs", extensions.joinToString())
        modes.isNotEmpty() -> t("extensions_missing", modes.sorted().joinToString())
        else -> null
    } }
        ?: t("program_missing").takeIf { p.manifest.tools.values.any { it.program != null && (!p.complete || !Programs.ready(this, it.program)) } }

    /** Jedyne miejsce z przełącznikiem; rozszerzenie, którego nie da się wyłączyć, ma sam opis. */
    private fun extensionRow(p: ExtensionStore.Extension, info: String, click: () -> Unit) {
        val switch = if (p.flags.canDisable) toggle(p) else null
        val row = ListRows.row(this, icon(p.flags.types), p.manifest.name, reason(p) ?: info, switch, click = click)
        if (switch != null) toggles[p.id] = Toggle(row, switch, info)
        list.addView(row.view)
    }

    /** Stan przełączników i opisy według magazynu, bez wymiany widoków. */
    private fun refreshToggles() {
        for (p in Extensions.store(this).list()) toggles[p.id]?.let { r ->
            val sub = reason(p) ?: r.info
            r.row.sub.text = sub
            r.row.sub.visibility = if (sub.isEmpty()) View.GONE else View.VISIBLE
            r.switch.isChecked = p.flags.enabled
        }
    }

    private fun toggle(p: ExtensionStore.Extension): Switch = AppUi.switch(this).apply {
        isChecked = p.flags.enabled
        contentDescription = p.manifest.name
        setOnCheckedChangeListener { _, on ->
            val lost = if (on) emptyList() else Extensions.store(context).dependents(p.id)
            if (on == Extensions.store(context).find(p.id)?.flags?.enabled) return@setOnCheckedChangeListener
            if (lost.isEmpty()) setEnabled(p, on)
            else ask(AppUi.title(AlertDialog.Builder(this@ExtensionsActivity), t("extensions_disable_title", p.manifest.name))
                .setMessage(alsoOff(lost))
                .setPositiveButton(t("extensions_disable")) { _, _ -> setEnabled(p, false) }
                .setNegativeButton(android.R.string.cancel) { d, _ -> d.cancel() }
                .setOnCancelListener { refreshToggles() })
        }
    }

    private fun setEnabled(p: ExtensionStore.Extension, on: Boolean) = change({ if (!it) refreshToggles() }) { Extensions.setEnabled(this, p.id, on) }   // udaną ogłasza magazyn

    /** Zmiana zapisywana na dysku; potem [after] dostaje, czy się udała (po błędzie przełącznik wraca). */
    private fun change(after: (Boolean) -> Unit, work: () -> Unit) {
        val ok = try { work(); true } catch (e: IOException) { AppLog.e("CodeIDE", "extensions", e); toast(t("extensions_save_failed")); false }
        list.post { if (!isFinishing && !isDestroyed) after(ok) }
    }

    // --- szczegóły --------------------------------------------------------------------------------------------

    private fun details(p: ExtensionStore.Extension) {
        val m = p.manifest
        val fresh = newer(p)
        val newer = fresh?.second?.takeIf { p.complete }
        val source = fresh ?: ExtensionRepos.entries(this, ExtensionRepos.all(this)).firstOrNull { (_, e) -> e.id == p.id && (!e.official || p.state.signed) }
        val size = source?.second?.size?.takeIf { it > 0 } ?: p.size()   // jak w przeglądarce: do pobrania
        list.addView(ListRows.row(this, icon(p.flags.types), t("extensions_version", m.version + newer?.let { " → " + it.version }.orEmpty()), listOfNotNull(m.author,
            size.takeIf { it > 0 }?.let { t("catalog_size", Formatter.formatShortFileSize(this, it)) },
            source?.first?.let { t("extensions_from", it.title(it.address == ExtensionCatalog.DEFAULT)) }).joinToString("\n"),
            newer?.let { Ui.button(this, t("extensions_update"), AppUi.BTN_PRIMARY) { update(p) } }).view)
        if (m.needs.isNotEmpty()) row("extension", t("extensions_requires"), m.needs.joinToString { it.name })
        if (m.description.isNotEmpty()) list.addView(ListRows.note(this, m.description))
        reason(p)?.let { list.addView(ListRows.note(this, it)) }
        if (p.flags.canRemove) list.addView(Ui.button(this, t("extensions_remove"), AppUi.BTN_DESTRUCTIVE) { confirmRemove(p) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(14), 0, 0) })
        section("themes", p.themes().keys.map { it to null })
        section("fonts", m.publicFonts.keys.map { it to null })   // skąd są, mówi opis rozszerzenia
        section("syntax", p.content.modes.map { (name, label) ->
            val g = p.content.globs[name]
            label to listOf(name, g?.first.orEmpty(), g?.second.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · ")
        })
        if (m.tools.isNotEmpty()) header("extensions_tools")
        if (!p.complete) row("download", t("program_finish"), t(if (m.parts.isEmpty()) "program_update" else "part_update")) { update(p) }
        else for (tool in m.tools.values) if (tool.program != null && !Programs.ready(this, tool.program)) finishInstall(p, tool, tool.program)
        else row("extension", tool.name, ToolViews.summary(this, tool)) {
            if (p.active) startActivity(Intent(this, com.code.ide.settings.Preferences::class.java).putExtra(com.code.ide.settings.Preferences.EXTRA_PAGE, com.code.ide.settings.Preferences.TOOLS))
        }
        snippets("snippets", p.current, SnippetData.KIND_EMMET)
        snippets("blocks", p.current, SnippetData.KIND_TEXT)
    }

    /** Nowsza wersja i jej repozytorium: to samo widać w szczegółach i to samo się pobiera. */
    private fun newer(p: ExtensionStore.Extension) = ExtensionRepos.entries(this, ExtensionRepos.enabled(this)).firstOrNull { it.second.id == p.id && it.second.updates(p.newer) }

    /** Pobiera nowszą wersję ze spisu; gdy najpierw potrzebna jest nowsza aplikacja albo inne rozszerzenie, prowadzi do nich. */
    private fun update(p: ExtensionStore.Extension) {
        if (busy) return
        val (r, e) = newer(p) ?: return ExtensionCatalogActivity.open(this)   // spis niepobrany: przeglądarka go odświeży
        val need = Extensions.store(this).lacking(e.needs).firstOrNull()
        val (text, button, go) = when {
            ExtensionManifest.tooOld(e.minApp) -> Triple(t("extension_err_app", e.minApp), t("update_check_now"), ::updateApp)
            need != null -> Triple(t("extensions_requires") + ": " + need.name, t("catalog_need_open", need.name), { ExtensionCatalogActivity.open(this, id = need.id) })
            else -> return download(r, e)
        }
        ask(AppUi.title(AlertDialog.Builder(this), e.name).setMessage(text).setPositiveButton(button) { _, _ -> go() }.setNegativeButton(t("generic_cancel"), null))
    }

    /** Rozszerzenie bez swojego programu (zainstalowane w starszej wersji aplikacji albo plik zniknął). */
    private fun finishInstall(e: ExtensionStore.Extension, tool: ExtensionTool, p: ExtensionTool.Program) {
        lateinit var line: ListRows.Row
        line = row("download", t("program_finish"), t("program_none", tool.name + " " + p.version, Programs.size(this, p.size))) {
            Programs.download(this, p, e.scripts(tool), { line.sub.text = ToolViews.progress(this, it) }) { problem ->
                if (problem != null) toast(problem)
                if (!isFinishing && !isDestroyed) rebuild()
            }
        }
    }

    private fun section(type: String, items: List<Pair<String, String?>>) {
        if (items.isEmpty()) return
        header("extensions_$type")
        for ((name, sub) in items) row(typeIcon(type), name, sub)
    }

    /** Jeden wiersz na język z liczbą wpisów. */
    private fun snippets(type: String, d: SnippetData, kind: String) = section(type,
        SnippetText.languages(this, d.languages(kind)).map { (mode, label) -> label to SnippetText.summary(this, d.count(mode, kind, null), d.sections(mode, kind).size) })

    private fun confirmRemove(p: ExtensionStore.Extension) {
        dialog = AppUi.confirmDelete(this, t("extensions_remove"),
            p.changes().takeIf { it > 0 }?.let { t("extensions_remove_changes", it) },
            Extensions.store(this).dependents(p.id).takeIf { it.isNotEmpty() }?.let { alsoOff(it) }) {
            if (Extensions.remove(this, p.id)) { toast(t("extensions_removed", p.manifest.name)); finish() } else toast(t("extensions_save_failed"))
        }
    }

    override fun onPicked(request: Int, uri: Uri) {
        if (request != REQ_IMPORT || busy) return
        stage(null) { app, _ ->
            val stream = try { app.contentResolver.openInputStream(uri) } catch (e: Exception) { null } ?: throw ExtensionError("read")
            stream.use { Extensions.store(app).stage(it, EmmetSnippets.load(app)) }
        }
    }

    companion object {
        private const val EXTRA_ID = "com.code.ide.extension.id"
        private const val REQ_IMPORT = 1

        /** Okno zainstalowanego rozszerzenia [id]. */
        fun open(a: Activity, id: String) = a.startActivity(Intent(a, ExtensionsActivity::class.java).putExtra(EXTRA_ID, id))
        private val ZIP_TYPES = arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
    }
}
