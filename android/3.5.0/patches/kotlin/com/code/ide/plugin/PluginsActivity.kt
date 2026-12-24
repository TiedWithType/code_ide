package com.code.ide.plugin

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import com.code.ide.emmet.EmmetSnippets
import com.code.ide.emmet.SnippetData
import com.code.ide.emmet.SnippetText
import com.code.ide.syntax.CustomModes
import com.code.ide.theme.ThemeFonts
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.CustomFonts
import java.io.IOException

/**
 * Ustawienia → Pluginy: import ZIP-a, lista z przełącznikami; z [EXTRA_ID] – szczegóły jednego pluginu, z [EXTRA_LEGACY] –
 * czcionki i tryby zaimportowane w 2.x (usuwane pojedynczo). Instalacja: [PluginInstallActivity].
 */
class PluginsActivity : PluginInstallActivity() {
    /** Wiersz z przełącznikiem pluginu: po zmianie odświeżany w miejscu (przebudowa listy ucinała animację przełącznika). */
    private class Toggle(val row: ListRows.Row, val switch: Switch, val info: String)
    private val toggles = HashMap<String, Toggle>()

    private val id: String? by lazy { intent.getStringExtra(EXTRA_ID) }
    private val legacy: Boolean by lazy { intent.getBooleanExtra(EXTRA_LEGACY, false) }
    override val installs get() = id == null && !legacy

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = when { legacy -> t("plugin_legacy"); id != null -> Plugins.store(this).find(id!!)?.manifest?.name; else -> t("plugins_title") }
        showList()
        // ta sama lista: tylko przełączniki i opisy (przebudowa ucięłaby animację)
        Plugins.watch(this) { if (id == null && !legacy && toggled() == toggles.keys) refreshToggles() else rebuild() }
    }

    /** Rozszerzenia z przełącznikiem. */
    private fun toggled() = Plugins.store(this).list().filter { it.flags.canDisable }.mapTo(HashSet()) { it.id }

    override fun rebuild() {
        if (!legacy) catalogsReady()   // lista nie czeka: aktualizacje dochodzą po odczycie spisów
        list.removeAllViews(); toggles.clear()
        when {
            legacy -> legacy()
            id != null -> Plugins.store(this).find(id!!)?.let(::details) ?: run { finish(); return }
            else -> overview()
        }
        styleList()
    }

    // --- lista ------------------------------------------------------------------------------------------------

    private fun overview() {
        val updates = PluginRepos.updates(this)
        row("ic_set_search", t("catalog_title"), if (updates.isEmpty()) t("catalog_summary") else t("catalog_updates", updates.size)) { PluginCatalogActivity.open(this) }
        row("ic_set_download", t("plugins_import"), t(if (busy) "plugins_checking" else "plugins_import_summary")) {
            if (!busy && !pickFile(REQ_IMPORT, ZIP_TYPES)) toast(t("plugin_err_read"))
        }
        row("ic_plugin_export", t("plugin_export_title"), t("plugin_export_summary")) { startActivity(Intent(this, PluginExportActivity::class.java)) }
        header("plugins_installed")
        for (p in Plugins.store(this).list()) {
            pluginRow(p, p.manifest.description) {   // jak w przeglądarce: nazwa i opis, reszta w szczegółach
                startActivity(Intent(this, PluginsActivity::class.java).putExtra(EXTRA_ID, p.id))
            }
        }
        val fonts = legacyFonts(); val modes = CustomModes.list(this)
        if (fonts.isNotEmpty() || modes.isNotEmpty())
            row(null, t("plugin_legacy"), listOf("plugin_legacy_fonts" to fonts.size, "plugin_legacy_syntax" to modes.size).filter { it.second > 0 }.joinToString(" · ") { (k, n) -> t(k, n) }) {
                startActivity(Intent(this, PluginsActivity::class.java).putExtra(EXTRA_LEGACY, true))
            }
    }

    /** Dlaczego włączony plugin nie działa; null – działa albo wyłączony ręcznie. */
    private fun reason(p: PluginStore.Plugin): String? = p.flags.missing.takeIf { it.isNotEmpty() }?.let { t("plugins_missing", it.sorted().joinToString()) }

    /** Jedyne miejsce z przełącznikiem; plugin, którego nie da się wyłączyć, ma sam opis. */
    private fun pluginRow(p: PluginStore.Plugin, info: String, click: () -> Unit) {
        val switch = if (p.flags.canDisable) toggle(p) else null
        val row = ListRows.row(this, icon(p.flags.types), p.manifest.name, reason(p) ?: info, switch, click = click)
        if (switch != null) toggles[p.id] = Toggle(row, switch, info)
        list.addView(row.view)
    }

    /** Stan przełączników i opisy według magazynu, bez wymiany widoków. */
    private fun refreshToggles() {
        for (p in Plugins.store(this).list()) toggles[p.id]?.let { r ->
            val sub = reason(p) ?: r.info
            r.row.sub.text = sub
            r.row.sub.visibility = if (sub.isEmpty()) View.GONE else View.VISIBLE
            r.switch.isChecked = p.flags.enabled
        }
    }

    private fun toggle(p: PluginStore.Plugin): Switch = AppUi.switch(this).apply {
        isChecked = p.flags.enabled
        contentDescription = p.manifest.name
        setOnCheckedChangeListener { _, on ->
            val lost = if (on) emptyList() else Plugins.store(context).dependents(p.id)
            if (on == Plugins.store(context).find(p.id)?.flags?.enabled) return@setOnCheckedChangeListener
            if (lost.isEmpty()) setEnabled(p, on)
            else ask(AppUi.title(AlertDialog.Builder(this@PluginsActivity), t("plugins_disable_title", p.manifest.name))
                .setMessage(alsoOff(lost))
                .setPositiveButton(t("plugins_disable")) { _, _ -> setEnabled(p, false) }
                .setNegativeButton(android.R.string.cancel) { d, _ -> d.cancel() }
                .setOnCancelListener { refreshToggles() })
        }
    }

    private fun setEnabled(p: PluginStore.Plugin, on: Boolean) = change({ if (!it) refreshToggles() }) { Plugins.setEnabled(this, p.id, on) }   // udaną ogłasza magazyn

    /** Zmiana zapisywana na dysku; potem [after] dostaje, czy się udała (po błędzie przełącznik wraca). */
    private fun change(after: (Boolean) -> Unit, work: () -> Unit) {
        val ok = try { work(); true } catch (e: IOException) { AppLog.e("CodeIDE", "pluginy", e); toast(t("plugins_save_failed")); false }
        list.post { if (!isFinishing && !isDestroyed) after(ok) }
    }

    // --- szczegóły --------------------------------------------------------------------------------------------

    private fun details(p: PluginStore.Plugin) {
        val m = p.manifest
        row(icon(p.flags.types), t("plugins_version", m.version), m.author + if (p.flags.builtin) " · " + t("plugins_integrated") else "")
        PluginRepos.updates(this)[p.id]?.let { row("ic_sheet_update", t("catalog_update_to", it.version), t("catalog_update_open")) { PluginCatalogActivity.open(this, m.name) } }
        if (m.description.isNotEmpty()) list.addView(ListRows.note(this, m.description))
        reason(p)?.let { list.addView(ListRows.note(this, it)) }
        if (p.flags.canRemove) list.addView(Ui.button(this, t("plugins_remove"), AppUi.BTN_DESTRUCTIVE) { confirmRemove(p) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(14), 0, 0) })
        section("themes", p.themes().keys.map { it to null })
        section("fonts", m.publicFonts.keys.map { it to null })   // skąd są, mówi opis rozszerzenia
        section("syntax", p.content.modes.map { (name, label) ->
            val g = p.content.globs[name]
            label to listOf(name, g?.first.orEmpty(), g?.second.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · ")
        })
        snippets("snippets", p.current, SnippetData.KIND_EMMET, m.snippets)
        snippets("blocks", p.current, SnippetData.KIND_TEXT, m.blocks)
    }

    private fun section(type: String, items: List<Pair<String, String?>>, note: String = "") {
        if (items.isEmpty()) return
        header("plugins_$type")
        if (note.isNotEmpty()) list.addView(ListRows.note(this, note))
        for ((name, sub) in items) row(typeIcon(type), name, sub)
    }

    /** Jeden wiersz na język z liczbą wpisów; nad nimi nazwy, które autor nadał plikom [files]. */
    private fun snippets(type: String, d: SnippetData, kind: String, files: Map<String, String>) = section(type,
        SnippetText.languages(this, d.languages(kind)).map { (mode, label) -> label to SnippetText.summary(this, d.count(mode, kind, null), d.sections(mode, kind).size) }, files.filter { (name, file) -> name != file }.keys.joinToString(" · "))

    private fun confirmRemove(p: PluginStore.Plugin) {
        dialog = AppUi.confirmDelete(this, t("plugins_remove"),
            p.changes().takeIf { it > 0 }?.let { t("plugins_remove_changes", it) },
            Plugins.store(this).dependents(p.id).takeIf { it.isNotEmpty() }?.let { alsoOff(it) }) {
            if (Plugins.remove(this, p.id)) { toast(t("plugins_removed", p.manifest.name)); finish() } else toast(t("plugins_save_failed"))
        }
    }

    // --- zaimportowane w 2.x ----------------------------------------------------------------------------------

    /** Czcionki należące do motywu znikają razem z nim, więc tu ich nie ma. */
    private fun legacyFonts(): List<String> { val owned = ThemeFonts.allOwned(this); return CustomFonts.list(this).filter { it !in owned } }

    private fun legacy() {
        val fonts = legacyFonts(); val modes = CustomModes.list(this)
        if (fonts.isEmpty() && modes.isEmpty()) { finish(); return }
        if (fonts.isNotEmpty()) header("plugins_fonts")
        for (f in fonts) row(null, CustomFonts.label(f), f, removeButton(CustomFonts.label(f), emptyList()) { CustomFonts.remove(this, f) })
        if (modes.isNotEmpty()) header("plugins_syntax")
        for (e in modes) row(null, e.label, listOf(e.name, e.glob, e.firstLine).filter { it.isNotEmpty() }.joinToString(" · "),
            removeButton(e.label, Plugins.store(this).dependentsOnLegacy(e.name)) { CustomModes.remove(this, e.name) })
    }

    private fun removeButton(name: String, lost: List<PluginStore.Plugin>, remove: () -> Unit) =
        ListRows.iconButton(this, "ic_assist_close", t("plugins_item_remove_title", name)) {
            dialog = AppUi.confirmDelete(this, t("plugins_remove_yes"), if (lost.isEmpty()) null else alsoOff(lost)) { change({ rebuild() }, remove) }
        }

    override fun onPicked(request: Int, uri: Uri) {
        if (request != REQ_IMPORT || busy) return
        stage(null) { app, _ ->
            val stream = try { app.contentResolver.openInputStream(uri) } catch (e: Exception) { null } ?: throw PluginError("read")
            stream.use { Plugins.store(app).stage(it, EmmetSnippets.load(app)) }
        }
    }

    companion object {
        private const val EXTRA_ID = "com.code.ide.plugin.id"
        private const val EXTRA_LEGACY = "com.code.ide.plugin.legacy"
        private const val REQ_IMPORT = 1
        private val ZIP_TYPES = arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
    }
}
