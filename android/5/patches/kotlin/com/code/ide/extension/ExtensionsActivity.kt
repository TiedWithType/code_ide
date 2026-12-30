package com.code.ide.extension

import android.app.Activity
import android.app.AlertDialog
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.text.format.Formatter
import android.view.Gravity
import android.view.Menu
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
 * Ustawienia → Rozszerzenia: import ZIP-a, zainstalowane z przełącznikami w grupach według rodzaju, na górze te z aktualizacją;
 * przycisk „i” (albo [EXTRA_ID]) otwiera okno ze szczegółami i aktualizacją.
 * Instalacja: [ExtensionInstallActivity].
 */
class ExtensionsActivity : ExtensionInstallActivity() {
    /** Wiersz z przełącznikiem rozszerzenia: po zmianie odświeżany w miejscu (przebudowa listy ucinała animację przełącznika). */
    private class Toggle(val row: ListRows.Row, val switch: Switch, val info: String)
    private val toggles = HashMap<String, Toggle>()

    /** Rozszerzenie, którego okno otworzyć po wczytaniu listy. */
    private var wanted: String? = null
    private val refresh = CatalogRefresh(this, ::rebuild)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = t("extensions_title")
        if (state == null) wanted = intent.getStringExtra(EXTRA_ID)
        showList()
        // ta sama lista: tylko przełączniki i opisy (przebudowa ucięłaby animację)
        Extensions.watch(this) { if (toggled() == toggles.keys) refreshToggles() else rebuild() }
        if (state == null) refresh.startIfOld()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean { refresh.add(menu); return true }
    override fun onDestroy() { refresh.stop(); super.onDestroy() }

    /** Rozszerzenia z przełącznikiem. */
    private fun toggled() = Extensions.store(this).list().filter { it.flags.canDisable }.mapTo(HashSet()) { it.id }

    override fun rebuild() {
        val ready = catalogsReady()   // lista nie czeka: aktualizacje dochodzą po odczycie spisów
        list.removeAllViews(); toggles.clear()
        overview()
        styleList()
        if (wanted == null || !ready || refresh.running || busy) return   // spis z pamięci może mieć starszą wersję
        Extensions.store(this).find(wanted!!)?.let(::info)
        wanted = null
    }

    // --- lista ------------------------------------------------------------------------------------------------

    private fun overview() {
        val updates = ExtensionRepos.updates(this)
        row("search", t("catalog_title"), when {
            refresh.running -> t("catalog_refreshing")
            refresh.errors.isNotEmpty() -> t("catalog_failed", refresh.errors.size, ExtensionRepos.enabled(this).size)
            else -> t("catalog_summary")
        }) { ExtensionCatalogActivity.open(this) }
        row("download", t("extensions_import"), t(if (busy) "extensions_checking" else "extensions_import_summary")) {
            if (!busy && !pickFile(REQ_IMPORT, ZIP_TYPES)) toast(t("extension_err_read"))
        }
        row("extension_export", t("extension_export_title"), t("extension_export_summary")) { startActivity(Intent(this, ExtensionExportActivity::class.java)) }
        val sort = sortRow("extensionSort", ExtensionSort.INSTALLED, ::rebuild)
        val installed = Extensions.store(this).list().filterNot { it.flags.builtin }   // motyw domyślny to część aplikacji
        if (installed.isEmpty()) { list.addView(ListRows.gap(this)); list.addView(ListRows.note(this, t("extensions_empty"))) }
        val groups = sort.sort(installed) { ExtensionSort.Fields(it.manifest.name, it.manifest.author, it.state.order) }
            .groupBy { if (it.id in updates) "" else ExtensionSort.category(it.flags.types) }
        for (key in listOf("") + ExtensionSort.CATEGORIES) {
            val items = groups[key] ?: continue
            header(if (key.isEmpty()) "catalog_group_updates" else "extensions_$key")
            // nazwa i skrócony opis, reszta w oknie [info]
            for (p in items) extensionRow(p, updates[p.id]?.let { t("catalog_update_to", it.second.version) } ?: p.manifest.description)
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
    private fun extensionRow(p: ExtensionStore.Extension, info: String) {
        val switch = if (p.flags.canDisable) toggle(p) else null
        val end = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ListRows.iconButton(context, "info", t("extensions_info", p.manifest.name)) { info(p) })
            if (switch != null) addView(switch, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(4) })
        }
        val row = ListRows.row(this, icon(p.flags.types), p.manifest.name, reason(p) ?: info, end) { info(p) }
        row.sub.maxLines = 3; row.sub.ellipsize = TextUtils.TruncateAt.END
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

