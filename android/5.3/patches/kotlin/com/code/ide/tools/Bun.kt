package com.code.ide.tools

import android.content.Context
import android.os.Build
import android.system.Os
import com.code.ide.extension.ExtensionsEngine
import com.code.ide.files.AppSpace
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Uruchamianie Buna z pamięci aplikacji. Android nie pozwala uruchomić pobranego pliku wprost, więc ładuje go systemowy linker, a wywołuje skrypt
 * `libbun.so` z APK (folder bibliotek to jedyne miejsce, z którego aplikacja może uruchamiać). Dowiązania [NAMES] do tego skryptu w PATH oraz skrypty z rozszerzenia
 * (źródła: android/tools/src/bun; launcher.sh – polecenia z node_modules/.bin, powłoka skryptów package.json i `bun x`; preload.js – child_process, fork) sprawiają, że działa też to, co uruchamia sam Bun.
 */
object Bun {
    private val NAMES = listOf("bun", "bunx", "node", "sh", "bash", "bun-file")
    private const val LAUNCHER = "libbun.so"

    /** [error] – stderr, gdy nie jest połączony z [output]. */
    class Result(val code: Int, val output: String, val ms: Long, val error: String = "")

    /** Skrypty zainstalowanego rozszerzenia, z którego jest [program]. */
    private fun scripts(c: Context, program: File): List<File> = ExtensionsEngine.store(c).list().firstNotNullOfOrNull { e ->
        e.manifest.tools.values.firstOrNull { t -> t.program?.let { Programs.file(c, it) } == program }?.let(e::scripts)?.takeIf { it.isNotEmpty() }
    }.orEmpty()

    /** Dowiązania i kopie [scripts]; po aktualizacji aplikacji folder bibliotek ma inną ścieżkę, więc sprawdzane przy każdym uruchomieniu. */
    @Synchronized
    private fun prepare(c: Context, scripts: List<File>): File {
        if (scripts.isEmpty()) throw IOException("scripts")
        val root = Programs.root(c)
        val bin = File(root, "bin").apply { mkdirs() }
        for (name in listOf("home", "cmd")) File(root, name).mkdirs()
        val launcher = File(c.applicationInfo.nativeLibraryDir, LAUNCHER)
        val links = NAMES.map { File(bin, it) }
        if (links.any { try { Os.readlink(it.path) } catch (e: Exception) { null } != launcher.path }) File(root, "cmd").listFiles()?.forEach { it.delete() }   // też prowadzą do starej ścieżki
        for (link in links) {
            if (try { Os.readlink(link.path) } catch (e: Exception) { null } == launcher.path) continue
            link.delete()
            try { Os.symlink(launcher.path, link.path) } catch (e: android.system.ErrnoException) { throw IOException(e) }
        }
        for (f in scripts) {
            val to = File(root, f.name)
            if (to.length() != f.length() || to.lastModified() <= f.lastModified()) f.copyTo(to, overwrite = true)   // bez czytania: ts.js jest duży
        }
        return bin
    }

    /** Proces Buna z pliku [program] w folderze [dir]; [merge] łączy stderr z wyjściem, [env] – dodatkowe zmienne; [scripts] – inne niż w zainstalowanym rozszerzeniu; [name] – `sh` zamiast Buna. */
    fun start(c: Context, program: File, args: List<String>, dir: File, merge: Boolean = true, env: Map<String, String> = emptyMap(),
              scripts: List<File> = scripts(c, program), name: String = "bun"): Process {
        val bin = prepare(c, scripts)
        val b = ProcessBuilder(listOf(File(bin, name).path) + args).directory(dir).redirectErrorStream(merge)
        b.environment().apply {
            put("BUN_REAL", program.path)
            // na emulatorze x86 program arm64 ładuje linker tłumacza
            put("BUN_LD", if (Build.SUPPORTED_ABIS.first() == "arm64-v8a") "/system/bin/linker64" else "/system/bin/arm64/linker64")
            put("BUN_DIR", bin.parent!!)
            put("BUN_OPTIONS", "--preload=" + File(bin.parentFile, "preload.js").path)
            put("PATH", bin.path + ":" + (get("PATH") ?: "/system/bin"))
            put("HOME", File(Programs.root(c), "home").path)
            put("TMPDIR", c.cacheDir.path)
            if ("FORCE_COLOR" !in env) put("NO_COLOR", "1")
            putAll(env)
        }
        return b.start()
    }

    /** Uruchamia, podaje [input] i czeka najwyżej [limit] ms (potem kończy proces, kod 137). Poza wątkiem interfejsu. */
    fun run(c: Context, program: File, args: List<String>, dir: File, limit: Long, input: String? = null, scripts: List<File> = scripts(c, program)): Result {
        val p = start(c, program, args, dir, scripts = scripts)
        Thread({ if (!p.waitFor(limit, TimeUnit.MILLISECONDS)) p.destroyForcibly() }, "bun-limit").start()
        return finish(p, input)
    }

