package com.code.ide.tools

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import com.code.ide.document.Document
import com.code.ide.storage.SafFile
import com.code.ide.util.AppLog
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Polecenia w Termuksie: usługa RUN_COMMAND (zgoda [PERMISSION] i `allow-external-apps=true` w Termuksie). Wynik usługi przychodzi dopiero na końcu,
 * więc polecenie pisze do pliku w `usr/tmp`, a aplikacja czyta go na bieżąco przez dostawcę `com.termux.files`.
 */
object Termux {
    private const val PACKAGE = "com.termux"
    const val PERMISSION = "$PACKAGE.permission.RUN_COMMAND"
    private const val DOCUMENTS = "$PACKAGE.documents"
    private const val EXTRA = "$PACKAGE.RUN_COMMAND_"
    private const val PREFIX = "/data/data/$PACKAGE/files/usr"
    private const val WORK = "$PREFIX/tmp/code-ide"
    private const val ACTION = "com.code.ide.TERMUX"
    private const val ID = "id"

    /** [error] – Termux odmówił albo nie uruchomił polecenia. */
    class Result(val code: Int, val output: String, val error: String?)

    private val waiting = ConcurrentHashMap<Int, (Result) -> Unit>()
    private val next = AtomicInteger()
    private var registered = false

    /** Prawdziwa ścieżka pliku z folderu udostępnionego przez Termuksa: jego identyfikatory dokumentów to ścieżki. */
    fun file(d: Document): File? = (d.getFile() as? SafFile)?.takeIf { Uri.parse(it.tree).authority == DOCUMENTS }?.documentId?.takeIf { it.startsWith("/") }?.let(::File)

    fun permitted(c: Context) = c.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** Skrypt [script] w powłoce Termuksa z argumentami [args]; [done] w wątku głównym. false – Termuksa nie da się wywołać. */
    @SuppressLint("MutableImplicitPendingIntent")   // pakiet podany; Termux dokłada wynik do intencji
    fun exec(c: Context, script: String, args: List<String>, dir: File?, done: (Result) -> Unit): Boolean {
        val app = c.applicationContext
        val id = next.incrementAndGet()
        return try {
            register(app)
            waiting[id] = done
            val answer = PendingIntent.getBroadcast(app, id, Intent(ACTION).setPackage(app.packageName).putExtra(ID, id), PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_MUTABLE)
            val intent = Intent("$PACKAGE.RUN_COMMAND").setClassName(PACKAGE, "$PACKAGE.app.RunCommandService")
                .putExtra(EXTRA + "PATH", "$PREFIX/bin/sh")
                .putExtra(EXTRA + "ARGUMENTS", (listOf("-c", script, "code-ide") + args).toTypedArray())
                .putExtra(EXTRA + "BACKGROUND", true)
                .putExtra(EXTRA + "COMMAND_LABEL", "Code IDE")
                .putExtra(EXTRA + "PENDING_INTENT", answer)
            if (dir != null) intent.putExtra(EXTRA + "WORKDIR", dir.path)
            (app.startForegroundService(intent) != null).also { if (!it) waiting.remove(id) }
        } catch (e: RuntimeException) {   // brak zgody albo start z tła
            AppLog.w("CodeIDE", "Termux", e)
            waiting.remove(id)
            false
        }
    }

