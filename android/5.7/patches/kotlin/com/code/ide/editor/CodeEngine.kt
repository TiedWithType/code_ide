package com.code.ide.editor

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.SystemClock
import android.system.OsConstants
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.files.FSFile
import com.code.ide.files.FSFolder
import com.code.ide.files.FileSystem
import com.code.ide.files.FolderWalk
import com.code.ide.snippets.SnippetsEngine
import com.code.ide.tools.Bun
import com.code.ide.tools.Programs
import com.code.ide.tools.ToolsEngine
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.worker
import java.io.File
import java.io.IOException
import java.util.Locale
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Silnik kodu JavaScript i TypeScript: jeden proces Buna ze skryptem [SCRIPT] rozszerzenia, który pamięta projekt między zapytaniami (umowa: android/tools/src/bun/engine.js).
 * Podpowiedzi uruchamiają go po otwarciu pliku JS albo TS, o ile są włączone, a telefonowi nie brakuje pamięci; polecenia użytkownika – zawsze.
 * Kończy się po wyjściu z aplikacji, po [IDLE] bez pracy i gdy brakuje pamięci. Wątek interfejsu; proces piszą i czytają osobne wątki.
 */
object CodeEngine {
    /** Skrypt rozszerzenia; starsze go nie mają. */
    const val SCRIPT = "engine.js"
    private const val IDLE = 5 * 60_000L
    private const val LIMIT = 60_000L
    private const val WARM_DELAY = 800L
    /** Po tylu nieudanych uruchomieniach z rzędu podpowiedzi już go nie włączają. */
    private const val MAX_FAILS = 2
    /** …przez ten czas. */
    private const val FAIL_REST = 5 * 60_000L

    /** Plik, o który pyta edytor: [path] nie musi istnieć (nowy plik), [name] = nazwa składni. */
    class Place(val doc: Document, val tool: ToolsEngine.Tool, val fs: FileSystem?, val root: String, val path: String) {
        /** Czy plik jest nadal w edytorze i można go zmieniać. */
        fun open(a: CodeActivity) = !a.isFinishing && a.compatDocument() === doc && LineActions.writable(a.textEditor)
    }

    /** [quiet] – nie na polecenie użytkownika: nowsze zapytanie tego samego rodzaju zastępuje czekające. */
    private class Ask(val command: String, val quiet: Boolean, val request: JSONObject, val done: (JSONObject?, String) -> Unit)

    private class Live(val key: String, val c: Context) {
        val id = System.nanoTime().toString()
        val writer = worker("code-engine")
        @Volatile var process: Process? = null
        @Volatile var ended = false

        fun start(program: File) = writer.execute {
            try {
                val p = Bun.start(c, program, listOf(File(Programs.root(c), SCRIPT).path), Programs.root(c), env = mapOf(Bun.MARK to id))
                process = p
                if (ended) p.destroyForcibly()
                Thread({
                    try { p.inputStream.bufferedReader().forEachLine { l -> if (l.startsWith("{")) Ui.main.post { answer(this, l) } } } catch (e: IOException) { /* proces zakończony */ }
                    Ui.main.post { died(this) }
                }, "code-engine-out").apply { isDaemon = true }.start()
            } catch (e: Exception) { AppLog.w("CodeIDE", "CodeEngine", e); Ui.main.post { died(this) } }
        }

        fun write(ask: Ask) = writer.execute {
            try { process?.outputStream?.run { write((ask.request.toString() + "\n").toByteArray()); flush() } } catch (e: IOException) { /* odpowie [died] */ }
        }

        fun end() { ended = true; process?.destroyForcibly(); writer.execute { Bun.signal(id, OsConstants.SIGKILL) }; writer.shutdown() }
    }

    private var live: Live? = null
    private var current: Ask? = null
    private val waiting = ArrayList<Ask>()
    private var number = 0
    private var fails = 0
    private var failed = 0L
    private var hidden = false
    private var watched = false
    private val idle = Runnable { stop() }
    private val late = Runnable { fail("timeout") }

    // --- pliki ---------------------------------------------------------------------------------------------------

    private val SOURCE = Regex("\\.[cm]?[jt]sx?$")
    /** Ostatnio szukany folder projektu; szukanie zagląda na dysk, a pytania idą z każdym znakiem. */
    private var folder: Pair<String, FSFolder?>? = null

    fun has(t: ToolsEngine.Tool) = SCRIPT in t.tool.scripts

