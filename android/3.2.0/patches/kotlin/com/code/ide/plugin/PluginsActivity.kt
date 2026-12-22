package com.code.ide.plugin

import android.app.AlertDialog
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.code.ide.emmet.EmmetSnippets
import com.code.ide.emmet.SnippetData
import com.code.ide.emmet.SnippetText
import com.code.ide.storage.FileTransferActivity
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
 * czcionki i tryby zaimportowane w 2.x (usuwane pojedynczo). Sprawdzony plugin czeka na decyzję w [staged], więc obrót ekranu go nie gubi.
 */
class PluginsActivity : FileTransferActivity() {
    private lateinit var list: LinearLayout
    private var dialog: AlertDialog? = null
    private var fetchViews: Pair<TextView, ProgressBar>? = null

    /** Wiersz z przełącznikiem pluginu: po zmianie odświeżany w miejscu (przebudowa listy ucinała animację przełącznika). */
    private class Toggle(val row: ListRows.Row, val switch: Switch, val info: String)
    private val toggles = HashMap<String, Toggle>()

    private val id: String? by lazy { intent.getStringExtra(EXTRA_ID) }
    private val legacy: Boolean by lazy { intent.getBooleanExtra(EXTRA_LEGACY, false) }
    private val main get() = id == null && !legacy

    /** Wybory w otwartym oknie importu – przeżywają obrót ekranu. */
    private var replace: Boolean? = null
    private var keepEdits = true

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = when { legacy -> t("plugin_legacy"); id != null -> Plugins.store(this).find(id!!)?.manifest?.name; else -> t("plugins_title") }
        AppUi.homeBar(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setContentView(ScrollView(this).apply { addView(list) })
        AppUi.applyNavigationBar(this, AppUi.screenBackground(this))
        if (state != null && state.containsKey("replace")) replace = state.getBoolean("replace")
        keepEdits = state?.getBoolean("keepEdits", true) ?: true
        if (main) live = this
    }

    override fun onResume() {
        super.onResume()
        rebuild()
        if (main) takeResult()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        replace?.let { out.putBoolean("replace", it) }
        out.putBoolean("keepEdits", keepEdits)
    }

