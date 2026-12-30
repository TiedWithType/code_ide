package com.code.ide.extension

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.TextView
import com.code.ide.emmet.EmmetSnippets
import com.code.ide.storage.FileTransferActivity
import com.code.ide.tools.Programs
import com.code.ide.tools.ToolViews
import com.code.ide.ui.AppUi
import com.code.ide.ui.Icons
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui
import com.code.ide.update.Updater
import com.code.ide.util.GoogleFonts
import com.code.ide.util.Prefs

/**
 * Okna instalacji rozszerzenia z pliku ([ExtensionsActivity]) albo z repozytorium ([ExtensionCatalogActivity]): postęp, zgoda, pytania o błędy.
 * Stan i praca w tle: [InstallSession].
 */
abstract class ExtensionInstallActivity : FileTransferActivity(), InstallSession.Screen {
    protected var dialog: AlertDialog? = null
    private var fetchViews: Pair<TextView, ProgressBar>? = null

    /** Ekran odbiera wynik instalacji (lista repozytoriów – nie). */
    protected open val installs: Boolean get() = true

    protected abstract fun rebuild()

    /** Spisy repozytoriów są w pamięci; false = są czytane w tle, a ekran odświeży się sam. */
    protected fun catalogsReady() = ExtensionRepos.load(this) { if (!isFinishing && !isDestroyed) rebuild() }

    /** Wiersz z listą rozwijaną: wybrana pozycja jest w tytule ([title] z %1$s). */
    protected fun <T> choiceRow(icon: String, title: String, options: List<T>, current: T, name: (T) -> String, pick: (T) -> Unit) {
        val arrow = ImageView(this).apply { setImageDrawable(Icons.get(context, "expand")); imageTintList = AppUi.tint(context) }
        lateinit var anchor: View
        anchor = row(icon, t(title, name(current)), null, arrow) {
            AppUi.dropdown(anchor, options.map { o -> AppUi.Choice(name(o), chosen = o == current) { pick(o) } })
        }.view
    }

    /** EXT-SORT: kolejność listy, zapisana pod [pref]. */
    protected fun sortRow(pref: String, options: List<ExtensionSort>, changed: () -> Unit): ExtensionSort {
        val sort = ExtensionSort.of(Prefs.of(this).getString(pref, null), options)
        choiceRow("sort", "extensions_sort", options, sort, { t("extensions_sort_" + it.key) }) {
            Prefs.of(this).edit().putString(pref, it.key).apply(); changed()
        }
        return sort
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (installs) InstallSession.screen = this
    }

    override fun onResume() {
        super.onResume()
        rebuild()
        if (installs && !isFinishing) { InstallSession.screen = this; showStep() }
    }

    override fun onDestroy() {
        dialog?.run { setOnCancelListener(null); setOnDismissListener(null); dismiss() }
        InstallSession.leave(this, isFinishing)
        super.onDestroy()
    }

    /** Liczba elementów każdego rodzaju, wiersz na rodzaj. */
    protected fun LinearLayout.countRows(c: Map<String, Int>) {
        for (k in ExtensionCatalog.TYPES) c[k]?.takeIf { it > 0 }?.let { addView(ListRows.row(context, typeIcon(k), t("extensions_$k"), null, Ui.text(context, it.toString(), 16f, false, Ui.secondary(context))).view) }
    }

    protected fun typeIcon(type: String): String = when (type) {
        "themes" -> "palette"
        "fonts" -> "font"
        "syntax" -> "code"
        "snippets" -> "emmet"
        "blocks" -> "blocks"
        else -> "extension"
    }

    /** Ikona zawartości; kilka różnych rodzajów – rozszerzenie (snippety Emmet i bloki kodu to jeden rodzaj). */
    protected fun icon(types: Collection<String>): String = typeIcon((types.toSet() - "blocks").ifEmpty { types.toSet() }.singleOrNull() ?: "")

    protected fun alsoOff(lost: List<ExtensionStore.Extension>) = t("extensions_also_off", lost.joinToString { it.manifest.name })

    protected val busy get() = InstallSession.job != null

    /** [work] w tle sprawdza rozszerzenie; [label] = nazwa w oknie z „Anuluj” (null = bez okna, ekran pokazuje [busy]). */
    protected fun stage(label: String?, work: (Context, InstallSession.Job) -> ExtensionStore.Staged) {
        val j = InstallSession.stage(applicationContext, label, work)
        if (label != null) showJob(j)
    }

    override fun onChecked(close: Boolean) { if (close) closeDialog(); rebuild(); showStep() }
    override fun onStep() { closeDialog(); showStep() }

    override fun onProgress() {
        InstallSession.loading?.let { return Programs.job?.let(::updateLoad) ?: Unit }
        InstallSession.fetching?.let(::updateFetch)
    }

