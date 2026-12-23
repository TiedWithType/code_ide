package com.code.ide.plugin

import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.TextView
import com.code.ide.emmet.SnippetText
import com.code.ide.storage.FileTransferActivity
import com.code.ide.theme.ThemeFonts
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.GoogleFonts
import java.io.IOException

/**
 * Instalacja pluginu z pliku ([PluginsActivity]) albo z repozytorium ([PluginCatalogActivity]): sprawdzenie w tle, pytania, czcionki Google,
 * zapis. Stan jest wspólny dla obu ekranów i czeka na decyzję w [staged], więc nie gubi go ani obrót, ani powrót do poprzedniego ekranu.
 */
abstract class PluginInstallActivity : FileTransferActivity() {
    protected var dialog: AlertDialog? = null
    private var fetchViews: Pair<TextView, ProgressBar>? = null

    /** Ekran odbiera wynik instalacji (szczegóły pluginu – nie). */
    protected open val installs: Boolean get() = true

    protected abstract fun rebuild()

    /** Spisy repozytoriów są w pamięci; false = są czytane w tle, a ekran odświeży się sam. */
    protected fun catalogsReady() = PluginRepos.load(this) { if (!isFinishing && !isDestroyed) rebuild() }

    /** Wybory w otwartym oknie importu – przeżywają obrót ekranu. */
    private var replace: Boolean? = null
    private var keepEdits = true

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state != null && state.containsKey("replace")) replace = state.getBoolean("replace")
        keepEdits = state?.getBoolean("keepEdits", true) ?: true
        if (installs) live = this
    }

    override fun onResume() {
        super.onResume()
        rebuild()
        if (installs && !isFinishing) { live = this; takeResult() }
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

    protected fun counts(c: Map<String, Int>): List<String> = PluginCatalog.TYPES.mapNotNull { k -> c[k]?.takeIf { it > 0 }?.let { t("plugins_$k") + ": " + it } }

    /** Liczba elementów każdego rodzaju, wiersz na rodzaj. */
    protected fun LinearLayout.countRows(c: Map<String, Int>) {
        for (k in PluginCatalog.TYPES) c[k]?.takeIf { it > 0 }?.let { addView(ListRows.row(context, typeIcon(k), t("plugins_$k"), null, Ui.text(context, it.toString(), 16f, false, Ui.secondary(context))).view) }
    }

    protected fun typeIcon(type: String): String = when (type) {
        "themes" -> "ic_set_theme"
        "fonts" -> "ic_set_font"
        "syntax" -> "ic_set_syntax"
        "snippets" -> "ic_assist_emmet"
        "blocks" -> "ic_assist_snippet"
        else -> "ic_plugin"
    }

    /** Ikona zawartości; kilka różnych rodzajów – plugin (snippety Emmet i bloki kodu to jeden rodzaj). */
    protected fun icon(types: Collection<String>): String = typeIcon((types.toSet() - "blocks").ifEmpty { types.toSet() }.singleOrNull() ?: "")

    protected fun alsoOff(lost: List<PluginStore.Plugin>) = t("plugins_also_off", lost.joinToString { it.manifest.name })

    protected val busy get() = job != null

    /** [work] w tle sprawdza plugin; [label] = nazwa w oknie z „Anuluj” (null = bez okna, ekran pokazuje [busy]). */
    protected fun stage(label: String?, work: (Context, Job) -> PluginStore.Staged) {
        val app = applicationContext
        drop(app); error = null; replace = null; keepEdits = true; described = label != null
        val j = Job(label)
        job = j
        Thread({
            var result: PluginStore.Staged? = null
            var problem: String? = null
            try { result = work(app, j) } catch (e: PluginError) { problem = message(app, e) } catch (e: Throwable) {   // brak miejsca, błąd odczytu, brak pamięci
                AppLog.e("CodeIDE", "import pluginu", e)
                problem = AppUi.text(app, if (e is IOException) "plugin_err_save" else "plugin_err_read")
            }
            Ui.main.post {
                if (job !== j) { result?.dir?.deleteRecursively(); return@post }   // anulowane
                job = null; staged = result; error = problem
                // ekran zamknięty w trakcie: nikt już nie odpowie na pytanie
                if (live == null) { drop(app); error = null }
                else live?.run { if (label != null) { dialog?.dismiss(); dialog = null }; rebuild(); takeResult() }
            }
        }, "PluginImport").start()
        if (label != null) showJob(j)
    }

    private fun showJob(j: Job) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(12), dp(24), dp(8))
            addView(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                isIndeterminate = true
                indeterminateTintList = android.content.res.ColorStateList.valueOf(AppUi.dialogColors(context)[4])
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        ask(AppUi.title(AlertDialog.Builder(this), t("catalog_downloading", j.label)).setView(box)
            .setNegativeButton(android.R.string.cancel) { d, _ -> d.cancel() }
            .setOnCancelListener { drop(applicationContext) })
        dialog?.setCanceledOnTouchOutside(false)
    }

    protected fun takeResult() {
        if (dialog?.isShowing == true) return
        error?.let {
            error = null
            ask(AppUi.title(AlertDialog.Builder(this), t("plugin_err_title")).setMessage(it).setPositiveButton(android.R.string.ok, null))
            return
        }
        job?.takeIf { it.label != null }?.let { showJob(it); return }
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
        val store = Plugins.store(this)
        if (replace == null && s.conflicts.isNotEmpty()) replace = old?.state?.replaces?.isNotEmpty() == true   // aktualizacja: jak poprzednio
        val view = ListRows.dialog(this) {
            fun note(text: String) = addView(ListRows.note(context, text))
            // z przeglądarki: autor i opis były w oknie przed pobraniem
            addView(ListRows.row(context, icon(s.content.counts.filterValues { it > 0 }.keys), m.name, listOfNotNull(t("plugins_version", m.version), m.author.takeIf { !described }).joinToString(" · ")).view)
            if (m.description.isNotEmpty() && !described) note(m.description)
            old?.let { addView(ListRows.row(context, "ic_set_info", t("plugins_installed_version", it.manifest.version), null).view) }
            if (!described) note(t("plugins_import_risk"))
            addView(ListRows.header(context, t("plugins_contents")))
            countRows(s.content.counts)
            listOfNotNull(store.replacedBy(s)?.let { t("plugins_will_replace", it.manifest.name) }, store.missing(s).takeIf { it.isNotEmpty() }?.let { t("plugins_will_miss", it.sorted().joinToString()) },
                store.dependents(s).takeIf { it.isNotEmpty() }?.let(::alsoOff), skipped(s.content)).forEach(::note)
            if (s.conflicts.isNotEmpty()) {
                addView(ListRows.header(context, t("plugins_conflicts", s.conflicts.size)))
                val choices = listOf(false to "plugins_merge", true to "plugins_replace").map { (value, label) -> Triple(value, t(label), dot()) }
                fun show() = choices.forEach { (value, _, dot) -> dot.isChecked = replace == value }
                for ((value, label, dot) in choices) addView(ListRows.row(context, null, label, null, dot) { replace = value; show() }.view)
                show()
            }
            if (s.edited) {
                addView(ListRows.gap(context))
                val keep = AppUi.switch(context).apply { isChecked = keepEdits; setOnCheckedChangeListener { _, on -> keepEdits = on } }
                addView(ListRows.row(context, null, t("plugins_keep_edits"), null, keep) { keep.toggle() }.view)
            }
        }
        val b = AlertDialog.Builder(this)
        AppUi.title(b, t(if (old == null) "plugins_install_title" else if (s.downgrade) "plugins_older_title" else "plugins_update_title"))
        ask(b.setView(view)
            .setPositiveButton(t(if (old == null || s.downgrade) "plugins_install" else "plugins_update")) { _, _ -> install(s) }
            .setNegativeButton(android.R.string.cancel) { d, _ -> d.cancel() }
            .setOnCancelListener { drop(applicationContext) })
    }

    /** Kółko wyboru na końcu wiersza; klika się cały wiersz. */
    private fun dot() = RadioButton(this).apply { isClickable = false; isFocusable = false; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** Pominięte błędne elementy z powodami (pierwsze [MAX_REASONS]) albo null. */
    private fun skipped(m: PluginContent): String? {
        if (m.problems.isEmpty()) return null
        val lines = m.problems.entries.take(MAX_REASONS).map { (key, e) -> "• " + key.substringAfter('/').removeSuffix("#") + ": " + reason(this, e) }
        return t("plugins_skipped", m.problems.size) + "\n" + lines.joinToString("\n") + if (m.problems.size > MAX_REASONS) "\n…" else ""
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
                val empty = fetching === f && !skipBroken(f)
                when {
                    fetching === f || empty -> live?.run { dialog?.dismiss(); dialog = null; takeResult() } ?: run { drop(app); error = null }
                    fetching == null -> ThemeFonts.deleteUnused(app, all)   // anulowane w trakcie: bez pobranych już czcionek
                }
            }
        }, "PluginFonts").start()
    }

    /** Czcionki, których na pewno nie ma, są pomijane bez pytania; w [Fetch.failed] zostają te do ponowienia. False = nic by nie zostało. */
    private fun skipBroken(f: Fetch): Boolean {
        val broken = f.failed.filter { GoogleFonts.permanent(it.second) }.associate { (s, e) -> s.fileName to e }
        if (broken.isEmpty()) return true
        f.failed.removeAll { it.first.fileName in broken }
        val bad = f.staged.content.manifest.fonts.mapNotNull { (label, entry) ->
            broken[GoogleFonts.parse(entry)?.fileName]?.let { label to PluginArchive.fontError(entry, it) }
        }.toMap()
        if (f.staged.skipFonts(bad)) return true
        drop(applicationContext)
        error = message(applicationContext, bad.values.first())
        return false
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
            .setView(ListRows.dialog(this) {
                for ((s, e) in f.failed) addView(ListRows.row(context, typeIcon("fonts"), s.label, GoogleFonts.reason(context, s, e)).view)
                addView(ListRows.gap(context))
                addView(ListRows.note(context, t("plugins_fonts_failed_note")))
            })
            .setPositiveButton(t("generic_retry")) { _, _ -> fetchFonts(f.staged, f.all, f.failed.map { it.first }) }
            .setNeutralButton(t("plugins_fonts_anyway")) { _, _ -> finishInstall(f.staged) }
            .setNegativeButton(android.R.string.cancel) { d, _ -> d.cancel() }
            .setOnCancelListener { drop(applicationContext) })
    }

    private fun finishInstall(s: PluginStore.Staged) {
        staged = null; fetching = null
        try {
            Plugins.commit(this, s, replace == true, keepEdits)
            val done = t("plugins_done", s.content.manifest.name)
            // wcześniej wymienione w oknie przed instalacją; tu dochodzą te, których nie ma na serwerze
            val bad = s.content.problems.keys.map { it.substringAfter('/').removeSuffix("#") }
            toast(if (bad.isEmpty()) done else done + "\n" + t("plugins_skipped", bad.size) + " " + bad.take(MAX_REASONS).joinToString() + if (bad.size > MAX_REASONS) "…" else "")
        } catch (e: IOException) { AppLog.e("CodeIDE", "pluginy", e); toast(t("plugins_save_failed")) }
        rebuild()
    }

    // --- pomocnicze -------------------------------------------------------------------------------------------

    protected fun ask(b: AlertDialog.Builder) { dialog = AppUi.show(b) }

    companion object {
        // import trwa dłużej niż ekran (obrót); wszystko poza wątkiem importu tylko na wątku interfejsu
        private var live: PluginInstallActivity? = null
        private var job: Job? = null
        private var staged: PluginStore.Staged? = null
        private var error: String? = null
        private const val MAX_REASONS = 5
        /** [staged] pochodzi z przeglądarki, która pokazała już jego opis. */
        private var described = false
        private var fetching: Fetch? = null

        /** Sprawdzanie pluginu w tle. */
        class Job(val label: String?) { @Volatile var cancelled = false }

        /** Pobieranie czcionek Google przed instalacją: [all] – brakujące na początku, [todo] – w tym podejściu (ponowienie: tylko nieudane). */
        private class Fetch(val staged: PluginStore.Staged, val all: List<GoogleFonts.Spec>, val todo: List<GoogleFonts.Spec>) {
            var done = 0
            var finished = false
            val failed = ArrayList<Pair<GoogleFonts.Spec, String>>()
            @Volatile var cancelled = false
        }

        private fun drop(app: android.content.Context) {
            job?.let { it.cancelled = true; job = null }
            staged?.dir?.deleteRecursively()
            staged = null
            fetching?.let { f ->
                f.cancelled = true; fetching = null
                if (f.finished) ThemeFonts.deleteUnused(app, f.all)
            }
        }

        /** Powód odrzucenia: plik (gdy znany) i opis. */
        fun message(c: android.content.Context, e: PluginError): String = reason(c, e).let { if (e.file.isEmpty()) it else e.file + "\n" + it }

        private fun reason(c: android.content.Context, e: PluginError): String {
            val d = e.detail
            val detail = when {
                e.key == "limit" -> AppUi.text(c, "plugin_limit_" + if (d in LIMITS) d else "size")
                e.key == "mode_bad" && (d == "root" || d == "no_rules") -> AppUi.text(c, "custom_modes_err_$d")
                e.key == "snippets_bad" && d.startsWith("import_fail_") -> SnippetText.t(c, d)
                e.key == "snippets_bad" && '|' in d -> SnippetText.problem(c, d)
                else -> d
            }
            val font = e.key.removePrefix("font_").takeIf { e.file.isEmpty() && it != "google" && it != e.key }?.let { r -> GoogleFonts.parse(d)?.let { GoogleFonts.reason(c, it, r) } }
            return font ?: AppUi.text(c, "plugin_err_" + e.key, detail).trim()
        }

        private val LIMITS = setOf("zip", "unpacked", "entries", "themes", "syntax", "fonts", "font_size", "snippets", "snippets_total")
    }
}