    /** Podaje [input], czyta całe wyjście i czeka na koniec. */
    fun finish(p: Process, input: String?): Result {
        val from = System.nanoTime()
        Thread({ try { p.outputStream.use { o -> input?.let { o.write(it.toByteArray()) } } } catch (e: IOException) { /* proces już skończył */ } }, "bun-input").start()
        fun read(stream: java.io.InputStream): String {
            val out = java.io.ByteArrayOutputStream()
            try { stream.use { com.code.ide.util.Https.copy(it, out, MAX_OUTPUT) } } catch (e: IOException) { p.destroyForcibly() }
            return out.toString("UTF-8")
        }
        var error = ""
        val errors = Thread({ error = read(p.errorStream) }, "bun-errors").apply { start() }
        val out = read(p.inputStream)
        errors.join()
        return Result(p.waitFor(), out, (System.nanoTime() - from) / 1000000, error)
    }

    private const val MAX_OUTPUT = 32L shl 20   // sformatowany tekst z ToolsEngine.MAX_PROGRAM_TEXT znaków, z zapasem na wcięcia i znaki po kilka bajtów

    /** Zmienna środowiska, którą dziedziczą procesy potomne (preload.js dokłada ją, gdy skrypt podaje własne środowisko). */
    const val MARK = "CODE_IDE_RUN"

    /** Sygnał dla wszystkich procesów z [MARK]=[id]; czyta /proc, więc poza wątkiem interfejsu. */
    fun signal(id: String, signal: Int) {
        for (pid in marked(File("/proc"), "$MARK=$id")) try { Os.kill(pid, signal) } catch (e: Exception) { /* skończył się sam */ }
    }

    /** Procesy tej aplikacji z wpisem [entry] w środowisku. */
    internal fun marked(proc: File, entry: String): List<Int> = proc.list().orEmpty().mapNotNull { it.toIntOrNull() }.filter { pid ->
        try { ("\u0000" + File(proc, "$pid/environ").readBytes().toString(Charsets.ISO_8859_1) + "\u0000").contains("\u0000" + entry + "\u0000") } catch (e: IOException) { false }
    }

    /** Próba na przykładowych plikach: nazwa kroku → wynik i czy się zgadza. */
    fun selfTest(c: Context, program: File, version: String): List<Triple<String, Result, Boolean>> {
        val dir = File(c.cacheDir, "bun-test").apply { AppSpace.delete(this); mkdirs() }
        try {
            File(dir, "user.ts").writeText("export class User { name = \"Ada\"; greet(): string { return \"Hi, \" + this.name; } }\n")
            File(dir, "main.ts").writeText("import { User } from \"./user\";\nconst user: User = new User();\nconsole.log(user.greet(), Math.round(process.memoryUsage().rss / 1048576));\n")
            File(dir, "bad.ts").writeText("import { User } from \"./user\";\nnew User().leave();\n")
            File(dir, "child.ts").writeText("import { execFileSync } from \"node:child_process\";\nconsole.log(execFileSync(\"node\", [\"-e\", \"console.log(6 * 7)\"]).toString().trim());\n")
            File(dir, "package.json").writeText("{\"scripts\":{\"hello\":\"hello-cli 7 && echo ok\"}}")
            File(dir, "node_modules/hello").mkdirs(); File(dir, "node_modules/.bin").mkdirs()
            File(dir, "node_modules/hello/cli.js").apply { writeText("#!/usr/bin/env node\nconsole.log(6 * process.argv[2]);\n"); setExecutable(true) }
            Os.symlink("../hello/cli.js", File(dir, "node_modules/.bin/hello-cli").path)
            fun step(name: String, args: List<String>, input: String? = null, good: (Result) -> Boolean) =
                run(c, program, args, dir, 60000, input).let { Triple(name, it, good(it)) }
            return listOf(
                step("--version", listOf("--version")) { it.code == 0 && it.output.trim() == version },
                step("run", listOf("main.ts")) { it.code == 0 && it.output.startsWith("Hi, Ada ") },
                step("check", listOf("check", "--no-pretty", "bad.ts")) { it.code != 0 && "bad.ts(2,12): error TS2339" in it.output },
                step("lint", listOf("lint", "-f", "unix", "--stdin", "--stdin-filename=a.js", "--rule", "no-debugger: error"), "debugger;\n") { "no-debugger" in it.output },
                step("fmt", listOf("fmt", "--stdin-filepath=a.css"), "a{color:red}") { it.code == 0 && it.output == "a {\n  color: red;\n}\n" },
                step("node", listOf("child.ts")) { it.code == 0 && it.output.trim() == "42" },
                step("package.json", listOf("run", "--silent", "hello")) { it.code == 0 && it.output.trim() == "42\nok" },
            )
        } finally { AppSpace.delete(dir) }
    }
}