    @Synchronized
    private fun register(app: Context) {
        if (registered) return
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val done = waiting.remove(intent.getIntExtra(ID, 0)) ?: return
                val r = intent.getBundleExtra("result") ?: Bundle()
                val error = if (r.getInt("err", -1) == -1) null else r.getString("errmsg").orEmpty()
                done(Result(r.getInt("exitCode", -1), r.getString("stdout").orEmpty(), error))
            }
        }, IntentFilter(ACTION), Context.RECEIVER_NOT_EXPORTED)
        registered = true
    }

    /** Wyjście polecenia [id]; null – jeszcze go nie ma. SecurityException albo IllegalArgumentException: Termux nie da go czytać. */
    internal fun output(c: Context, id: String): InputStream? = try {
        c.contentResolver.openFileDescriptor(Uri.Builder().scheme("content").authority("$PACKAGE.files").path("$WORK/$id/out").build(), "r")
            ?.let { ParcelFileDescriptor.AutoCloseInputStream(it) }
    } catch (e: FileNotFoundException) { null }

    /** Folder projektu i programy; [done] z null i treścią błędu, gdy Termux odmówił. false – Termuksa nie da się wywołać. */
    fun look(c: Context, file: File, done: (Place?, String?) -> Unit): Boolean =
        exec(c, LOOK, listOf(file.parent!!), file.parentFile) { r -> done(if (r.error == null) place(file, r.output) else null, r.error) }

    internal fun place(file: File, output: String): Place? {
        val part = output.split("\n", limit = 5)
        if (part.size < 5) return null
        fun words(s: String) = s.split(' ').filter { it.isNotEmpty() }.toSet()
        return Place(File(part[1]), file.takeUnless { it.name == "package.json" }, part[0], words(part[2]), words(part[3]), part[4].ifBlank { null })
    }

    /** [path] – PATH z ustawień powłoki, [tools] – znalezione programy, [files] – pliki blokady i node_modules obok package.json, [json] – jego treść. */
    class Place(dir: File, private val file: File?, private val path: String, private val tools: Set<String>, private val files: Set<String>, private val json: String?) : Run.Place(dir) {
        override val termux get() = true

        /** Bun ma pierwszeństwo; bez niego menedżer z pliku blokady, potem npm. */
        private val manager = when {
            "bun" in tools -> "bun"
            "pnpm-lock.yaml" in files && "pnpm" in tools -> "pnpm"
            "yarn.lock" in files && "yarn" in tools -> "yarn"
            else -> listOf("npm", "pnpm", "yarn").firstOrNull { it in tools }
        }

        /** Polecenie na początek; null – brakuje programu. */
        fun command(): String? {
            if (file == null) return manager?.let { it + " " + BunRun.first(json ?: "{}", "node_modules" in files) }
            if ("bun" in tools) return "bun " + BunRun.command(file, dir)
            if ("node" !in tools || !NODE.matches(file.name)) return null
            return (if (BunRun.test(file)) "node --test " else "node ") + shell(file)
        }

        /** Tu polecenie czyta prawdziwa powłoka, więc ścieżki ze znakami specjalnymi w '…'. */
        private fun shell(f: File) = BunRun.path(f, dir)

        override fun lines() = ArrayList<String>().apply {
            if (file != null) command()?.let(::add)
            if (file != null && "bun" in tools) add("bun " + BunRun.command(file, dir, "build"))
            if ("bun" in tools) add("bun test")
            if (json == null || manager == null) return@apply
            add("$manager install")
            BunRun.scripts(json).mapTo(this) { "$manager run " + BunRun.quote(it) }
        }.distinct()

        override fun start(c: Context, line: String, done: (Run) -> Unit): Run = TermuxRun(c.applicationContext, line, dir, path).also { it.begin(done) }
    }

    private val NODE = Regex(".*\\.([cm]?[jt]s)")

    /** Programy i ich PATH bywają ustawiane dopiero w .bashrc albo .zshrc, a polecenia w tle ich nie czytają. Wiersze: PATH, folder, programy, pliki, a dalej package.json. */
    internal const val LOOK = """s=${'$'}HOME/.termux/shell; [ -x "${'$'}s" ] || s=${'$'}PREFIX/bin/bash
p=${'$'}(timeout 5 "${'$'}s" -lic 'printf "\n%s\n" "${'$'}PATH"' </dev/null 2>/dev/null | tail -n 1)
case ${'$'}p in */bin*) PATH=${'$'}p;; esac
d=${'$'}1
while [ -n "${'$'}d" ] && [ ! -f "${'$'}d/package.json" ]; do d=${'$'}{d%/*}; done
printf '%s\n%s\n' "${'$'}PATH" "${'$'}{d:-${'$'}1}"
for t in bun node npm pnpm yarn; do command -v ${'$'}t >/dev/null && printf '%s ' ${'$'}t; done; echo
[ -n "${'$'}d" ] || { echo; exit 0; }
for f in pnpm-lock.yaml yarn.lock node_modules; do [ -e "${'$'}d/${'$'}f" ] && printf '%s ' ${'$'}f; done; echo
head -c 60000 "${'$'}d/package.json""""

    /** Procesy polecenia ${'$'}1 (po CODE_IDE_RUN w środowisku) dostają sygnał ${'$'}2. */
    private const val KILL = """k() { for p in /proc/[0-9]*; do tr '\0' '\n' 2>/dev/null <"${'$'}p/environ" | grep -qx "CODE_IDE_RUN=${'$'}1" && kill -s ${'$'}2 "${'$'}{p#/proc/}" 2>/dev/null; done; }
"""
    /** ${'$'}1 – numer, ${'$'}2 – PATH, ${'$'}3 – polecenie. Koniec wyjścia wraca też wynikiem usługi, gdyby pliku nie dało się czytać. LD_PRELOAD jak po zalogowaniu w terminalu: bez termux-exec nie działa `#!/usr/bin/env node`. */
    internal const val START = KILL + """d=${'$'}PREFIX/tmp/code-ide/${'$'}1; umask 077
mkdir -p "${'$'}d" && mkfifo "${'$'}d/in" || exit 126
[ -z "${'$'}2" ] || PATH=${'$'}2
exec 3<>"${'$'}d/in"
( for l in "${'$'}PREFIX/lib/libtermux-exec-ld-preload.so" "${'$'}PREFIX/lib/libtermux-exec.so"; do
[ -f "${'$'}l" ] && { LD_PRELOAD=${'$'}l sh -c 'env >/dev/null' 2>/dev/null && export LD_PRELOAD="${'$'}l"; break; }
done
export CODE_IDE_RUN="${'$'}1" NO_COLOR=1; exec sh -c "${'$'}3" ) <&3 3>&- >"${'$'}d/out" 2>&1
r=${'$'}?
k "${'$'}1" KILL
tail -c 20000 "${'$'}d/out"; rm -r "${'$'}d"; exit ${'$'}r"""
    internal const val STOP = KILL + """k "${'$'}1" TERM; sleep 1; k "${'$'}1" KILL"""
    internal const val SEND = """[ -p "${'$'}PREFIX/tmp/code-ide/${'$'}1/in" ] && printf '%s\n' "${'$'}2" >"${'$'}PREFIX/tmp/code-ide/${'$'}1/in""""
}