    /** Okno jak [offer] w przeglądarce: wersja, rozmiar, zawartość, zależności i repozytorium, a do tego aktualizacja i usuwanie. */
    private fun info(p: ExtensionStore.Extension) {
        val m = p.manifest
        val found = ExtensionRepos.entries(this, ExtensionRepos.enabled(this)).firstOrNull { it.second.id == p.id }   // null = z pliku ZIP albo bez spisu
        val update = found?.takeIf { it.second.updates(p.newer) }
        val lacking = Extensions.store(this).lacking(m.needs)
        val view = ListRows.dialog(this) {
            fun note(text: String) = addView(ListRows.note(context, text))
            val size = found?.second?.size?.takeIf { it > 0 } ?: p.dir?.walk()?.filter { it.isFile }?.sumOf { it.length() } ?: 0
            addView(ListRows.row(context, icon(p.flags.types), t("extensions_version", m.version),
                listOfNotNull(m.author, size.takeIf { it > 0 }?.let { t("catalog_size", Formatter.formatShortFileSize(context, it)) }).joinToString("\n")).view)
            update?.let { (_, e) -> addView(ListRows.row(context, "update", t("catalog_update_to", e.version), null).view) }
            if (m.description.isNotEmpty()) note(m.description)
            reason(p)?.let(::note)
            update?.let { (_, e) -> if (ExtensionManifest.tooOld(e.minApp)) note(t("extension_err_app", e.minApp)) }
            addView(ListRows.header(context, t("extensions_contents")))
            contents(p)
            if (m.needs.isNotEmpty()) addView(ListRows.header(context, t("extensions_requires")))
            for (n in m.needs) addView(ListRows.row(context, "extension", n.name, if (n in lacking) t(if (Extensions.store(context).find(n.id) != null) "catalog_need_off" else "catalog_need_missing") else null).view)
            found?.let { (r, _) ->
                addView(ListRows.header(context, t("catalog_from")))
                addView(ListRows.row(context, "cloud", r.title(r.address == ExtensionCatalog.DEFAULT), ExtensionCatalog.label(r.address)).view)
            }
        }
        val b = AppUi.title(AlertDialog.Builder(this), m.name).setView(view).setNegativeButton(t("action_bar_close"), null)
        val next = update?.let { (r, e) -> action(r, e) }
        next?.let { (label, run) -> b.setPositiveButton(label) { _, _ -> run() } }
        if (p.flags.canRemove) {   // bez aktualizacji usuwanie jest głównym przyciskiem, z nią – na liście pod strzałką
            val remove = DialogInterface.OnClickListener { _, _ -> confirmRemove(p) }
            if (next == null) b.setPositiveButton(t("extensions_remove_yes"), remove) else b.setNeutralButton(t("extensions_remove_yes"), remove)
            AppUi.destructive(b, if (next == null) DialogInterface.BUTTON_POSITIVE else DialogInterface.BUTTON_NEUTRAL)
        }
        ask(b)
    }

