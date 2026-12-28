package com.code.ide.tools

import android.content.Context
import android.system.OsConstants
import com.code.ide.util.AppLog
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Polecenie Buna uruchomione przez użytkownika: jedno naraz, wyjście w pamięci, działa także po wyjściu z ekranu [RunActivity].
 * Każdy proces potomny ma w środowisku [Bun.MARK], więc „Zatrzymaj” i koniec polecenia kończą też serwery i skrypty uruchomione przez nie.
 */
class BunRun private constructor(val command: String, val dir: File) {
    val output = Output()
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
    fun findUrl(text: String) { if (url == null) url = pageUrl(lines(text)) }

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

    /** Ostatnie [max] znaków wyjścia, bez kodów terminala; samo `\r` zaczyna wiersz od nowa (paski postępu). */
    class Output(private val max: Int = 100_000) {
        private val text = StringBuilder()
        private var escape = 0   // 1 – po ESC, 2 – „[…”, 3 – „]…”
        private var back = false
        @Volatile var version = 0; private set

        @Synchronized fun add(chars: CharArray, count: Int) {
            for (i in 0 until count) {
                val c = chars[i]
                when {
                    escape == 1 -> escape = when (c) { '[' -> 2; ']' -> 3; else -> 0 }
                    escape == 2 -> if (c in '@'..'~') escape = 0
                    escape == 3 -> if (c == '\u0007') escape = 0 else if (c == '\u001B') escape = 1
                    c == '\u001B' -> escape = 1
                    c == '\r' -> back = true
                    else -> {
                        if (back && c != '\n') text.setLength(text.lastIndexOf("\n") + 1)
                        back = false
                        if (c >= ' ' || c == '\n' || c == '\t') text.append(c)
                    }
                }
            }
            if (text.length > max * 2) cut()
            version++
        }

        /** Zostaje najwyżej [max] znaków razem z „…”, od początku wiersza. */
        private fun cut() {
            val from = text.length - max + 2
            text.delete(0, text.indexOf("\n", from - 1).let { if (it < 0) from else it + 1 }).insert(0, "…\n")
        }

        @Synchronized fun text(): String { if (text.length > max) cut(); return text.toString() }
    }

    companion object {
        private const val GRACE = 1000L
        private const val MAX_PACKAGE = 1L shl 20
        private const val MAX_PARENTS = 20

        /** Ostatnie polecenie: działające albo zakończone. */
        @Volatile var current: BunRun? = null; private set

        /** [done] w wątku roboczym. Poprzednie polecenie musi być już zakończone. */
        fun start(c: Context, program: File, command: String, dir: File, done: (BunRun) -> Unit) {
            val args = split(command).let { if (it.firstOrNull() == "bun") it.drop(1) else it }
            BunRun(command, dir).also { current = it }.begin({ env -> Bun.start(c, program, args, dir, env = env) }, done)
        }

        /** Argumenty jak w powłoce: odstępy, '…', "…" i \; bez zmiennych i potoków. */
        internal fun split(command: String): List<String> {
            val all = ArrayList<String>(); var word: StringBuilder? = null; var quote = ' '
            var i = 0
            while (i < command.length) {
                val c = command[i++]
                when {
                    quote != ' ' && c == quote -> quote = ' '
                    c == '\\' && quote != '\'' && i < command.length -> word = (word ?: StringBuilder()).append(command[i++])
                    quote != ' ' -> word!!.append(c)
                    c == '"' || c == '\'' -> { quote = c; word = word ?: StringBuilder() }
                    c.isWhitespace() -> { word?.let { all.add(it.toString()) }; word = null }
                    else -> word = (word ?: StringBuilder()).append(c)
                }
            }
            word?.let { all.add(it.toString()) }
            return all
        }

        internal fun quote(s: String) = if (s.isNotEmpty() && s.none { it.isWhitespace() || it in "\"'\\" }) s else "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

        /** Folder najbliższego package.json od [dir] w górę. */
        fun project(dir: File): File? = generateSequence(dir.absoluteFile) { it.parentFile }.take(MAX_PARENTS).firstOrNull { File(it, "package.json").isFile }

        private val LOCAL = Regex("https?://(?:localhost|127\\.0\\.0\\.1|0\\.0\\.0\\.0|\\[::1?])(?::\\d+)?(?:/[^\\s\"'<>)]*)?")
        internal fun lines(text: String) = text.substring(0, text.lastIndexOf('\n') + 1)
        internal fun pageUrl(text: String) = LOCAL.find(text)?.value?.replaceFirst("0.0.0.0", "localhost")

        private fun json(dir: File): JSONObject? = try {
            File(dir, "package.json").takeIf { it.isFile && it.length() <= MAX_PACKAGE }?.let { JSONObject(it.readText()) }
        } catch (e: Exception) { AppLog.w("CodeIDE", "package.json", e); null }

        /** Nazwy skryptów z package.json, w kolejności z pliku. */
        fun scripts(dir: File): List<String> = json(dir)?.optJSONObject("scripts")?.keys()?.asSequence()?.toList().orEmpty()

        /** Polecenie, od którego zaczyna się praca z package.json: brakujące paczki, potem serwer projektu. */
        fun first(dir: File): String {
            val o = json(dir) ?: return "install"
            if (!File(dir, "node_modules").isDirectory && listOf("dependencies", "devDependencies").any { (o.optJSONObject(it)?.length() ?: 0) > 0 }) return "install"
            return listOf("dev", "start", "serve").firstOrNull { o.optJSONObject("scripts")?.has(it) == true }?.let { "run $it" } ?: "install"
        }

        private val TEST = Regex(".*[._](test|spec)\\.[cm]?[jt]sx?")

        fun html(file: File) = file.extension.equals("html", ignoreCase = true)

        /** Polecenie dla pliku [file] w folderze [dir]: testy przez `test`, HTML jako serwer z odświeżaniem strony, reszta przez `run`. */
        fun command(file: File, dir: File, verb: String = if (TEST.matches(file.name)) "test" else if (html(file)) "--hot" else "run"): String {
            val path = file.relativeTo(dir).path.let { if (it.startsWith("-")) "./$it" else it }   // inaczej byłaby to opcja
            return "$verb " + quote(if (verb == "run" || verb == "--hot" || path.startsWith("./")) path else "./$path") + if (verb == "build") " --outdir=dist" else ""
        }
    }
}
