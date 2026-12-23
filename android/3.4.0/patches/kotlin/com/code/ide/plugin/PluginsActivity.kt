package com.code.ide.plugin

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import com.code.ide.emmet.EmmetSnippets
import com.code.ide.emmet.SnippetData
import com.code.ide.syntax.CustomModes
import com.code.ide.syntax.ModeProvider
import com.code.ide.theme.ThemeFonts
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.CustomFonts
import com.code.ide.util.GoogleFonts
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
    }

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
            val m = p.manifest
            val info = listOf(if (p.builtin) t("plugins_integrated") else m.author) + listOfNotNull(updates[p.id]?.let { t("catalog_update") }) + counts(p.content.counts)
            pluginRow(p, info.joinToString(" · ")) {
                startActivity(Intent(this, PluginsActivity::class.java).putExtra(EXTRA_ID, p.id))
            }
        }
        val fonts = legacyFonts(); val modes = CustomModes.list(this)
        if (fonts.isNotEmpty() || modes.isNotEmpty())
            row(null, t("plugin_legacy"), counts(mapOf("fonts" to fonts.size, "syntax" to modes.size)).joinToString(" · ")) {
                startActivity(Intent(this, PluginsActivity::class.java).putExtra(EXTRA_LEGACY, true))
            }
    }

    /** Dlaczego włączony plugin nie działa; null – działa albo wyłączony ręcznie. */
    private fun reason(p: PluginStore.Plugin): String? = p.missing.takeIf { it.isNotEmpty() }?.let { t("plugins_missing", it.sorted().joinToString()) }

    /** Jedyne miejsce z przełącznikiem; plugin, którego nie da się wyłączyć, ma sam opis. */
    private fun pluginRow(p: PluginStore.Plugin, info: String, click: () -> Unit) {
        val switch = if (p.manifest.canDisable) toggle(p) else null
        val row = ListRows.row(this, icon(p.content.counts.filterValues { it > 0 }.keys), p.manifest.name, reason(p) ?: info, switch, click = click)
        if (switch != null) toggles[p.id] = Toggle(row, switch, info)
        list.addView(row.view)
    }

    /** Stan przełączników i opisy według magazynu, bez wymiany widoków. */
    private fun refreshToggles() {
        for (p in Plugins.store(this).list()) toggles[p.id]?.let { r ->
            val sub = reason(p) ?: r.info
            r.row.sub.text = sub
            r.row.sub.visibility = if (sub.isEmpty()) View.GONE else View.VISIBLE
            r.switch.isChecked = p.state.enabled
        }
    }

    private fun toggle(p: PluginStore.Plugin): Switch = AppUi.switch(this).apply {
        isChecked = p.state.enabled
        contentDescription = p.manifest.name
        setOnCheckedChangeListener { _, on ->
            val lost = if (on) emptyList() else Plugins.store(context).dependents(p.id)
            if (on == Plugins.store(context).find(p.id)?.state?.enabled) return@setOnCheckedChangeListener
            if (lost.isEmpty()) setEnabled(p, on)
            else ask(AppUi.title(AlertDialog.Builder(this@PluginsActivity), t("plugins_disable_title", p.manifest.name))
                .setMessage(alsoOff(lost))
                .setPositiveButton(t("plugins_disable")) { _, _ -> setEnabled(p, false) }
                .setNegativeButton(android.R.string.cancel) { d, _ -> d.cancel() }
                .setOnCancelListener { refreshToggles() })
        }
    }

    private fun setEnabled(p: PluginStore.Plugin, on: Boolean) = change(::refreshToggles) { Plugins.setEnabled(this, p.id, on) }

    /** Zmiana zapisywana na dysku; potem [show] – domyślnie lista od nowa (także po błędzie – przełącznik wraca). */
    private fun change(show: () -> Unit = ::rebuild, work: () -> Unit) {
        try { work() } catch (e: IOException) { AppLog.e("CodeIDE", "pluginy", e); toast(t("plugins_save_failed")) }
        list.post { if (!isFinishing && !isDestroyed) show() }
    }

    // --- szczegóły --------------------------------------------------------------------------------------------

    private fun details(p: PluginStore.Plugin) {
        val m = p.manifest
        row(icon(p.content.counts.filterValues { it > 0 }.keys), t("plugins_version", m.version), m.author + if (p.builtin) " · " + t("plugins_integrated") else "")
        PluginRepos.updates(this)[p.id]?.let { row("ic_sheet_update", t("catalog_update_to", it.version), t("catalog_update_open")) { PluginCatalogActivity.open(this, m.name) } }
        if (m.description.isNotEmpty()) list.addView(ListRows.note(this, m.description))
        reason(p)?.let { list.addView(ListRows.note(this, it)) }
        if (m.canDelete && !p.builtin) list.addView(Ui.button(this, t("plugins_remove"), AppUi.BTN_DESTRUCTIVE) { confirmRemove(p) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(14), 0, 0) })
        val themes = p.themes()
        if (themes.isNotEmpty()) header("plugins_themes")
        for ((name, d) in themes) row(typeIcon("themes"), name, null, access(d.readonly))
        val public = Plugins.publicFonts(p.content)
        section("fonts", m.fonts.map { (name, source) ->
            name to listOfNotNull(GoogleFonts.parse(source)?.let { it.source + ": " + it.label } ?: source,
                if (name in public) null else t("plugins_font_theme")).joinToString(" · ")
        })
        section("syntax", p.content.modes.map { (name, label) ->
            val g = p.content.globs[name]
            label to listOf(name, g?.first.orEmpty(), g?.second.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · ")
        })
        snippets("snippets", p.current, SnippetData.KIND_EMMET)
        snippets("blocks", p.current, SnippetData.KIND_TEXT)
    }

    /** Ikona na końcu wiersza motywu: do edycji albo tylko do odczytu. */
    private fun access(readonly: Boolean) = ImageView(this).apply {
        setImageResource(Ui.drawable(context, if (readonly) "ic_sheet_read_only" else "ic_menu_edit"))
        imageTintList = AppUi.tint(context)
        contentDescription = t(if (readonly) "plugins_readonly" else "plugins_editable")
        layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginStart = dp(16) }
    }

    private fun section(type: String, items: List<Pair<String, String?>>) {
        if (items.isEmpty()) return
        header("plugins_$type")
        for ((name, sub) in items) row(typeIcon(type), name, sub)
    }

    /** Jeden wiersz na język: skróty po przecinku, osobno te tylko do odczytu. */
    private fun snippets(type: String, d: SnippetData, kind: String) = section(type, d.snippets.mapNotNull { (mode, entries) ->
        val own = entries.filterValues { it.kind == kind }.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val (locked, free) = own.entries.partition { it.value.readonly }
        val lines = listOfNotNull(free.takeIf { it.isNotEmpty() }?.joinToString { it.key },
            locked.takeIf { it.isNotEmpty() }?.let { l -> t("plugins_readonly_list", l.joinToString { it.key }) })
        (ModeProvider.instance.getMode(mode)?.getProperty("label") as? String ?: mode) + ": " + own.size to lines.joinToString("\n")
    })

    private fun confirmRemove(p: PluginStore.Plugin) {
        val store = Plugins.store(this)
        val view = ListRows.dialog(this) {
            addView(ListRows.note(context, listOfNotNull(t("plugins_remove_message"), p.changes().takeIf { it > 0 }?.let { t("plugins_remove_changes", it) }).joinToString("\n")))
            countRows(p.content.counts)
            store.dependents(p.id).takeIf { it.isNotEmpty() }?.let { addView(ListRows.note(context, alsoOff(it))) }
        }
        dialog = AppUi.confirm(this, t("plugins_remove_title", p.manifest.name), null, t("plugins_remove_yes"), view = view) {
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
            dialog = AppUi.confirm(this, t("plugins_item_remove_title", name), if (lost.isEmpty()) null else alsoOff(lost), t("plugins_remove_yes")) { change(work = remove) }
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
