package com.code.ide.editor

import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.textops.LineDiff
import com.code.ide.tools.GitTool
import com.code.ide.tools.ToolHost
import com.code.ide.tools.Tools
import com.code.ide.ui.Gutter
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

/** GIT: paski przy numerach wierszy zmienionych od ostatniego commita ([Gutter]). Treść z commita zostaje w pamięci, więc przy pisaniu Bun nie startuje. */
class GitMarks(private val a: CodeActivity) {
    enum class Kind(val color: Int) { ADDED(0xFF4CAF50.toInt()), CHANGED(0xFF42A5F5.toInt()), /** pod tym wierszem coś usunięto */ DELETED(0xFFFF6B6B.toInt()) }

    /** Plik z ostatniego commita; [text] null – nie było go tam. */
    private class Base(val stamp: String, val text: List<String>?, /** Skrypt nie odpowiedział: następna próba po powrocie do edytora. */ val failed: Boolean)

    /** Numer wiersza od zera → znak; -1 = usunięto przed pierwszym. */
    var lines: Map<Int, Kind> = emptyMap()
        private set
    private var doc: WeakReference<Document>? = null
    /** Ostatnio używane pliki, według ścieżki. */
    private val bases = object : LinkedHashMap<String, Base>(8, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Base>?) = size > 6 }
    private var job: ToolHost.Job? = null
    private var asked: String? = null
    private var generation = 0
    /** Do powrotu z innego ekranu (tylko tam zmieniają się rozszerzenia). */
    private var ready: Lazy<GitTool.Ready?> = lazy { GitTool.ready(a) }
    /** Plik poza repozytorium: nie szuka go po każdej zmianie. */
    private var outside: String? = null
    private val pending = Runnable { check() }

    /** Inna karta albo nowa treść. */
    fun reset() {
        val d = a.compatDocument() as? Document
        if (doc?.get() !== d) { show(emptyMap()); doc = d?.let(::WeakReference) }
        schedule()
    }

    fun changed() = schedule()
    fun resume() {
        ready = lazy { GitTool.ready(a) }; outside = null
        bases.values.removeAll { it.failed }
        schedule()
    }
    fun stop() { generation++; Ui.main.removeCallbacks(pending); job?.cancel(); job = null; asked = null }

    private fun schedule() { generation++; Ui.main.removeCallbacks(pending); Ui.main.postDelayed(pending, DELAY) }

    private fun check() {
        val d = a.compatDocument() as? Document
        if (a.isFinishing || !a.updateLineCount || d == null || !d.isLocal() || d.isLocked() || a.textEditor.length() > Tools.MAX_TEXT) return show(emptyMap())
        val path = d.getPath() ?: return show(emptyMap()); val ready = ready.value ?: return show(emptyMap())
        if (path == outside) return show(emptyMap())
        val text = a.textEditor.text.toString(); val run = generation; val known = bases[path]
        thread.execute {
            val root = GitTool.root(File(path).parentFile); val stamp = root?.let(GitTool::stamp)
            val marks = if (root == null) emptyMap() else if (known?.stamp == stamp) known?.text?.let { marks(LineDiff.hunks(it, LineDiff.lines(text))) }.orEmpty() else null
            Ui.main.post { if (run == generation && !a.isFinishing) { if (root == null) outside = path; if (marks != null) show(marks) else load(ready, path, stamp!!) } }
        }
    }

    private fun load(ready: GitTool.Ready, path: String, stamp: String) {
        if (asked == path + stamp) return   // już w toku
        job?.cancel()
        asked = path + stamp
        job = GitTool.file(a, ready, path) { r ->
            if (r.error == "cancelled") return@file
            job = null; asked = null
            // także po błędzie: bez ponawiania przy każdym znaku
            bases[path] = Base(stamp, GitTool.base(r)?.let(GitTool::text)?.let(LineDiff::lines), r.value == null)
            schedule()
        }
    }

    private fun show(marks: Map<Int, Kind>) { if (marks != lines) { lines = marks; Gutter.refresh(a) } }

    companion object {
        private const val DELAY = 400L
        private val thread = Executors.newSingleThreadExecutor { Thread({ try { it.run() } catch (e: Exception) { AppLog.w("CodeIDE", "GitMarks", e) } }, "git-marks").apply { isDaemon = true } }

        internal fun marks(hunks: List<LineDiff.Hunk>): Map<Int, Kind> = HashMap<Int, Kind>().apply {
            for (h in hunks) {
                if (h.newFrom == h.newTo) putIfAbsent(h.newFrom - 1, Kind.DELETED)
                else for (i in h.newFrom until h.newTo) put(i, if (h.oldFrom == h.oldTo) Kind.ADDED else Kind.CHANGED)
            }
        }
    }
}