    /** Plik bieżącej karty, gdy działają dla niego podpowiedzi z typów; bez pytań i komunikatów. */
    fun quiet(a: CodeActivity): Place? =
        if (fails >= MAX_FAILS && SystemClock.elapsedRealtime() - failed < FAIL_REST || !SnippetsEngine.enabled(a, EditorAssist.TYPES)) null else place(a)

    /** Plik bieżącej karty, jeśli silnik go obsługuje. */
    fun place(a: CodeActivity): Place? {
        val d = a.compatDocument() ?: return null
        val language = ToolsEngine.language(d, a); val end = ToolsEngine.SCRIPTS[language] ?: return null
        if (a.textEditor.length() > ToolsEngine.MAX_TEXT) return null
        val tool = ToolsEngine.checkers(a, language).firstOrNull { it.tool.program != null && has(it) } ?: return null
        val file = d.getFile(); val fs = file?.fileSystem
        val path = (if (d.isLocal()) d.getPath() else null)?.takeIf { fs != null } ?: File(a.cacheDir, "untitled/" + d.getName().replace('/', '_')).path
        val root = (if (file != null && fs != null && d.isLocal()) root(fs, file)?.getPath() else null) ?: File(path).parent!!
        return Place(d, tool, fs, root, if (SOURCE.containsMatchIn(path)) path else "$path.$end")
    }

    fun root(fs: FileSystem, file: FSFile): FSFolder? {
        folder?.let { if (it.first == file.getPath()) return it.second }
        return FolderWalk.project(fs, file).also { folder = file.getPath() to it }
    }

    /** Niezapisane inne karty JS i TS: ścieżka → tekst. */
    fun unsaved(a: CodeActivity, except: Document): JSONObject = JSONObject().apply {
        for (it in a.openDocuments) if (it !== except && it.changed() && it.isLocal() && ToolsEngine.language(it, a) in ToolsEngine.SCRIPTS) it.getPath()?.let { path -> put(path, text(it)) }
    }

    /** Treść karty; bez kopiowania od nowa, dopóki się nie zmieni. */
    fun text(d: Document): String {
        val version = d.textVersion()
        return (texts[d]?.takeIf { it.first == version } ?: (version to d.getTextSequence().toString()).also { texts[d] = it }).second
    }
    private val texts = java.util.WeakHashMap<Document, Pair<Long, String>>()

    // --- zapytania -----------------------------------------------------------------------------------------------

    /** Uruchamia silnik i wczytuje projekt, zanim będzie potrzebny. */
    fun warm(a: CodeActivity) {
        folder = null; hidden = false
        Ui.main.removeCallbacks(warming)
        next = java.lang.ref.WeakReference(a)
        Ui.main.postDelayed(warming, WARM_DELAY)
    }
    private var next: java.lang.ref.WeakReference<CodeActivity>? = null
    private val warming = Runnable {
        val a = next?.get() ?: return@Runnable
        val p = if (a.isFinishing) null else quiet(a)
        if (p != null) ask(a, p, "warm", a.textEditor.text.toString(), 0, quiet = true) { _, _ -> }
    }

    /** Edytor zszedł z ekranu: bez uruchamiania na zapas. */
    fun rest() = Ui.main.removeCallbacks(warming)

    /** Pyta o [text] pliku [p]; [done] dostaje odpowiedź albo powód: cancelled, timeout, script. */
    fun ask(a: CodeActivity, p: Place, command: String, text: String, start: Int, quiet: Boolean = false, more: JSONObject = JSONObject(), done: (JSONObject?, String) -> Unit) =
        ask(a, p.tool, command, more.put("root", p.root).put("path", p.path).put("text", text).put("start", start).put("files", unsaved(a, p.doc))
            .put("indent", a.tabCharacter).put("tabSize", a.textEditor.tabSize), quiet, done)

    /** Zapytanie [r] z `root`, `path`, `text`, `start` i `files`. */
    fun ask(context: Context, t: ToolsEngine.Tool, command: String, r: JSONObject, quiet: Boolean, done: (JSONObject?, String) -> Unit) {
        val c = context.applicationContext
        val program = t.tool.program ?: return done(null, "script")
        val file = Programs.file(c, program); val key = t.key + " " + file.path
        if (live?.key != key) {
            if (quiet && low(c)) return done(null, "cancelled")
            stop()
            watch(c)
            live = Live(key, c).apply { start(file) }
            hidden = false
        }
        if (!quiet) hidden = false
        for (key in listOf("nulls", "indexed")) t.tool.settings.firstOrNull { it.key == key }?.let { r.put(key, t.value(it)) }
        val ask = Ask(command, quiet, r.put("id", ++number).put("command", command).put("lang", Locale.getDefault().language), done)
        if (quiet) waiting.filter { it.quiet && it.command == command }.forEach { waiting.remove(it); it.done(null, "cancelled") }
        // polecenie użytkownika przed podpowiedziami
        waiting.add(if (quiet) waiting.size else waiting.indexOfFirst { it.quiet }.let { if (it < 0) waiting.size else it }, ask)
        send()
    }

