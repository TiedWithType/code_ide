package com.code.ide.editor

import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.extension.ExtensionCatalogActivity
import com.code.ide.tools.BunRun
import com.code.ide.tools.Programs
import com.code.ide.tools.RunActivity
import com.code.ide.tools.Tools
import com.code.ide.ui.AppUi
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import java.io.File
import java.io.IOException

/** „Uruchom” dla JavaScriptu i TypeScriptu (program z rozszerzenia, np. Bun) oraz package.json (skrypty). */
object RunAction {
    private val SCRIPT = mapOf("javascript" to "js", "typescript" to "ts", "jsx" to "jsx", "tsx" to "tsx")

    private fun packageJson(d: Document) = d.isLocal() && d.getPath() != null && d.getName() == "package.json"
    private fun script(a: CodeActivity, d: Document) = Tools.language(d, a) in SCRIPT

    private fun tool(a: CodeActivity) = Tools.all(a).firstOrNull { it.tool.program != null }

    fun suits(a: CodeActivity, d: Document?) = d != null && (script(a, d) || packageJson(d))

    /** Przycisk nagłówka zamiast podglądu: tylko przy włączonym programie. */
    fun button(a: CodeActivity, d: Document) = script(a, d) && tool(a)?.runs == true

    fun show(a: CodeActivity) {
        val d = a.compatDocument() as? Document ?: return
        if (!suits(a, d)) return Notice.show(a, AppUi.text(a, "run_unsupported"), group = RunActivity.GROUP)
        val tool = tool(a)
            ?: return Notice.show(a, AppUi.text(a, "run_no_tool"), action = AppUi.text(a, "extensions_title"), group = RunActivity.GROUP) { ExtensionCatalogActivity.open(a) }
        if (!tool.runs) return Notice.show(a, AppUi.text(a, "format_off", tool.name), action = AppUi.text(a, "extensions_tools"), group = RunActivity.GROUP) { FormatAction.openTools(a) }
        val program = Programs.file(a, tool.tool.program!!)
        val path = d.getPath()
        when {
            path == null || !d.isLocal() -> copy(a, d)?.let { open(a, program, it) }
            d.changed() -> FileActions.save(a) { open(a, program, File(path)) }
            else -> open(a, program, File(path))
        }
    }

    /** Niezapisany plik i plik z innej aplikacji: kopia w pamięci podręcznej, bez folderu obok. */
    private fun copy(a: CodeActivity, d: Document): File? = try {
        val name = d.getName().takeIf { d.getPath() != null && Regex("[\\w.-]+\\.[cm]?[jt]sx?").matches(it) } ?: ("file." + SCRIPT[Tools.language(d, a)])
        File(File(a.cacheDir, "run").apply { mkdirs() }, name).apply { writeText(d.getText()) }
    } catch (e: IOException) {
        AppLog.w("CodeIDE", "RunAction", e)
        Notice.show(a, AppUi.text(a, "run_failed"), group = RunActivity.GROUP)
        null
    }

    private fun open(a: CodeActivity, program: File, file: File) {
        val folder = file.absoluteFile.parentFile ?: return
        val dir = BunRun.project(folder) ?: folder
        val scripts = file.name == "package.json"
        val command = if (scripts) "install" else BunRun.command(file, dir)
        fun go(start: Boolean) { if (!a.isFinishing) RunActivity.open(a, RunActivity.Target(program, dir, file.takeUnless { scripts }, command, start)) }
        val running = BunRun.current?.takeIf { it.running } ?: return go(!scripts)
        if (running.dir == dir && (scripts || running.command == command)) return go(false)
        AppUi.confirm(a, AppUi.text(a, "run_busy"), running.command, AppUi.text(a, "run_stop"),
            other = AppUi.text(a, "base_syntax_show") to { RunActivity.open(a) }) {
            running.stop()
            fun wait() { if (running.running) Ui.main.postDelayed(::wait, 100) else go(!scripts) }
            wait()
        }
    }
}
