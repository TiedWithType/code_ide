package com.code.ide.tools

import android.content.Context
import android.system.OsConstants
import com.code.ide.util.AppLog
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import org.json.JSONObject

/**
 * Polecenie powłoki uruchomione przez użytkownika: jedno naraz, wyjście w sesji [Terminal], działa także przy innej karcie niż terminal.
 * Każdy proces potomny ma w środowisku [Bun.MARK], więc „Zatrzymaj” i koniec polecenia kończą też serwery i skrypty uruchomione przez nie.
 */
class BunRun private constructor(val command: String, dir: File, private val output: Terminal.Output, private val end: File) {
    /** Po zakończeniu: folder, w którym skończyła powłoka (`cd`). */
    @Volatile var dir = dir; private set
    private val started = System.nanoTime()
    private val id = started.toString()
    /** null – jeszcze się uruchamia. */
    private var process: Process? = null
    @Volatile var ms = 0L; private set
        get() = if (code == null) (System.nanoTime() - started) / 1000000 else field
    /** null – jeszcze działa. */
    @Volatile var code: Int? = null; private set
    @Volatile var stopped = false; private set
    /** Program się nie uruchomił. */
    @Volatile var failed = false; private set
    val running get() = code == null

    /** Adres strony z wyjścia, na przykład serwera `bun index.html`. */
    var url: String? = null; private set

    /** Tylko pełne wiersze: porcja wyjścia może się urwać w środku portu. */
    fun findUrl() { if (url == null) url = pageUrl(lines(output.latest())) }

    /** Przygotowanie folderów i start procesu trwają, więc w tle; „Zatrzymaj” w tym czasie kończy proces zaraz po starcie. */
    private fun begin(start: (Map<String, String>) -> Process, done: (BunRun) -> Unit) = Thread({
        val p = try { start(mapOf(Bun.MARK to id)) } catch (e: IOException) { AppLog.w("CodeIDE", "BunRun", e); null }
        if (p == null) { failed = true; ms = ms; code = -1; done(this) }
        else {
            if (synchronized(this) { process = p; stopped }) end(p)
            read(p, done)
        }
    }, "bun-start").start()

    private fun read(process: Process, done: (BunRun) -> Unit) {
        val reader = Thread({
            try {
                val buffer = CharArray(8192)
                process.inputStream.reader().use { r -> while (true) { val n = r.read(buffer); if (n < 0) break; output.add(buffer, n) } }
            } catch (e: IOException) { /* proces zatrzymany */ }
        }, "bun-output").apply { start() }
        Thread({
            val result = process.waitFor()
            reader.join(GRACE)
            Bun.signal(id, OsConstants.SIGKILL)   // zostawione w tle procesy trzymałyby wyjście i port
            reader.join(GRACE)
            ms = ms
            try { File(end.readText().removeSuffix("\n")).let { if (it.isDirectory) dir = it } } catch (e: IOException) { /* powłoka zatrzymana */ }
            code = result
            done(this)
        }, "bun-run").start()
    }

    /** Wiersz na wejście programu. */
    fun send(line: String) = Thread({ try { process?.outputStream?.apply { write((line + "\n").toByteArray()); flush() } } catch (e: IOException) { /* już skończył */ } }, "bun-input").start()

    /** Najpierw prośba o zakończenie, po chwili przymus. */
    fun stop() {
        if (!running || stopped) return
        synchronized(this) { stopped = true; process }?.let(::end)
    }

    private fun end(process: Process) = Thread({
        Bun.signal(id, OsConstants.SIGTERM)
        process.destroy()
        if (!process.waitFor(GRACE, TimeUnit.MILLISECONDS)) { Bun.signal(id, OsConstants.SIGKILL); process.destroyForcibly() }
    }, "bun-stop").start()