    override fun onInstalled(content: ExtensionContent, saved: Boolean) {
        closeDialog()
        val done = t("extensions_done", content.manifest.name)
        // wcześniej wymienione w oknie przed instalacją; tu dochodzą te, których nie ma na serwerze
        val bad = content.problems.keys.map { it.substringAfter('/').removeSuffix("#") }
        toast(if (!saved) t("extensions_save_failed") else if (bad.isEmpty()) done
            else done + "\n" + t("extensions_skipped", bad.size) + " " + bad.take(MAX_REASONS).joinToString() + if (bad.size > MAX_REASONS) "…" else "")
        rebuild()
    }

    // --- rozszerzenie ze spisu --------------------------------------------------------------------------------

    protected fun offer(r: ExtensionCatalog, e: ExtensionCatalog.Entry) {
        val own = Extensions.store(this).find(e.id)
        val installed = own?.manifest?.version
        val lacking = Extensions.store(this).lacking(e.needs)
        val old = ExtensionManifest.tooOld(e.minApp)
        val here = Extensions.store(this).list().mapTo(HashSet()) { it.id }
        // nazwa jest w tytule; liczby elementów, konflikty i sama instalacja – w oknie po pobraniu
        val view = ListRows.dialog(this) {
            addView(ListRows.row(context, icon(e.types), e.version.ifEmpty { null }?.let { t("extensions_version", it) } ?: e.author,
                listOfNotNull(e.author.takeIf { e.version.isNotEmpty() }, installed?.let { t("extensions_installed_version", it) },
                    e.size.takeIf { it > 0 }?.let { t("catalog_size", Formatter.formatShortFileSize(context, it)) }).joinToString("\n")).view)
            if (e.description.isNotEmpty()) addView(ListRows.note(context, e.description))
            if (e.types.isNotEmpty()) addView(ListRows.header(context, t("extensions_contents")))
            for (k in ExtensionCatalog.TYPES) if (k in e.types) addView(ListRows.row(context, typeIcon(k), t("extensions_$k"), null).view)
            if (old) addView(ListRows.note(context, t("extension_err_app", e.minApp)))
            if (e.needs.isNotEmpty()) addView(ListRows.header(context, t("extensions_requires")))
            for (n in e.needs) addView(ListRows.row(context, "extension", n.name, if (n in lacking) t(if (n.id in here) "catalog_need_off" else "catalog_need_missing") else null).view)
            addView(ListRows.header(context, t("catalog_from")))
            addView(ListRows.row(context, "cloud", r.title(r.address == ExtensionCatalog.DEFAULT), ExtensionCatalog.label(r.address)).view)
            if (r.address != ExtensionCatalog.DEFAULT) addView(ListRows.note(context, t("catalog_foreign")))
        }
        val b = AppUi.title(AlertDialog.Builder(this), e.name).setView(view).setNegativeButton(t("generic_cancel"), null)
        action(r, e)?.let { (label, run) -> b.setPositiveButton(label) { _, _ -> run() } }
        ask(b)
    }

