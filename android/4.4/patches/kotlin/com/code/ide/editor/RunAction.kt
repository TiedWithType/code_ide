package com.code.ide.editor

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.extension.ExtensionCatalogActivity
import com.code.ide.preview.ContentPreview
import com.code.ide.tools.BunRun
import com.code.ide.tools.Programs
import com.code.ide.tools.Run
import com.code.ide.tools.RunActivity
import com.code.ide.tools.Termux
import com.code.ide.tools.Tools
import com.code.ide.ui.AppUi
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import java.io.File
import java.io.IOException

/**
 * „Uruchom” dla JavaScriptu, TypeScriptu, stron HTML i package.json: pliki widoczne dla aplikacji przez program z rozszerzenia (Bun),
 * pliki z folderu Termuksa w Termuksie.
 */
object RunAction {
    private const val REQ_TERMUX = 21412
    private const val WAIT = 700L
    private const val LIMIT = 20_000L

    private fun packageJson(d: Document) = d.getPath() != null && d.getName() == "package.json"
    private fun script(a: CodeActivity, d: Document) = Tools.language(d, a) in Tools.SCRIPTS
    private fun page(a: CodeActivity, d: Document) = (d.getPath() == null || d.getExtension().equals("html", true)) && d.previewKind(a) == ContentPreview.Kind.HTML

    private fun tool(a: CodeActivity) = Tools.all(a).firstOrNull { it.tool.program != null }

    fun suits(a: CodeActivity, d: Document?) = d != null && (packageJson(d) || script(a, d) || page(a, d))

    /** Przycisk nagłówka zamiast podglądu: tylko gdy jest czym uruchomić. */
    fun button(a: CodeActivity, d: Document) = suits(a, d) && (Termux.file(d) != null || tool(a)?.runs == true && (d.isLocal() || script(a, d)))

    private fun say(a: CodeActivity, id: String) = Notice.show(a, AppUi.text(a, id), group = RunActivity.GROUP)

    fun show(a: CodeActivity) {
        val d = a.compatDocument() as? Document ?: return
        if (!suits(a, d)) return say(a, "run_unsupported")
        Termux.file(d)?.let { return termux(a, d, it) }
        val tool = tool(a)
            ?: return Notice.show(a, AppUi.text(a, "run_no_tool"), action = AppUi.text(a, "extensions_title"), group = RunActivity.GROUP) { ExtensionCatalogActivity.open(a) }
        if (!tool.runs) return Notice.show(a, AppUi.text(a, "format_off", tool.name), action = AppUi.text(a, "extensions_tools"), group = RunActivity.GROUP) { FormatAction.openTools(a) }
        val program = Programs.file(a, tool.tool.program!!)
        val path = d.getPath()
        when {
            path != null && !d.isLocal() && !script(a, d) -> say(a, "run_elsewhere")   // strona i package.json bez plików obok nie mają sensu
            path == null || !d.isLocal() -> copy(a, d)?.let { bun(a, program, it) }
            d.changed() -> FileActions.save(a) { bun(a, program, File(path)) }
            else -> bun(a, program, File(path))
        }
    }

    /** Niezapisany plik i plik z innej aplikacji: kopia w pamięci podręcznej, bez folderu obok. */
    fun copy(a: CodeActivity, d: Document): File? = try {
        val name = d.getName().takeIf { d.getPath() != null && Regex("[\\w.-]+\\.([cm]?[jt]sx?|html?)").matches(it) } ?: ("file." + (Tools.SCRIPTS[Tools.language(d, a)] ?: "html"))
        File(File(a.cacheDir, "run").apply { mkdirs() }, name).apply { writeText(d.getText()) }
    } catch (e: IOException) {
        AppLog.w("CodeIDE", "RunAction", e)
        say(a, "run_failed")
        null
    }

    private fun bun(a: CodeActivity, program: File, file: File) {
        val folder = file.absoluteFile.parentFile ?: return
        val dir = BunRun.project(folder) ?: folder
        val scripts = file.name == "package.json"
        val command = if (scripts) BunRun.first(BunRun.json(dir) ?: "{}", File(dir, "node_modules").isDirectory) else BunRun.command(file, dir)
        open(a, BunRun.Place(program, dir, file.takeUnless { scripts }), command, scripts, BunRun.html(file))
    }

    private fun termux(a: CodeActivity, d: Document, file: File) {
        if (!Termux.permitted(a)) return a.requestPermissions(arrayOf(Termux.PERMISSION), REQ_TERMUX)
        if (d.changed()) FileActions.save(a) { look(a, d, file) } else look(a, d, file)
    }

    /** Odpowiedź na pytanie o zgodę na polecenia w Termuksie. */
    fun permission(a: CodeActivity, request: Int, results: IntArray) {
        if (request != REQ_TERMUX || results.isEmpty()) return
        if (results[0] == PackageManager.PERMISSION_GRANTED) return show(a)
        if ((a.compatDocument() as? Document)?.let { page(a, it) } == true) return EditCommands.openInBrowser(a)
        Notice.show(a, AppUi.text(a, "run_termux_denied"), action = AppUi.text(a, "run_termux_settings"), group = RunActivity.GROUP) {
            a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", a.packageName, null)))
        }
    }

    /** Pytanie Termuksa o projekt i programy zwykle trwa ułamek sekundy, dłużej przy jego pierwszym starcie. Strona bez Buna w Termuksie otwiera się w przeglądarce jako plik. */
    private fun look(a: CodeActivity, d: Document, file: File) {
        var waits = true
        fun end(id: String?) { waits = false; Notice.drop(RunActivity.GROUP); if (id != null) say(a, id) }
        val ok = Termux.look(a, file) { place, error ->
            if (!waits || a.isFinishing) return@look
            val command = place?.command()
            if (place != null && command == null && BunRun.html(file)) { end(null); if (a.compatDocument() === d) EditCommands.openInBrowser(a); return@look }
            end(when {
                error != null && "allow-external-apps" in error -> "run_termux_off"
                place == null -> "run_termux_failed"
                command == null -> "run_termux_no_tool"
                else -> null
            })
            if (place != null && command != null) open(a, place, command, file.name == "package.json", BunRun.html(file))
        }
        if (!ok) return end("run_termux_failed")
        Ui.main.postDelayed({ if (waits) say(a, "run_termux_wait") }, WAIT)
        Ui.main.postDelayed({ if (waits) end("run_termux_silent") }, LIMIT)
    }

    /** Skrypty z package.json ([scripts]) czekają na wybór, plik startuje od razu. */
    private fun open(a: CodeActivity, place: Run.Place, command: String, scripts: Boolean, page: Boolean) {
        fun go(start: Boolean) { if (!a.isFinishing) RunActivity.open(a, RunActivity.Target(place, command, start, page)) }
        val running = Run.current?.takeIf { it.running } ?: return go(!scripts)
        if (running.dir == place.dir && (scripts || running.command == command)) return go(false)
        AppUi.confirm(a, AppUi.text(a, "run_busy"), running.command, AppUi.text(a, "run_stop"),
            other = AppUi.text(a, "base_syntax_show") to { RunActivity.open(a) }) {
            running.stop()
            fun wait() { if (running.running) Ui.main.postDelayed(::wait, 100) else go(!scripts) }
            wait()
        }
    }
}