    /** Wiersz na rodzaj z liczbą i nazwami; dotknięcie rozwija pełną listę. */
    private fun LinearLayout.contents(p: ExtensionStore.Extension) {
        val m = p.manifest
        fun kind(type: String, items: List<Pair<String, String?>>, count: Int = items.size) {
            if (items.isEmpty()) return
            var open = false
            lateinit var line: ListRows.Row
            fun show() {
                line.sub.maxLines = if (open) Int.MAX_VALUE else 2
                line.sub.text = if (open) items.joinToString("\n") { (name, sub) -> if (sub.isNullOrEmpty()) name else "$name – $sub" } else items.joinToString { it.first }
            }
            line = ListRows.row(context, typeIcon(type), t("extensions_$type"), " ", Ui.text(context, count.toString(), 16f, false, Ui.secondary(context))) { open = !open; show() }
            line.sub.ellipsize = TextUtils.TruncateAt.END
            show()
            addView(line.view)
        }
        kind("themes", p.themes().keys.map { it to null })
        kind("fonts", m.publicFonts.keys.map { it to null })
        kind("syntax", p.content.modes.map { (name, label) ->
            val g = p.content.globs[name]
            label to listOf(name, g?.first.orEmpty(), g?.second.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · ")
        })
        for ((type, k) in listOf("snippets" to SnippetData.KIND_EMMET, "blocks" to SnippetData.KIND_TEXT)) p.current.let { d ->
            val modes = d.languages(k)
            kind(type, SnippetText.languages(context, modes).map { (mode, label) -> label to SnippetText.summary(context, d.count(mode, k, null), d.sections(mode, k).size) }, d.countKind(k))
        }
        if (m.parts.isNotEmpty()) addView(ListRows.row(context, typeIcon("parts"), t("extensions_parts"), null, Ui.text(context, m.parts.size.toString(), 16f, false, Ui.secondary(context))).view)
        if (!p.complete) addView(ListRows.row(context, "download", t("program_finish"), t(if (m.parts.isEmpty()) "program_update" else "part_update")).view)   // przyciskiem aktualizacji
        else for (tool in m.tools.values) if (tool.program != null && !Programs.ready(context, tool.program)) addView(finishInstall(p, tool, tool.program))
        else addView(ListRows.row(context, "extension", tool.name, ToolViews.summary(context, tool), click = if (!p.active) null else ({
            dialog?.dismiss()
            startActivity(Intent(context, com.code.ide.settings.Preferences::class.java).putExtra(com.code.ide.settings.Preferences.EXTRA_PAGE, com.code.ide.settings.Preferences.TOOLS))
        })).view)
    }

    /** Rozszerzenie bez swojego programu (zainstalowane w starszej wersji aplikacji albo plik zniknął). */
    private fun finishInstall(e: ExtensionStore.Extension, tool: ExtensionTool, p: ExtensionTool.Program): View {
        lateinit var line: ListRows.Row
        line = ListRows.row(this, "download", t("program_finish"), t("program_none", tool.name + " " + p.version, Programs.size(this, p.size))) {
            val shown = dialog
            Programs.download(this, p, e.scripts(tool), { line.sub.text = ToolViews.progress(this, it) }) { problem ->
                if (problem != null) toast(problem)
                if (!isFinishing && !isDestroyed) {
                    rebuild()
                    if (shown === dialog && shown?.isShowing == true) { shown.dismiss(); Extensions.store(this).find(e.id)?.let(::info) }
                }
            }
        }
        return line.view
    }

    private fun confirmRemove(p: ExtensionStore.Extension) {
        dialog = AppUi.confirmDelete(this, t("extensions_remove"),
            p.changes().takeIf { it > 0 }?.let { t("extensions_remove_changes", it) },
            Extensions.store(this).dependents(p.id).takeIf { it.isNotEmpty() }?.let { alsoOff(it) }) {
            if (Extensions.remove(this, p.id)) { toast(t("extensions_removed", p.manifest.name)) } else toast(t("extensions_save_failed"))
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

        /** Lista z otwartym oknem zainstalowanego rozszerzenia [id]. */
        fun details(a: Activity, id: String) = a.startActivity(Intent(a, ExtensionsActivity::class.java).putExtra(EXTRA_ID, id))

        private val ZIP_TYPES = arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
    }
}