/** Polecenie w Termuksie: [path] – PATH z [Termux.look]. */
class TermuxRun(private val app: Context, command: String, dir: File, private val path: String) : Run(command, dir) {
    @Volatile private var result: Termux.Result? = null
    private var over = false
    private lateinit var done: (Run) -> Unit

    fun begin(done: (Run) -> Unit) {
        this.done = done
        val reader = Thread({ read() }, "termux-output").apply { start() }
        val ok = Termux.exec(app, Termux.START, listOf(id, path, command), dir) { r ->
            result = r
            Thread({ reader.join(2 * GRACE); finish(r) }, "termux-run").start()
        }
        if (!ok) Termux.Result(-1, "", "").let { result = it; Thread({ finish(it) }, "termux-run").start() }
    }

    private fun read() {
        try {
            var input: InputStream? = null
            while (input == null) { input = Termux.output(app, id); if (input == null) { if (result != null) return; Thread.sleep(Tail.PAUSE) } }
            val buffer = CharArray(8192)
            Tail(input) { result != null }.reader().use { r -> while (true) { val n = r.read(buffer); if (n < 0) break; output.add(buffer, n) } }
        } catch (e: IOException) { AppLog.w("CodeIDE", "TermuxRun", e) }
        catch (e: RuntimeException) { AppLog.w("CodeIDE", "TermuxRun", e) }   // Termux nie pozwala czytać: zostaje wynik na końcu
    }

    @Synchronized
    private fun finish(r: Termux.Result) {
        if (over) return
        over = true
        failed = r.error != null && !stopped
        val rest = r.error?.takeIf { failed } ?: r.output
        if (output.version == 0) output.add(rest.toCharArray(), rest.length)
        end(r.code)
        done(this)
    }

    override fun send(line: String) { Termux.exec(app, Termux.SEND, listOf(id, line), null) {} }

    override fun stop() {
        if (!running || stopped) return
        stopped = true
        Termux.exec(app, Termux.STOP, listOf(id), null) {}
        // Termux zamknięty przez system nie odpowie
        Thread({ Thread.sleep(5 * GRACE); Termux.Result(-1, "", null).let { if (result == null) result = it; finish(it) } }, "termux-stop").start()
    }
}

/** Plik, do którego inny proces jeszcze dopisuje: koniec dopiero po [ended]. */
internal class Tail(private val input: InputStream, private val ended: () -> Boolean) : InputStream() {
    override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 255 }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (true) {
            val last = ended()   // przed odczytem, żeby nie zgubić ostatniego zapisu
            val n = input.read(b, off, len)
            if (n > 0) return n
            if (last) return -1
            Thread.sleep(PAUSE)
        }
    }

    override fun close() = input.close()

    companion object { const val PAUSE = 100L }
}
