package com.code.ide.tools

import android.content.Context
import android.system.OsConstants
import com.code.ide.files.AppSpace
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Sprawdzanie i formatowanie Bunem: jeden proces ze skryptem [SCRIPT] rozszerzenia na zlecenie; umowa w nagłówku android/tools/src/bun/check.ts.
 * Tu tylko folder roboczy w pamięci podręcznej aplikacji, limit czasu i przerwanie. W folderze użytkownika nic nie powstaje.
 */
object BunTool {
    /** Skrypt rozszerzenia; starsze go nie mają. */
    private const val SCRIPT = "check.js"
    /** Błąd odpowiedzi: rozszerzenie sprzed [SCRIPT]. */
    const val OLD = "old"
    /** Metoda [run]: problemy całego folderu `path`; `storage` – nazwy ukryte w pamięci aplikacji. */
    const val PROJECT = "project"
    /** Metoda [run]: tekst po bezpiecznych poprawkach reguł ([Problem.Fix.safe]); odpowiedź jak z `format`. */
    const val FIX = "fix"
    /** Metoda [run]: próba programu w `version` na przykładowych plikach; kroki z `name`, `ok`, `code`, `output`, `ms`. */
    const val TEST = "test"

    private class Work : ToolHost.Job, Runnable {
        private var process: Process? = null
        val id = System.nanoTime().toString()
        @Volatile var why = ""
            private set

        @Synchronized fun add(p: Process) { process = p; if (why.isNotEmpty()) p.destroyForcibly() }
        @Synchronized private fun stop(reason: String) {
            if (why.isNotEmpty()) return
            why = reason
            process?.destroyForcibly()
            threads.execute(::end)
        }
        /** Także `lint`, `check` i procesy zostawione przez konfigurację projektu: trzymałyby wyjście, a z nim to sprawdzanie. */
        fun end() = Bun.signal(id, OsConstants.SIGKILL)
        /** Limit czasu. */
        override fun run() = stop("timeout")
        override fun cancel() = stop("cancelled")
    }

    private val threads = Executors.newCachedThreadPool { Thread(it, "bun-tool").apply { isDaemon = true } }
    private val number = AtomicInteger()

    fun run(context: Context, t: ToolsEngine.Tool, method: String, limit: Long, request: () -> JSONObject, done: (ToolHost.Answer) -> Unit): ToolHost.Job {
        val c = context.applicationContext
        val work = Work()
        if (SCRIPT !in t.tool.scripts) { Ui.main.post { done(ToolHost.Answer(null, OLD)) }; return work }
        Ui.main.postDelayed(work, limit)
        threads.execute {
            val folder = File(c.cacheDir, "bun-check")
            // pierwsze sprząta po zabitej aplikacji, zanim inne założy tu swój folder; w kopii są dowiązania do node_modules projektu
            val n = synchronized(number) { number.incrementAndGet().also { if (it == 1) AppSpace.delete(folder) } }
            val dir = File(folder, n.toString())
            val value = try {
                dir.mkdirs()
                val r = request()
                if ((r.opt("path") as? String)?.let(::File)?.startsWith(c.cacheDir) == true) r.remove("path")   // kopia pliku z innej aplikacji: bez projektu obok
                val p = Bun.start(c, Programs.file(c, t.tool.program!!), listOf(File(Programs.root(c), SCRIPT).path), dir, merge = false, env = mapOf(Bun.MARK to work.id)).also(work::add)
                answer(method, Bun.finish(p, r.put("method", method).put("work", dir.path).toString()))
            } catch (e: Exception) { if (work.why.isEmpty()) AppLog.w("CodeIDE", "BunTool", e); null } finally { work.end(); AppSpace.delete(dir) }
            Ui.main.post {
                Ui.main.removeCallbacks(work)
                done(if (value == null || work.why.isNotEmpty()) ToolHost.Answer(null, work.why.ifEmpty { "script" }) else ToolHost.Answer(value))
            }
        }
        return work
    }

    /** Odpowiedź skryptu; nieudana próba [TEST] to też wynik: Bun, który się nie uruchamia. */
    internal fun answer(method: String, r: Bun.Result): Any {
        if (r.code == 0) return JSONTokener(r.output).nextValue()
        if (method != TEST) throw IOException("$method ${r.code}")
        return JSONArray().put(JSONObject().put("name", "bun").put("code", r.code).put("output", r.output + r.error))
    }
}
