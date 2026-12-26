package com.code.ide.tools

import android.content.Context
import android.system.OsConstants
import com.code.ide.util.AppLog
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Polecenie Buna z rozszerzenia. Każdy proces potomny ma w środowisku [Bun.MARK], więc „Zatrzymaj” i koniec polecenia kończą też serwery i skrypty uruchomione przez nie. */
class BunRun private constructor(command: String, dir: File) : Run(command, dir) {
    /** null – jeszcze się uruchamia. */
    private var process: Process? = null

    /** Przygotowanie folderów i start procesu trwają, więc w tle; „Zatrzymaj” w tym czasie kończy proces zaraz po starcie. */
    private fun begin(start: (Map<String, String>) -> Process, done: (Run) -> Unit) = Thread({
        val p = try { start(mapOf(Bun.MARK to id)) } catch (e: IOException) { AppLog.w("CodeIDE", "BunRun", e); null }
        if (p == null) { failed = true; end(-1); done(this) }
        else {
            if (synchronized(this) { process = p; stopped }) end(p)
            read(p, done)
        }
    }, "bun-start").start()

    private fun read(process: Process, done: (Run) -> Unit) {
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
            end(result)
            done(this)
        }, "bun-run").start()
    }

    override fun send(line: String) = Thread({ try { process?.outputStream?.apply { write((line + "\n").toByteArray()); flush() } } catch (e: IOException) { /* już skończył */ } }, "bun-input").start()

    override fun stop() {
        if (!running || stopped) return
        synchronized(this) { stopped = true; process }?.let(::end)
    }

    private fun end(process: Process) = Thread({
        Bun.signal(id, OsConstants.SIGTERM)
        process.destroy()
        if (!process.waitFor(GRACE, TimeUnit.MILLISECONDS)) { Bun.signal(id, OsConstants.SIGKILL); process.destroyForcibly() }
    }, "bun-stop").start()

    /** Folder widoczny dla aplikacji; [file] – uruchamiany plik (null: sam folder). */
    class Place(private val program: File, dir: File, private val file: File?) : Run.Place(dir) {
        override val termux get() = false

        override fun lines() = ArrayList<String>().apply {
            file?.let { add(command(it, dir, if (html(it)) "--hot" else "run")); add(command(it, dir, "build")) }
            add("test")
            val json = json(dir) ?: return@apply
            add("install")
            scripts(json).mapTo(this) { "run " + quote(it) }
        }.distinct()

        override fun start(c: Context, line: String, done: (Run) -> Unit): Run {
            val args = split(line).let { if (it.firstOrNull() == "bun") it.drop(1) else it }
            return BunRun(line, dir).also { it.begin({ env -> Bun.start(c, program, args, dir, env = env) }, done) }
        }
    }

    companion object {
        private const val MAX_PACKAGE = 1L shl 20
        private const val MAX_PARENTS = 20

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

        /** Jeden argument i dla [split], i dla powłoki Termuksa: nazwy z plików projektu nie mogą dopisać własnego polecenia. */
        internal fun quote(s: String) = if (SAFE.matches(s)) s else "'" + s.replace("'", "'\\''") + "'"
        private val SAFE = Regex("[\\p{L}\\p{N}_@%+=:,./-]+")

        /** Folder najbliższego package.json od [dir] w górę. */
        fun project(dir: File): File? = generateSequence(dir.absoluteFile) { it.parentFile }.take(MAX_PARENTS).firstOrNull { File(it, "package.json").isFile }

        /** Treść package.json z folderu [dir]. */
        fun json(dir: File): String? = try { File(dir, "package.json").takeIf { it.isFile && it.length() <= MAX_PACKAGE }?.readText() } catch (e: IOException) { null }

        private fun parse(json: String) = try { JSONObject(json) } catch (e: org.json.JSONException) { AppLog.w("CodeIDE", "package.json", e); null }

        /** Nazwy skryptów z package.json, w kolejności z pliku. */
        fun scripts(json: String): List<String> = parse(json)?.optJSONObject("scripts")?.keys()?.asSequence()?.toList().orEmpty()

        /** Polecenie, od którego zaczyna się praca z package.json: brakujące paczki, potem serwer projektu. */
        fun first(json: String, installed: Boolean): String {
            val o = parse(json) ?: return "install"
            if (!installed && listOf("dependencies", "devDependencies").any { (o.optJSONObject(it)?.length() ?: 0) > 0 }) return "install"
            return listOf("dev", "start", "serve").firstOrNull { o.optJSONObject("scripts")?.has(it) == true }?.let { "run $it" } ?: "install"
        }

        private val TEST = Regex(".*[._](test|spec)\\.[cm]?[jt]sx?")
        fun test(file: File) = TEST.matches(file.name)
        fun html(file: File) = file.extension.equals("html", ignoreCase = true)

        /** Ścieżka [file] względem [dir] jako argument; z „-” na początku byłaby opcją. */
        fun path(file: File, dir: File, dot: Boolean = false): String =
            quote(file.relativeTo(dir).path.let { if (dot || it.startsWith("-")) "./$it" else it })

        /** Polecenie dla pliku [file] w folderze [dir]: testy przez `test`, HTML jako serwer z odświeżaniem strony, reszta przez `run`. */
        fun command(file: File, dir: File, verb: String = if (test(file)) "test" else if (html(file)) "--hot" else "run"): String =
            "$verb " + path(file, dir, verb == "test" || verb == "build") + if (verb == "build") " --outdir=dist" else ""
    }
}