    private fun send() {
        val l = live ?: return
        if (current != null || waiting.isEmpty()) return
        val ask = waiting.removeAt(0)
        current = ask
        Ui.main.removeCallbacks(idle)
        Ui.main.postDelayed(late, if (ask.quiet) LIMIT else 3 * LIMIT)
        l.write(ask)
    }

    private fun answer(from: Live, line: String) {
        val ask = current
        if (from !== live || ask == null) return
        val o = try { JSONObject(line) } catch (e: JSONException) { return }
        if (o.optInt("id") != ask.request.optInt("id")) return
        Ui.main.removeCallbacks(late)
        current = null; fails = 0
        val failed = o.optString("error") == "failed"
        if (failed) AppLog.w("CodeIDE", "CodeEngine: " + ask.command, IOException())
        ask.done(o.takeIf { !failed }, if (failed) "script" else "")
        if (hidden && waiting.all { it.quiet }) return stop()
        Ui.main.removeCallbacks(idle)
        if (live != null) Ui.main.postDelayed(idle, IDLE)
        send()
    }

    private fun died(from: Live) {
        if (from !== live) return
        fail("script")
    }

    private fun fail(why: String) {
        fails++; failed = SystemClock.elapsedRealtime()
        stop(why)
    }

    /** Kończy proces; pytania dostają [why]. */
    fun stop(why: String = "cancelled") {
        Ui.main.removeCallbacks(late); Ui.main.removeCallbacks(idle)
        val left = listOfNotNull(current) + waiting
        current = null; waiting.clear()
        live?.end(); live = null
        left.forEach { it.done(null, why) }
    }

    /** Przerywa zapytanie [r]; rozpoczętego nie da się zatrzymać inaczej niż z procesem. */
    fun cancel(r: JSONObject) { if (current?.request === r) stop() else waiting.removeAll { it.request === r } }

    private fun low(c: Context) = ActivityManager.MemoryInfo().also { c.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.lowMemory

    private fun watch(c: Context) {
        if (watched) return
        watched = true
        c.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onConfigurationChanged(new: Configuration) {}
            @Deprecated("Android") override fun onLowMemory() = stop()
            /** Aplikacja zeszła z ekranu albo brakuje pamięci. Rozpoczęte polecenie użytkownika jeszcze się dokończy. */
            override fun onTrimMemory(level: Int) {
                if (level < ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) return
                hidden = true
                if (current?.quiet != false && waiting.all { it.quiet }) stop()
            }
        })
    }

    /** Początek nazwy przed [cursor]; -1, gdy kursor stoi w jej środku. */
    fun nameStart(text: CharSequence, cursor: Int): Int {
        fun part(c: Char) = Character.isUnicodeIdentifierPart(c) && c != '\u0000' || c == '$'
        if (cursor < text.length && part(text[cursor])) return -1
        var i = cursor
        while (i > 0 && part(text[i - 1])) i--
        return i
    }

    // --- zmiany z odpowiedzi -------------------------------------------------------------------------------------

    /** Kilka zmian jako jedna: [text] zastępuje [start]..[end]. */
    class Edit(val start: Int, val end: Int, val text: String)

    /** Poprawka problemu; [group] = nagłówek na liście. */
    class Fix(val title: String, val edit: Edit, val group: String)

    /** Bez poprawek, po których tekst jest taki sam jak po wcześniejszej: reguły i silnik bywają zgodne, np. przy NaN. */
    fun unique(text: String, all: List<Fix>) = all.distinctBy { text.replaceRange(it.edit.start, it.edit.end, it.edit.text) }

    /** [edits] (`start`, `end`, `text`; miejsca w [text]) jako jedna zmiana, którą cofa się razem; null = nic albo miejsca spoza tekstu. */
    fun merge(text: CharSequence, edits: JSONArray): Edit? {
        val all = (0 until edits.length()).map { edits.getJSONObject(it) }.map { Edit(it.getInt("start"), it.getInt("end"), it.getString("text")) }.sortedBy { it.start }
        if (all.isEmpty()) return null
        var at = all[0].start; val out = StringBuilder()
        for (e in all) {
            if (e.start < at || e.end < e.start || e.end > text.length) return null
            out.append(text, at, e.start).append(e.text); at = e.end
        }
        return Edit(all[0].start, at, out.toString())
    }
}