    override fun onDestroy() {
        dialog?.run { setOnCancelListener(null); setOnDismissListener(null); dismiss() }
        if (live === this) {
            live = null
            if (isFinishing) drop(applicationContext)
        }
        super.onDestroy()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun rebuild() {
        list.removeAllViews(); toggles.clear()
        when {
            legacy -> legacy()
            id != null -> Plugins.store(this).find(id!!)?.let(::details) ?: run { finish(); return }
            else -> overview()
        }
        ListRows.cards(list)
        AppUi.applyFont(list)
    }

    // --- lista ------------------------------------------------------------------------------------------------

    private fun overview() {
        row("ic_fs_saf_add", t("plugins_import"), t(if (busy) "plugins_checking" else "plugins_import_summary")) {
            if (!busy && !pickFile(REQ_IMPORT, ZIP_TYPES)) toast(t("plugin_err_read"))
        }
        row("ic_plugin_export", t("plugin_export_title"), t("plugin_export_summary")) { startActivity(Intent(this, PluginExportActivity::class.java)) }
        header("plugins_installed")
        for (p in Plugins.store(this).list()) {
            val m = p.manifest
            val name = if (m.integrated) m.name else m.name + "  " + m.version
            val info = (if (m.integrated) listOf(t("plugins_integrated")) else listOf(m.author)) + counts(p.content.counts)
            toggleRow(p, name, info.joinToString(" · ")) {
                startActivity(Intent(this, PluginsActivity::class.java).putExtra(EXTRA_ID, p.id))
            }
        }
        val fonts = legacyFonts(); val modes = CustomModes.list(this)
        if (fonts.isNotEmpty() || modes.isNotEmpty())
            row(null, t("plugin_legacy"), counts(mapOf("fonts" to fonts.size, "syntax" to modes.size)).joinToString(" · ")) {
                startActivity(Intent(this, PluginsActivity::class.java).putExtra(EXTRA_LEGACY, true))
            }
    }

    private fun counts(c: Map<String, Int>): List<String> = KINDS.mapNotNull { k -> c[k]?.takeIf { it > 0 }?.let { t("plugins_$k") + ": " + it } }

    /** Dlaczego włączony plugin nie działa; null – działa albo wyłączony ręcznie. */
    private fun reason(p: PluginStore.Plugin): String? = p.missing.takeIf { it.isNotEmpty() }?.let { t("plugins_missing", it.sorted().joinToString()) }

    private fun toggleRow(p: PluginStore.Plugin, title: String, info: String, click: (() -> Unit)? = null) {
        val switch = toggle(p)
        val row = ListRows.row(this, null, title, reason(p) ?: info, switch, click = click)
        toggles[p.id] = Toggle(row, switch, info)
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

    private fun alsoOff(lost: List<PluginStore.Plugin>) = t("plugins_also_off", lost.joinToString { it.manifest.name })

    // --- szczegóły --------------------------------------------------------------------------------------------

    private fun details(p: PluginStore.Plugin) {
        val m = p.manifest
        row(null, t("plugins_version", m.version), m.author + if (m.integrated) " · " + t("plugins_integrated") else "")
        if (m.description.isNotEmpty()) list.addView(ListRows.note(this, m.description))
        toggleRow(p, t("plugins_enabled"), t("plugins_enabled_summary"))
        section("plugins_themes", p.themes().map { (name, d) -> name to if (d.readonly) t("plugins_readonly") else null })
        val public = Plugins.publicFonts(p.content)
        section("plugins_fonts", m.fonts.map { (name, source) ->
            name to listOfNotNull(GoogleFonts.parse(source)?.let { "Google Fonts: " + it.label } ?: source,
                if (name in public) null else t("plugins_font_theme")).joinToString(" · ")
        })
        section("plugins_syntax", p.content.modes.map { (name, label) ->
            val g = p.content.globs[name]
            label to listOf(name, g?.first.orEmpty(), g?.second.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · ")
        })
        snippets("plugins_snippets", p.current, SnippetData.KIND_EMMET)
        snippets("plugins_blocks", p.current, SnippetData.KIND_TEXT)
        if (!m.integrated) list.addView(Ui.button(this, t("plugins_remove"), AppUi.BTN_DESTRUCTIVE) { confirmRemove(p) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(24), 0, dp(8)) })
    }

    private fun section(title: String, items: List<Pair<String, String?>>) {
        if (items.isEmpty()) return
        header(title)
        for ((name, sub) in items) row(null, name, sub)
    }

    /** Jeden wiersz na język: skróty po przecinku, osobno te tylko do odczytu. */
    private fun snippets(title: String, d: SnippetData, kind: String) = section(title, d.snippets.mapNotNull { (mode, entries) ->
        val own = entries.filterValues { it.kind == kind }.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val (locked, free) = own.entries.partition { it.value.readonly }
        val lines = listOfNotNull(free.takeIf { it.isNotEmpty() }?.joinToString { it.key },
            locked.takeIf { it.isNotEmpty() }?.let { l -> t("plugins_readonly_list", l.joinToString { it.key }) })
        (ModeProvider.instance.getMode(mode)?.getProperty("label") as? String ?: mode) + ": " + own.size to lines.joinToString("\n")
    })

    private fun confirmRemove(p: PluginStore.Plugin) {
        val store = Plugins.store(this)
        val lines = listOfNotNull(t("plugins_remove_message"), counts(p.content.counts).joinToString(" · "),
            p.changes().takeIf { it > 0 }?.let { t("plugins_remove_changes", it) },
            store.dependents(p.id).takeIf { it.isNotEmpty() }?.let(::alsoOff))
        ask(AppUi.destructiveTitle(AlertDialog.Builder(this), t("plugins_remove_title", p.manifest.name))
            .setMessage(lines.joinToString("\n\n"))
            .setPositiveButton(t("plugins_remove_yes")) { _, _ ->
                if (Plugins.remove(this, p.id)) { toast(t("plugins_removed", p.manifest.name)); finish() } else toast(t("plugins_save_failed"))
            }
            .setNegativeButton(android.R.string.cancel, null))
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

    private fun removeButton(name: String, lost: List<PluginStore.Plugin>, remove: () -> Unit) = ImageButton(this).apply {
        setImageResource(Ui.drawable(context, "ic_assist_close"))
        imageTintList = AppUi.tint(context)
        background = context.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackgroundBorderless)).run { getDrawable(0).also { recycle() } }
        contentDescription = t("plugins_item_remove_title", name)
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        setOnClickListener {
            ask(AppUi.destructiveTitle(AlertDialog.Builder(context), t("plugins_item_remove_title", name))
                .apply { if (lost.isNotEmpty()) setMessage(alsoOff(lost)) }
                .setPositiveButton(t("plugins_remove_yes")) { _, _ -> change(work = remove) }
                .setNegativeButton(android.R.string.cancel, null))
        }
    }

    // --- import -----------------------------------------------------------------------------------------------

    override fun onPicked(request: Int, uri: Uri) {
        if (request != REQ_IMPORT || busy) return
        val app = applicationContext
        drop(applicationContext); busy = true; replace = null; keepEdits = true
        Thread({
            var result: PluginStore.Staged? = null
            var problem: String? = null
            try {
                val stream = try { app.contentResolver.openInputStream(uri) } catch (e: Exception) { null }
                if (stream == null) problem = AppUi.text(app, "plugin_err_read")
                else result = stream.use { Plugins.store(app).stage(it, EmmetSnippets.load(app)) }
            } catch (e: PluginError) {
                problem = message(app, e)
            } catch (e: Throwable) {   // brak miejsca, błąd odczytu dostawcy, brak pamięci
                AppLog.e("CodeIDE", "import pluginu", e)
                problem = AppUi.text(app, if (e is IOException) "plugin_err_save" else "plugin_err_read")
            }
            Ui.main.post {
                busy = false; staged = result; error = problem
                // ekran zamknięty w trakcie: nikt już nie odpowie na pytanie
                if (live == null) { drop(app); error = null } else live?.run { rebuild(); takeResult() }
            }
        }, "PluginImport").start()
    }

    private fun takeResult() {
        if (dialog?.isShowing == true) return
        error?.let {
            error = null
            ask(AppUi.title(AlertDialog.Builder(this), t("plugin_err_title")).setMessage(it).setPositiveButton(android.R.string.ok, null))
            return
        }
        val f = fetching
        when {
            f == null -> staged?.let(::confirmInstall)
            !f.finished -> showFetch(f)
            f.failed.isEmpty() -> finishInstall(f.staged)
            else -> confirmMissing(f)
        }
    }

    private fun confirmInstall(s: PluginStore.Staged) {
        val m = s.content.manifest; val old = s.previous
        val text = listOfNotNull(m.name + "  " + m.version + "\n" + m.author, m.description.ifEmpty { null }, counts(s.content.counts).joinToString("\n"),
            old?.let { t("plugins_installed_version", it.manifest.version) },
            Plugins.store(this).missing(s).takeIf { it.isNotEmpty() }?.let { t("plugins_will_miss", it.sorted().joinToString()) },
            Plugins.store(this).dependents(s).takeIf { it.isNotEmpty() }?.let(::alsoOff))
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), 0, dp(8), 0) }
        if (s.conflicts.isNotEmpty()) {
            if (replace == null) replace = old?.state?.replaces?.isNotEmpty() == true   // aktualizacja: jak poprzednio
            box.addView(ListRows.header(this, t("plugins_conflicts", s.conflicts.size)))
            box.addView(RadioGroup(this).apply {
                val pad = dp(12)
                for ((value, label) in listOf(false to "plugins_merge", true to "plugins_replace")) addView(RadioButton(context).apply {
                    id = View.generateViewId(); this.text = t(label); setPadding(dp(8), pad, 0, pad)
                    isChecked = replace == value
                    setOnClickListener { replace = value }
                })
            })
        }
        if (s.edited) box.addView(CheckBox(this).apply {
            this.text = t("plugins_keep_edits"); isChecked = keepEdits; setPadding(dp(8), dp(12), 0, dp(12))
            setOnCheckedChangeListener { _, on -> keepEdits = on }
        })
        val b = AlertDialog.Builder(this)
        AppUi.title(b, t(if (old == null) "plugins_install_title" else if (s.downgrade) "plugins_older_title" else "plugins_update_title"))
        if (box.childCount > 0) b.setView(box)
        ask(b.setMessage(text.joinToString("\n\n"))
            .setPositiveButton(t(if (old == null || s.downgrade) "plugins_install" else "plugins_update")) { _, _ -> install(s) }
            .setNegativeButton(android.R.string.cancel) { d, _ -> d.cancel() }
            .setOnCancelListener { drop(applicationContext) })
    }

    /** Czcionki Google pobierane i sprawdzane przed instalacją, żeby po niej od razu działały; bez nich – instalacja od razu. */
    private fun install(s: PluginStore.Staged) {
        val missing = Plugins.googleFonts(s.content).filter { GoogleFonts.typeface(this, it) == null }
        if (missing.isEmpty()) finishInstall(s) else fetchFonts(s, missing, missing)
    }

    private fun fetchFonts(s: PluginStore.Staged, all: List<GoogleFonts.Spec>, todo: List<GoogleFonts.Spec>) {
        val app = applicationContext
        val f = Fetch(s, all, todo)
        fetching = f
        showFetch(f)
        Thread({
            for ((i, spec) in todo.withIndex()) {
                if (f.cancelled) break
                val problem = GoogleFonts.download(app, spec)
                Ui.main.post {
                    f.done = i + 1
                    if (problem != null) f.failed.add(spec to problem)
                    if (fetching === f) live?.updateFetch(f)
                }
            }
            Ui.main.post {
                f.finished = true
                when {
                    fetching === f -> live?.run { dialog?.dismiss(); dialog = null; takeResult() } ?: drop(app)
                    fetching == null -> ThemeFonts.deleteUnused(app, all)   // anulowane w trakcie: bez pobranych już czcionek
                }
            }
        }, "PluginFonts").start()
    }

    private fun showFetch(f: Fetch) {
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = f.todo.size
            progressTintList = android.content.res.ColorStateList.valueOf(AppUi.dialogColors(context)[4])
        }
        val text = TextView(this).apply { textSize = 14f; setPadding(0, 0, 0, dp(12)) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(12), dp(24), dp(8))
            addView(text); addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        AppUi.applyFont(box)
        fetchViews = text to bar
        ask(AppUi.title(AlertDialog.Builder(this), t("plugins_fonts_title")).setView(box)
            .setNegativeButton(android.R.string.cancel) { d, _ -> d.cancel() }
            .setOnCancelListener { drop(applicationContext) })
        dialog?.setCanceledOnTouchOutside(false)
        updateFetch(f)
    }

    private fun updateFetch(f: Fetch) {
        val (text, bar) = fetchViews ?: return
        text.text = t("plugins_fonts_progress", minOf(f.done + 1, f.todo.size), f.todo.size, f.todo[minOf(f.done, f.todo.size - 1)].label)
        bar.progress = f.done
    }

    /** Część czcionek się nie pobrała: powód przy każdej i decyzja – ponowić, zainstalować bez nich albo zrezygnować. */
    private fun confirmMissing(f: Fetch) {
        ask(AppUi.title(AlertDialog.Builder(this), t("plugins_fonts_failed", f.failed.size, f.all.size))
            .setMessage(f.failed.joinToString("\n\n") { (s, e) -> s.label + "\n" + GoogleFonts.reason(this, e) } + "\n\n" + t("plugins_fonts_failed_note"))
            .setPositiveButton(t("generic_retry")) { _, _ -> fetchFonts(f.staged, f.all, f.failed.map { it.first }) }
            .setNeutralButton(t("plugins_fonts_anyway")) { _, _ -> finishInstall(f.staged) }
            .setNegativeButton(android.R.string.cancel) { d, _ -> d.cancel() }
            .setOnCancelListener { drop(applicationContext) })
    }

    private fun finishInstall(s: PluginStore.Staged) {
        staged = null; fetching = null
        change {
            Plugins.commit(this, s, replace == true, keepEdits)
            toast(t("plugins_done", s.content.manifest.name))
        }
    }

    // --- pomocnicze -------------------------------------------------------------------------------------------

    private fun ask(b: AlertDialog.Builder) { dialog = AppUi.show(b) }
    private fun t(name: String) = AppUi.text(this, name)
    private fun t(name: String, vararg args: Any?) = AppUi.text(this, name, *args)
    private fun dp(v: Int) = Ui.dp(this, v)
    private fun toast(s: String) = Toast.makeText(applicationContext, s, Toast.LENGTH_LONG).show()
    private fun header(key: String) = list.addView(ListRows.header(this, t(key)))
    private fun row(icon: String?, title: String, sub: String?, widget: View? = null, click: (() -> Unit)? = null) =
        list.addView(ListRows.row(this, icon, title, sub, widget, click = click).view)

    companion object {
        private const val EXTRA_ID = "com.code.ide.plugin.id"
        private const val EXTRA_LEGACY = "com.code.ide.plugin.legacy"
        private const val REQ_IMPORT = 1
        private val ZIP_TYPES = arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
        private val KINDS = listOf("themes", "fonts", "syntax", "snippets", "blocks")

        // import trwa dłużej niż ekran (obrót); wszystko poza wątkiem importu tylko na wątku interfejsu
        private var live: PluginsActivity? = null
        private var busy = false
        private var staged: PluginStore.Staged? = null
        private var error: String? = null
        private var fetching: Fetch? = null

        /** Pobieranie czcionek Google przed instalacją: [all] – brakujące na początku, [todo] – w tym podejściu (ponowienie: tylko nieudane). */
        private class Fetch(val staged: PluginStore.Staged, val all: List<GoogleFonts.Spec>, val todo: List<GoogleFonts.Spec>) {
            var done = 0
            var finished = false
            val failed = ArrayList<Pair<GoogleFonts.Spec, String>>()
            @Volatile var cancelled = false
        }

        private fun drop(app: android.content.Context) {
            staged?.dir?.deleteRecursively()
            staged = null
            fetching?.let { f ->
                f.cancelled = true; fetching = null
                if (f.finished) ThemeFonts.deleteUnused(app, f.all)
            }
        }

        /** Powód odrzucenia: plik (gdy znany) i opis. */
        fun message(c: android.content.Context, e: PluginError): String {
            val d = e.detail
            val detail = when {
                e.key == "limit" -> AppUi.text(c, "plugin_limit_" + if (d in LIMITS) d else "size")
                e.key == "mode_bad" && (d == "root" || d == "no_rules") -> AppUi.text(c, "custom_modes_err_$d")
                e.key == "snippets_bad" && d.startsWith("import_fail_") -> SnippetText.t(c, d)
                e.key == "snippets_bad" && '|' in d -> SnippetText.problem(c, d)
                else -> d
            }
            val text = AppUi.text(c, "plugin_err_" + e.key, detail).trim()
            return if (e.file.isEmpty()) text else e.file + "\n\n" + text
        }

        private val LIMITS = setOf("zip", "unpacked", "entries", "themes", "syntax", "fonts", "font_size", "snippets", "snippets_total")
    }
}
