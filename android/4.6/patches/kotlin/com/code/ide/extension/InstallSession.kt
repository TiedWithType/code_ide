package com.code.ide.extension

import android.content.Context
import com.code.ide.theme.ThemeFonts
import com.code.ide.tools.Programs
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.GoogleFonts
import java.io.IOException

/**
 * Instalacja w toku, jedna naraz: sprawdzenie w tle ([job]) → zgoda ([staged]) → czcionki Google ([fetching]) → programy narzędzi ([loading]) → zapis.
 * Trwa dłużej niż ekran, więc nie gubi jej ani obrót, ani powrót do poprzedniego ekranu. Wszystko poza samą pracą – tylko na wątku interfejsu.
 */
object InstallSession {
    /** Ekran, który pokazuje stan i pyta użytkownika. */
    interface Screen {
        /** Koniec sprawdzania; [close] – okno sprawdzania do zamknięcia. */
        fun onChecked(close: Boolean)
        /** Następny krok: okno poprzedniego jest nieaktualne. */
        fun onStep()
        fun onProgress()
        fun onInstalled(content: ExtensionContent, saved: Boolean)
    }

    /** Sprawdzanie rozszerzenia; [label] – nazwa w oknie (null = bez okna). */
    class Job(val label: String?) { @Volatile var cancelled = false }

    /** Pobieranie czcionek Google przed instalacją: [all] – brakujące na początku, [todo] – w tym podejściu (ponowienie: tylko nieudane). */
    class Fetch(val all: List<GoogleFonts.Spec>, val todo: List<GoogleFonts.Spec>) {
        var done = 0
        var finished = false
        val failed = ArrayList<Pair<GoogleFonts.Spec, String>>()
        @Volatile var cancelled = false
    }

    /** Pobieranie programu narzędzia [name]; [problem] – nie udało się i czeka na decyzję. */
    class Load(val name: String) { var problem: String? = null }

    var screen: Screen? = null
    var job: Job? = null; private set
    var staged: ExtensionStore.Staged? = null; private set
    var error: String? = null; private set
    var fetching: Fetch? = null; private set
    var loading: Load? = null; private set
    /** [staged] pochodzi z przeglądarki, która pokazała już jego opis. */
    var described = false; private set
    /** Wybory w oknie instalacji: „Zastąp” zamiast „Scal” (null = jeszcze nie wybrano) i zachowanie zmian użytkownika. */
    var replace: Boolean? = null
    var keepEdits = true

    fun takeError(): String? = error.also { error = null }

    /** Ekran znika; [closed] – na dobre, więc nikt już nie odpowie na pytanie. */
    fun leave(s: ExtensionInstallActivity, closed: Boolean) {
        if (screen !== s) return
        screen = null
        if (closed) drop(s.applicationContext)
    }

    /** Przerywa instalację i sprząta po niej. */
    fun drop(app: Context) {
        loading?.let { loading = null; Programs.cancel() }
        job?.let { it.cancelled = true; job = null }
        staged?.dir?.deleteRecursively()
        staged = null
        fetching?.let { f ->
            f.cancelled = true; fetching = null
            if (f.finished) ThemeFonts.deleteUnused(app, f.all)
        }
    }

    fun stage(app: Context, label: String?, work: (Context, Job) -> ExtensionStore.Staged): Job {
        drop(app); error = null; replace = null; keepEdits = true; described = label != null
        val j = Job(label)
        job = j
        Thread({
            var result: ExtensionStore.Staged? = null
            var problem: String? = null
            try {
                val s = work(app, j)
                val foreign = s.content.manifest.tools.values.mapNotNull { it.program }.firstOrNull { !Programs.supported(it) }
                if (foreign == null) result = s
                else { s.dir.deleteRecursively(); problem = AppUi.text(app, "program_cpu", foreign.abi, foreign.cpu.joinToString()) }
            } catch (e: ExtensionError) { problem = ExtensionErrors.message(app, e) } catch (e: Throwable) {   // brak miejsca, błąd odczytu, brak pamięci
                AppLog.e("CodeIDE", "import rozszerzenia", e)
                problem = AppUi.text(app, if (e is IOException) "extension_err_save" else "extension_err_read")
            }
            Ui.main.post {
                if (job !== j) { result?.dir?.deleteRecursively(); return@post }   // anulowane
                job = null; staged = result; error = problem
                screen?.onChecked(label != null) ?: abandon(app)
            }
        }, "ExtensionImport").start()
        return j
    }