    /** Następny krok dla rozszerzenia ze spisu: aktualizacja aplikacji, brakująca zależność albo pobranie; null = zainstalowane i aktualne. */
    protected fun action(r: ExtensionCatalog, e: ExtensionCatalog.Entry): Pair<String, () -> Unit>? {
        val store = Extensions.store(this)
        val own = store.find(e.id)
        if (ExtensionManifest.tooOld(e.minApp)) return t("update_check_now") to ::updateApp
        if (own != null && e.version.isNotEmpty() && !e.updates(own.newer)) return null   // bez wersji w spisie nie wiadomo, czy jest nowsza – można pobrać ponownie
        val need = store.lacking(e.needs).firstOrNull() ?: return t(if (e.updates(own?.newer)) "catalog_download_update" else "catalog_download") to { download(r, e) }
        // EXT-ID: najpierw zależność – ze spisu tego samego repozytorium, a gdy jej tam nie ma, z dowolnego włączonego
        val label = t("catalog_need_open", need.name)
        if (store.find(need.id) != null) return label to { startActivity(Intent(this, ExtensionsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }   // zainstalowana, więc wystarczy włączyć
        return ExtensionRepos.entries(this, listOf(r.address) + ExtensionRepos.enabled(this)).firstOrNull { it.second.id == need.id }?.let { (from, entry) -> label to { offer(from, entry) } }
    }

    /** EXT-MINAPP: rozszerzenie dla nowszej aplikacji – od razu sprawdzenie, czy ona już jest. */
    private fun updateApp() {
        toast(t("update_checking"))
        Updater.check(this) { r ->
            if (isFinishing || isDestroyed) return@check
            when (r) {
                is Updater.Result.Available -> Updater.offer(this, r.release)
                is Updater.Result.UpToDate -> toast(t("update_up_to_date", r.name))
                is Updater.Result.Failed -> toast(r.message)
            }
        }
    }

    private fun download(r: ExtensionCatalog, e: ExtensionCatalog.Entry) {
        if (busy) return
        stage(e.name) { app, job ->
            val s = Extensions.store(app).stage(ExtensionRepos.download(e) { job.cancelled }, EmmetSnippets.load(app), trusted = e.official && ExtensionRepos.trusted(app, r.address) == ExtensionCert.OFFICIAL)
            val m = s.content.manifest
            // plik musi być tym rozszerzeniem i tą wersją, które pokazała lista
            if (m.id != e.id || e.version.isNotEmpty() && ExtensionManifest.compareVersions(m.version, e.version) != 0) {
                s.dir.deleteRecursively()
                throw ExtensionError("mismatch", detail = m.name + "  " + m.version + " · " + m.author)
            }
            s
        }
    }

    // --- kroki instalacji --------------------------------------------------------------------------------------

    private fun closeDialog() { dialog?.dismiss(); dialog = null }
    private fun cancelInstall() = InstallSession.drop(applicationContext)

    private fun showJob(j: InstallSession.Job) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(12), dp(24), dp(8))
            addView(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                isIndeterminate = true
                indeterminateTintList = android.content.res.ColorStateList.valueOf(AppUi.dialogColors(context)[4])
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        ask(AppUi.title(AlertDialog.Builder(this), t("catalog_downloading", j.label)).setView(box)
            .setNegativeButton(android.R.string.cancel) { d, _ -> d.cancel() }
            .setOnCancelListener { cancelInstall() })
        dialog?.setCanceledOnTouchOutside(false)
    }

    /** Okno bieżącego kroku; otwartego okna nie zastępuje. */
    private fun showStep() {
        if (dialog?.isShowing == true) return
        val session = InstallSession
        val load = session.loading; val fetch = session.fetching
        when {
            session.error != null -> ask(AppUi.title(AlertDialog.Builder(this), t("extension_err_title")).setMessage(session.takeError()).setPositiveButton(android.R.string.ok, null))
            session.job != null -> session.job?.takeIf { it.label != null }?.let(::showJob)
            load != null -> if (load.problem == null) showLoad(load) else confirmLoad(load)
            fetch != null -> if (fetch.finished) confirmMissing(fetch) else showFetch(fetch)
            else -> session.staged?.let(::confirmInstall)
        }
    }

    private fun confirmInstall(s: ExtensionStore.Staged) {
        val m = s.content.manifest; val old = s.previous
        val store = Extensions.store(this)
        val session = InstallSession
        if (session.replace == null && s.conflicts.isNotEmpty()) session.replace = old?.state?.replaces?.isNotEmpty() == true   // aktualizacja: jak poprzednio
        val tools = m.tools.values
        var warning: View? = null
        val view = ListRows.dialog(this) {
            fun note(text: String) = addView(ListRows.note(context, text))
            // z przeglądarki: autor i opis były w oknie przed pobraniem
            addView(ListRows.row(context, icon(s.content.types), m.name, listOfNotNull(t("extensions_version", m.version), m.author.takeIf { !session.described }).joinToString(" · ")).view)
            if (m.description.isNotEmpty() && !session.described) note(m.description)
            old?.let { addView(ListRows.row(context, "info", t("extensions_installed_version", it.manifest.version), null).view) }
            if (s.unsigns) note(t("extensions_unsigned"))
            if (!session.described) note(t("extensions_import_risk"))
            addView(ListRows.header(context, t("extensions_contents")))
            if (tools.isNotEmpty()) warning = ToolViews.add(this, tools)
            countRows(s.content.counts - "tools")
            if (!s.trusted && tools.any { it.program == null }) note(t("tool_off_first"))
            listOfNotNull(store.missing(s).takeIf { it.isNotEmpty() }?.let { t("extensions_will_miss", it.sorted().joinToString()) },
                store.dependents(s).takeIf { it.isNotEmpty() }?.let(::alsoOff), skipped(s.content)).forEach(::note)
            if (s.conflicts.isNotEmpty()) {
                addView(ListRows.header(context, t("extensions_conflicts", s.conflicts.size)))
                val choices = listOf(false to "extensions_merge", true to "extensions_replace").map { (value, label) -> Triple(value, t(label), dot()) }
                fun show() = choices.forEach { (value, _, dot) -> dot.isChecked = session.replace == value }
                for ((value, label, dot) in choices) addView(ListRows.row(context, null, label, null, dot) { session.replace = value; show() }.view)
                show()
            }
            if (s.edited) {
                addView(ListRows.gap(context))
                val keep = AppUi.switch(context).apply { isChecked = session.keepEdits; setOnCheckedChangeListener { _, on -> session.keepEdits = on } }
                addView(ListRows.row(context, null, t("extensions_keep_edits"), null, keep) { keep.toggle() }.view)
            }
        }
        warning?.let(ToolViews::warn)
        val b = AlertDialog.Builder(this)
        AppUi.title(b, t(if (old == null) "extensions_install_title" else if (s.downgrade) "extensions_older_title" else "extensions_update_title"))
        ask(b.setView(view)
            .setPositiveButton(t(if (old == null || s.downgrade) "extensions_install" else "extensions_update")) { _, _ -> session.install(applicationContext) }
            .setNegativeButton(android.R.string.cancel) { d, _ -> d.cancel() }
            .setOnCancelListener { cancelInstall() })
    }

    /** Kółko wyboru na końcu wiersza; klika się cały wiersz. */
    private fun dot() = RadioButton(this).apply { isClickable = false; isFocusable = false; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** Pominięte błędne elementy z powodami (pierwsze [MAX_REASONS]) albo null. */
    private fun skipped(m: ExtensionContent): String? {
        if (m.problems.isEmpty()) return null
        val lines = m.problems.entries.take(MAX_REASONS).map { (key, e) -> "• " + key.substringAfter('/').removeSuffix("#") + ": " + ExtensionErrors.reason(this, e) }
        return t("extensions_skipped", m.problems.size) + "\n" + lines.joinToString("\n") + if (m.problems.size > MAX_REASONS) "\n…" else ""
    }

    private fun showFetch(f: InstallSession.Fetch) {
        showProgress(t("extensions_fonts_title"), f.todo.size)
        updateFetch(f)
    }

    /** Okno z opisem i paskiem ([fetchViews]); „Anuluj” przerywa instalację. */
    private fun showProgress(title: String, size: Int) {
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = size
            progressTintList = android.content.res.ColorStateList.valueOf(AppUi.dialogColors(context)[4])
            indeterminateTintList = progressTintList
        }
        val text = TextView(this).apply { textSize = 14f; setPadding(0, 0, 0, dp(12)) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(12), dp(24), dp(8))
            addView(text); addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        AppUi.applyFont(box)
        fetchViews = text to bar
        ask(AppUi.title(AlertDialog.Builder(this), title).setView(box)
            .setNegativeButton(android.R.string.cancel) { d, _ -> d.cancel() }
            .setOnCancelListener { cancelInstall() })
        dialog?.setCanceledOnTouchOutside(false)
    }

    private fun updateFetch(f: InstallSession.Fetch) {
        val (text, bar) = fetchViews ?: return
        text.text = t("extensions_fonts_progress", minOf(f.done + 1, f.todo.size), f.todo.size, f.todo[minOf(f.done, f.todo.size - 1)].label)
        bar.progress = f.done
    }

    /** Część czcionek się nie pobrała: powód przy każdej i decyzja – ponowić, zainstalować bez nich albo zrezygnować. */
    private fun confirmMissing(f: InstallSession.Fetch) {
        ask(AppUi.title(AlertDialog.Builder(this), t("extensions_fonts_failed", f.failed.size, f.all.size))
            .setView(ListRows.dialog(this) {
                for ((s, e) in f.failed) addView(ListRows.row(context, typeIcon("fonts"), s.label, GoogleFonts.reason(context, s, e)).view)
                addView(ListRows.gap(context))
                addView(ListRows.note(context, t("extensions_fonts_failed_note")))
            })
            .setPositiveButton(t("generic_retry")) { _, _ -> InstallSession.retryFonts(applicationContext) }
            .setNeutralButton(t("extensions_fonts_anyway")) { _, _ -> InstallSession.loadPrograms(applicationContext) }
            .setNegativeButton(android.R.string.cancel) { d, _ -> d.cancel() }
            .setOnCancelListener { cancelInstall() })
    }

    private fun showLoad(l: InstallSession.Load) {
        showProgress(t("catalog_downloading", l.name), 100)
        Programs.job?.let(::updateLoad)
    }

    private fun updateLoad(job: Programs.Job) {
        val (text, bar) = fetchViews ?: return
        text.text = ToolViews.progress(this, job)
        bar.progress = job.percent
        bar.isIndeterminate = job.percent == 100
    }

    /** Pobrana część zostaje, więc ponowienie zaczyna od niej. */
    private fun confirmLoad(l: InstallSession.Load) {
        ask(AppUi.title(AlertDialog.Builder(this), t("extension_err_title")).setMessage(l.problem)
            .setPositiveButton(t("generic_retry")) { _, _ -> InstallSession.loadPrograms(applicationContext) }
            .setNegativeButton(android.R.string.cancel) { d, _ -> d.cancel() }
            .setOnCancelListener { cancelInstall() })
    }

    // --- pomocnicze -------------------------------------------------------------------------------------------

    protected fun ask(b: AlertDialog.Builder) { dialog = AppUi.show(b) }

    private companion object { const val MAX_REASONS = 5 }
}