    companion object {
        private const val GRACE = 1000L
        private const val END = "CODE_IDE_DIR"
        /** Folder roboczy jako `~` powłoki; Bun dostaje z powrotem własny (apply.py LAUNCHER), żeby nie zostawiał pamięci podręcznej w projekcie. */
        private const val HOME = "CODE_IDE_HOME"
        private const val MAX_PACKAGE = 1L shl 20
        private const val MAX_PARENTS = 20

        /** Ostatnie polecenie: działające albo zakończone. */
        @Volatile var current: BunRun? = null; private set

        /** Polecenie dla systemowej `sh`, w której samo `sh` i `bash` tylko wypisuje [noShell]: bez konsoli czekałoby bez znaku zachęty. Skrypty z package.json mają swoją powłokę. [done] w wątku roboczym. Poprzednie polecenie musi być już zakończone. */
        fun start(c: Context, program: File, command: String, noShell: String, dir: File, home: File, output: Terminal.Output, done: (BunRun) -> Unit): BunRun {
            val end = File(c.cacheDir, "terminal-dir")
            val args = listOf("-c", "HOME=\$$HOME\ntrap 'pwd > \"\$$END\"' EXIT\nsh() { echo ${quote(noShell)} >&2; return 126; }\nbash() { sh; }\n$command")
            return BunRun(command, dir, output, end).also { current = it; it.begin({ env ->
                end.delete()
                Bun.start(c, program, args, dir, env = env + mapOf(END to end.path, HOME to home.path, "FORCE_COLOR" to "1"), name = "sh")
            }, done) }
        }

        /** Nazwa jako jedno słowo powłoki. */
        internal fun quote(s: String) = if (SAFE.matches(s)) s else "'" + s.replace("'", "'\\''") + "'"
        private val SAFE = Regex("[\\w./@:+,=%\\-\\u0080-\\uFFFF]+")

        /** Folder najbliższego package.json od [dir] w górę. */
        fun project(dir: File): File? = generateSequence(dir.absoluteFile) { it.parentFile }.take(MAX_PARENTS).firstOrNull { File(it, "package.json").isFile }

        private val LOCAL = Regex("https?://(?:localhost|127\\.0\\.0\\.1|0\\.0\\.0\\.0|\\[::1?])(?::\\d+)?(?:/[^\\s\"'<>)]*)?")
        internal fun lines(text: String) = text.substring(0, text.lastIndexOf('\n') + 1)
        internal fun pageUrl(text: String) = LOCAL.find(text)?.value?.replaceFirst("0.0.0.0", "localhost")

        private fun json(dir: File): JSONObject? = try {
            File(dir, "package.json").takeIf { it.isFile && it.length() <= MAX_PACKAGE }?.let { JSONObject(it.readText()) }
        } catch (e: Exception) { AppLog.w("CodeIDE", "package.json", e); null }

        fun isProject(dir: File) = File(dir, "package.json").isFile

        /** Polecenia pod ▶ terminala: dla pliku [file], a dla projektu (`package.json` w [dir]) także testy, pakiety i skrypty. */
        fun commands(dir: File, file: File?): List<String> = ArrayList<String>().apply {
            file?.let { add(command(it, dir, if (html(it)) "--hot" else "run")); add(command(it, dir, "build")) }
            if (isProject(dir)) { add("test"); add("install"); scripts(dir).mapTo(this) { "run " + quote(it) } }
        }.distinct().map { "bun $it" }

        /** Nazwy skryptów z package.json, w kolejności z pliku. */
        fun scripts(dir: File): List<String> = json(dir)?.optJSONObject("scripts")?.keys()?.asSequence()?.toList().orEmpty()

        /** Polecenie Buna, od którego zaczyna się praca z package.json: brakujące paczki, potem serwer projektu. */
        fun first(dir: File): String {
            val o = json(dir) ?: return "install"
            if (!File(dir, "node_modules").isDirectory && listOf("dependencies", "devDependencies").any { (o.optJSONObject(it)?.length() ?: 0) > 0 }) return "install"
            return listOf("dev", "start", "serve").firstOrNull { o.optJSONObject("scripts")?.has(it) == true }?.let { "run $it" } ?: "install"
        }

        private val TEST = Regex(".*[._](test|spec)\\.[cm]?[jt]sx?")

        fun html(file: File) = file.extension.equals("html", ignoreCase = true)

        /** Polecenie Buna dla pliku [file] w folderze [dir]: testy przez `test`, HTML jako serwer z odświeżaniem strony, reszta przez `run`. */
        fun command(file: File, dir: File, verb: String = if (TEST.matches(file.name)) "test" else if (html(file)) "--hot" else "run"): String {
            val path = file.relativeTo(dir).path.let { if (it.startsWith("-")) "./$it" else it }   // inaczej byłaby to opcja
            return "$verb " + quote(if (verb == "run" || verb == "--hot" || path.startsWith("./")) path else "./$path") + if (verb == "build") " --outdir=dist" else ""
        }
    }
}