    /** Ekran zamknięty w trakcie: nikt już nie odpowie na pytanie. */
    private fun abandon(app: Context) { drop(app); error = null }

    /** Po zgodzie: czcionki Google są pobierane i sprawdzane przed instalacją, żeby po niej od razu działały; bez nich – od razu dalej. */
    fun install(app: Context) {
        val s = staged ?: return
        val missing = Extensions.googleFonts(s.content).filter { GoogleFonts.typeface(app, it) == null }
        if (missing.isEmpty()) loadPrograms(app) else fetchFonts(app, missing, missing)
    }

    fun retryFonts(app: Context) { fetching?.let { f -> fetchFonts(app, f.all, f.failed.map { it.first }) } }

    private fun fetchFonts(app: Context, all: List<GoogleFonts.Spec>, todo: List<GoogleFonts.Spec>) {
        val f = Fetch(all, todo)
        fetching = f
        screen?.onStep()
        Thread({
            for ((i, spec) in todo.withIndex()) {
                if (f.cancelled) break
                val problem = GoogleFonts.download(app, spec)
                Ui.main.post {
                    f.done = i + 1
                    if (problem != null) f.failed.add(spec to problem)
                    if (fetching === f) screen?.onProgress()
                }
            }
            Ui.main.post {
                f.finished = true
                when {
                    fetching !== f -> if (fetching == null) ThemeFonts.deleteUnused(app, all)   // anulowane w trakcie: bez pobranych już czcionek
                    screen == null -> abandon(app)
                    skipBroken(app, f) && f.failed.isEmpty() -> loadPrograms(app)
                    else -> screen?.onStep()
                }
            }
        }, "ExtensionFonts").start()
    }

    /** Czcionki, których na pewno nie ma, są pomijane bez pytania; w [Fetch.failed] zostają te do ponowienia. False = nic by nie zostało ([error]). */
    private fun skipBroken(app: Context, f: Fetch): Boolean {
        val s = staged ?: return false
        val broken = f.failed.filter { GoogleFonts.permanent(it.second) }.associate { (spec, e) -> spec.fileName to e }
        if (broken.isEmpty()) return true
        f.failed.removeAll { it.first.fileName in broken }
        val bad = s.content.manifest.fonts.mapNotNull { (label, entry) ->
            broken[GoogleFonts.parse(entry)?.fileName]?.let { label to ExtensionArchive.fontError(entry, it) }
        }.toMap()
        if (s.skipFonts(bad)) return true
        drop(app)
        error = ExtensionErrors.message(app, bad.values.first())
        return false
    }

    /** Programy narzędzi są częścią instalacji: rozszerzenie zapisuje się dopiero, gdy działają. Pobrana część zostaje, więc ponowienie zaczyna od niej. */
    fun loadPrograms(app: Context) {
        val s = staged ?: return
        val tool = s.content.manifest.tools.values.firstOrNull { it.program?.let { p -> !Programs.ready(app, p) } == true } ?: return finish(app, s)
        val l = Load(tool.name)
        loading = l
        screen?.onStep()
        Programs.download(app, tool.program!!, s.scripts(tool), { if (loading === l) screen?.onProgress() }) { problem ->
            when {
                loading !== l -> {}
                screen == null -> drop(app)
                problem == null -> { loading = null; loadPrograms(app) }
                else -> { l.problem = problem; screen?.onStep() }
            }
        }
    }

    private fun finish(app: Context, s: ExtensionStore.Staged) {
        staged = null; fetching = null; loading = null
        val saved = try {
            Extensions.commit(app, s, replace == true, keepEdits)
            // zgoda na program padła w oknie instalacji; wyłączony przez użytkownika zostaje wyłączony
            val store = Extensions.store(app); val id = s.content.manifest.id
            for (tool in s.content.manifest.tools.values) if (tool.program != null && store.find(id)?.tool(tool.name)?.let { it.on || it.approved.isEmpty() } == true) store.setTool(id, tool.name, true)
            true
        } catch (e: IOException) { AppLog.e("CodeIDE", "extensions", e); false }
        screen?.onInstalled(s.content, saved)
    }
}
