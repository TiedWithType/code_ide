package com.code.ide.editor

import android.content.Intent
import android.os.Environment
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.extension.ExtensionCatalogActivity
import com.code.ide.files.AppSpace
import com.code.ide.preview.ContentPreview
import com.code.ide.termux.Termux
import com.code.ide.termux.TermuxActivity
import com.code.ide.tools.BunRun
import com.code.ide.tools.PackageScripts
import com.code.ide.tools.Programs
import com.code.ide.tools.ToolsEngine
import com.code.ide.ui.AppUi
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.PathGuard
import java.io.File
import java.io.IOException

/** „Uruchom” dla JavaScriptu, TypeScriptu, stron HTML i package.json programem z rozszerzenia (Bun). */
object RunAction {
    private fun packageJson(d: Document) = d.getPath() != null && d.getName() == "package.json"
    private fun script(a: CodeActivity, d: Document) = ToolsEngine.language(d, a) in ToolsEngine.SCRIPTS
    private fun page(a: CodeActivity, d: Document) = (d.getPath() == null || d.getExtension().equals("html", true)) && ContentPreview.kind(d, a) == ContentPreview.Kind.HTML

    private fun tool(a: CodeActivity) = ToolsEngine.all(a).firstOrNull { it.engine }

    fun suits(a: CodeActivity, d: Document?) = d != null && (packageJson(d) || script(a, d) || page(a, d))

    /** Przycisk nagłówka zamiast podglądu: tylko gdy jest czym uruchomić. */
    fun button(a: CodeActivity, d: Document) = suits(a, d) && (Termux.on(a) || tool(a)?.runs == true) && (d.isLocal() || script(a, d))

    /** Skrypty package.json podkreślone w edytorze; puste, gdy nie ma czym ich uruchomić. */
    fun scripts(a: CodeActivity, text: CharSequence): List<PackageScripts.Script> {
        val d = a.compatDocument() ?: return emptyList()
        return if (packageJson(d) && text.length <= PackageScripts.MAX && button(a, d)) PackageScripts.find(text) else emptyList()
    }

    private fun say(a: CodeActivity, id: String) = Notice.show(a, AppUi.text(a, id), group = TerminalTab.GROUP)

    /** Program z rozszerzenia; null po komunikacie, czego brakuje. */
    private fun program(a: CodeActivity): File? {
        val tool = tool(a)
        if (tool == null) Notice.show(a, AppUi.text(a, "run_no_tool"), action = AppUi.text(a, "extensions_title"), group = TerminalTab.GROUP) { ExtensionCatalogActivity.open(a) }
        else if (!tool.runs) Notice.show(a, AppUi.text(a, "format_off", tool.name), action = AppUi.text(a, "extensions_tools"), group = TerminalTab.GROUP) { FormatAction.openTools(a) }
        else return Programs.file(a, tool.tool.program!!)
        return null
    }

    /** Czym uruchamiać: null – powłoka Termuksa, plik – Bun z rozszerzenia; gdy czegoś brakuje, zamiast [go] komunikat albo ekran połączenia z Termuksem. */
    private fun engine(a: CodeActivity, go: (File?) -> Unit) {
        if (!Termux.on(a)) program(a)?.let(go)
        else if (Termux.ready(a)) go(null)
        else a.startActivity(Intent(a, TermuxActivity::class.java))
    }

    private fun local(d: Document?) = d?.takeIf { it.isLocal() }?.getPath()?.let { File(it).absoluteFile }

    /** Folder terminala: projekt bieżącego pliku (najbliższy package.json), folder pliku, a bez zapisanego pliku pamięć telefonu. */
    fun folder(a: CodeActivity): File = local(a.compatDocument())?.parentFile?.let { BunRun.project(it) ?: it } ?: Environment.getExternalStorageDirectory()

    /** „Otwórz terminal”. Działające polecenie zostaje: terminal jest jeden. */
    fun terminal(a: CodeActivity) {
        if (a.terminal.running) return a.terminal.show()
        val d = a.compatDocument()
        engine(a) { a.terminal.open(TerminalTab.Target(it, folder(a), local(d)?.takeIf { suits(a, d) && !packageJson(d!!) })) }
    }

    /** [script] – skrypt z package.json uruchamiany od razu; bez niego polecenie czeka na Enter albo wybór. */
    fun show(a: CodeActivity, script: String? = null) {
        val d = a.compatDocument() ?: return
        if (!suits(a, d)) return say(a, "run_unsupported")
        engine(a) { show(a, d, it, script) }
    }

    private fun show(a: CodeActivity, d: Document, program: File?, script: String?) {
        val path = d.getPath()
        when {
            path != null && !d.isLocal() && !script(a, d) -> say(a, "run_elsewhere")   // strona i package.json bez plików obok nie mają sensu
            program == null && (path == null || !d.isLocal() || PathGuard.contains(path, a.dataDir.path)) -> say(a, "termux_cannot_see")
            path == null || !d.isLocal() -> copy(a, d)?.let { open(a, program, it) }
            d.changed() && !FormatAction.onlyExpanded(d) -> FileActions.save(a) { open(a, program, File(path), script) }
            else -> open(a, program, File(path), script)
        }
    }

    /** Niezapisany plik i plik z innej aplikacji: jedna kopia w pamięci podręcznej, bez folderu obok; poprzednie znikają. */
    fun copy(a: CodeActivity, d: Document): File? = try {
        val name = d.getName().takeIf { d.getPath() != null && Regex("[\\w.-]+\\.([cm]?[jt]sx?|html?)").matches(it) } ?: ("file." + (ToolsEngine.SCRIPTS[ToolsEngine.language(d, a)] ?: "html"))
        val dir = File(a.cacheDir, "run").apply { mkdirs() }
        if (BunRun.current?.running != true) dir.listFiles()?.forEach { if (it.name != name) AppSpace.delete(it) }
        File(dir, name).apply { writeText(d.getText()) }
    } catch (e: IOException) {
        AppLog.w("CodeIDE", "RunAction", e)
        say(a, "run_failed")
        null
    }

    private fun open(a: CodeActivity, program: File?, file: File, script: String? = null) {
        val folder = file.absoluteFile.parentFile ?: return
        val dir = BunRun.project(folder) ?: folder
        val scripts = file.name == "package.json" && script == null
        val command = "bun " + if (script != null) "run " + BunRun.quote(script) else if (scripts) BunRun.first(dir) else BunRun.command(file, dir)
        fun go(start: Boolean) { if (!a.isFinishing) a.terminal.open(TerminalTab.Target(program, dir, file.takeUnless { it.name == "package.json" }, command, start, BunRun.html(file))) }
        if (program == null) return go(!scripts)   // o działający program pyta karta terminala
        val running = BunRun.current?.takeIf { it.running } ?: return go(!scripts)   // skrypty z package.json czekają na wybór, plik startuje od razu
        fun wait() { if (running.running) Ui.main.postDelayed(::wait, 100) else go(!scripts) }
        if (running.stopped) return wait()
        if (running.dir == dir && (scripts || running.command == command)) return go(false)
        Dialogs.confirm(a, AppUi.text(a, "run_busy"), running.command, AppUi.text(a, "run_stop"),
            other = AppUi.text(a, "base_syntax_show") to { a.terminal.show() }) {
            running.stop()
            wait()
        }
    }
}
