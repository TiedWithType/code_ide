package com.code.ide.tools

import android.content.Context
import android.os.Build
import android.system.Os
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Uruchamianie Buna z pamięci aplikacji. Android nie pozwala uruchomić pobranego pliku wprost, więc ładuje go systemowy linker, a wywołuje skrypt
 * `libbun.so` z APK (folder bibliotek to jedyne miejsce, z którego aplikacja może uruchamiać). Dowiązania `bin/bun` i `bin/node` do tego skryptu
 * w PATH oraz [PRELOAD] sprawiają, że działa też Bun uruchomiony przez Buna (skrypty package.json, child_process, fork).
 */
object Bun {
    private const val PRELOAD = "preload.js"
    private const val LAUNCHER = "libbun.so"

    /** [error] – stderr, gdy nie jest połączony z [output]. */
    class Result(val code: Int, val output: String, val ms: Long, val error: String = "")

    /** Dowiązania i [PRELOAD]; po aktualizacji aplikacji folder bibliotek ma inną ścieżkę, więc sprawdzane przy każdym uruchomieniu. */
    @Synchronized
    private fun prepare(c: Context): File {
        val root = Programs.root(c)
        val bin = File(root, "bin").apply { mkdirs() }
        File(root, "home").mkdirs()
        val launcher = File(c.applicationInfo.nativeLibraryDir, LAUNCHER)
        for (name in listOf("bun", "bunx", "node")) {
            val link = File(bin, name)
            if (try { Os.readlink(link.path) } catch (e: Exception) { null } == launcher.path) continue
            link.delete()
            try { Os.symlink(launcher.path, link.path) } catch (e: android.system.ErrnoException) { throw IOException(e) }
        }
        val js = "process.execPath = process.argv[0] = ${org.json.JSONObject.quote(File(bin, "bun").path)};\nprocess.argv0 = 'bun';\n"
        File(root, PRELOAD).let { if (!it.isFile || it.readText() != js) it.writeText(js) }
        return bin
    }

    /** Proces Buna z pliku [program] w folderze [dir]; [merge] łączy stderr z wyjściem. */
    fun start(c: Context, program: File, args: List<String>, dir: File, merge: Boolean = true): Process {
        val bin = prepare(c)
        val b = ProcessBuilder(listOf(File(bin, "bun").path) + args).directory(dir).redirectErrorStream(merge)
        b.environment().apply {
            put("BUN_REAL", program.path)
            // na emulatorze x86 program arm64 ładuje linker tłumacza
            put("BUN_LD", if (Build.SUPPORTED_ABIS.first() == "arm64-v8a") "/system/bin/linker64" else "/system/bin/arm64/linker64")
            put("BUN_OPTIONS", "--preload=" + File(Programs.root(c), PRELOAD).path)
            put("PATH", bin.path + ":" + (get("PATH") ?: "/system/bin"))
            put("HOME", File(Programs.root(c), "home").path)
            put("TMPDIR", c.cacheDir.path)
            put("NO_COLOR", "1")
        }
        return b.start()
    }

    /** Uruchamia, podaje [input] i czeka najwyżej [limit] ms (potem kończy proces, kod 137). Poza wątkiem interfejsu. */
    fun run(c: Context, program: File, args: List<String>, dir: File, limit: Long, input: String? = null): Result {
        val p = start(c, program, args, dir)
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

    private const val MAX_OUTPUT = 4L shl 20

    /** Próba na przykładowych plikach: nazwa kroku → wynik i czy się zgadza. */
    fun selfTest(c: Context, program: File, version: String): List<Triple<String, Result, Boolean>> {
        val dir = File(c.cacheDir, "bun-test").apply { deleteRecursively(); mkdirs() }
        try {
            File(dir, "user.ts").writeText("export class User { name = \"Ada\"; greet(): string { return \"Hi, \" + this.name; } }\n")
            File(dir, "main.ts").writeText("import { User } from \"./user\";\nconst user: User = new User();\nconsole.log(user.greet(), Math.round(process.memoryUsage().rss / 1048576));\n")
            File(dir, "bad.ts").writeText("import { User } from \"./user\";\nnew User().leave();\n")
            File(dir, "child.ts").writeText("import { execFileSync } from \"node:child_process\";\nconsole.log(execFileSync(\"node\", [\"-e\", \"console.log(6 * 7)\"]).toString().trim());\n")
            fun step(name: String, args: List<String>, input: String? = null, good: (Result) -> Boolean) =
                run(c, program, args, dir, 60000, input).let { Triple(name, it, good(it)) }
            return listOf(
                step("--version", listOf("--version")) { it.code == 0 && it.output.trim() == version },
                step("run", listOf("main.ts")) { it.code == 0 && it.output.startsWith("Hi, Ada ") },
                step("check", listOf("check", "--no-pretty", "bad.ts")) { it.code != 0 && "bad.ts(2,12): error TS2339" in it.output },
                step("lint", listOf("lint", "-f", "unix", "--stdin", "--stdin-filename=a.js", "--rule", "no-debugger: error"), "debugger;\n") { "no-debugger" in it.output },
                step("fmt", listOf("fmt", "--stdin-filepath=a.css"), "a{color:red}") { it.code == 0 && it.output == "a {\n  color: red;\n}\n" },
                step("node", listOf("child.ts")) { it.code == 0 && it.output.trim() == "42" },
            )
        } finally { dir.deleteRecursively() }
    }
}
