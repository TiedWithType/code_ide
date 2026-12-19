package com.code.ide.diag

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import com.code.ide.util.AppLog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Zapis awarii do Diagnostyki: nieobsłużony wyjątek → filesDir/diagnostics/crash-<czas>.txt (5 ostatnich, stos bez
 * ścieżek i treści – AppLog.redact), potem dotychczasowy handler (systemowy komunikat bez zmian). Do tego powody
 * zakończenia procesu z Androida (API 30+: awaria, ANR z wątkiem main, brak pamięci).
 */
object CrashLog {
    private const val KEEP = 5
    private val SAFE = listOf("OutOfMemoryError", "TransactionTooLargeException", "IndexOutOfBoundsException",
        "NegativeArraySizeException", "ArithmeticException", "StackOverflowError")
    @Volatile private var installed = false

    @JvmStatic
    fun install(context: Context) {
        if (installed) return
        installed = true
        val dir = File(context.applicationContext.filesDir, "diagnostics")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                dir.mkdirs()
                val sw = java.io.StringWriter()
                AppLog.redact(error).printStackTrace(java.io.PrintWriter(sw))
                // komunikaty tylko typów bez danych użytkownika (rozmiary, indeksy)
                val msgs = generateSequence(error) { it.cause }.take(8)
                    .filter { SAFE.any { n -> it.javaClass.name.endsWith(n) } }.mapNotNull { it.message?.let { m -> "${it.javaClass.simpleName}: ${m.take(300)}" } }
                    .joinToString("\n")
                val rt = Runtime.getRuntime()
                File(dir, "crash-${System.currentTimeMillis()}.txt").writeText(
                    "thread=${thread.name}\n" + (if (msgs.isEmpty()) "" else msgs + "\n") + "heap_used_mb=${(rt.totalMemory() - rt.freeMemory()) shr 20} max_mb=${rt.maxMemory() shr 20}\n" +
                        sw.toString().take(16000))
                dir.listFiles { f -> f.name.startsWith("crash-") }?.sortedByDescending { it.name }?.drop(KEEP)?.forEach { it.delete() }
            } catch (_: Throwable) {}
            previous?.uncaughtException(thread, error)
        }
    }

    /** Zapisane awarie (najnowsze pierwsze). */
    fun crashes(context: Context): JSONArray {
        val out = JSONArray()
        File(context.filesDir, "diagnostics").listFiles { f -> f.name.startsWith("crash-") }
            ?.sortedByDescending { it.name }?.forEach { f ->
                out.put(JSONObject().put("time", f.name.removePrefix("crash-").removeSuffix(".txt").toLongOrNull() ?: 0L)
                    .put("trace", f.readText().take(6000)))
            }
        return out
    }

    /** Powody zakończenia procesu (Android 11+): awaria, ANR (wątek main ze śladu), niski poziom pamięci. */
    fun exitReasons(context: Context): JSONArray {
        val out = JSONArray()
        if (Build.VERSION.SDK_INT < 30) return out
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        for (e in am.getHistoricalProcessExitReasons(context.packageName, 0, 8)) {
            val o = JSONObject().put("time", e.timestamp).put("reason", reason(e.reason)).put("status", e.status)
                .put("description", e.description ?: "").put("importance", e.importance)
                .put("pss_kb", e.pss).put("rss_kb", e.rss)
            if (e.reason == ApplicationExitInfo.REASON_ANR || e.reason == ApplicationExitInfo.REASON_CRASH) {
                try {
                    e.traceInputStream?.bufferedReader()?.use { r -> o.put("main_thread", mainThread(r.readLines())) }
                } catch (_: Exception) {}
            }
            out.put(o)
        }
        return out
    }

    /** Blok wątku "main" ze śladu ANR (do 80 linii). */
    internal fun mainThread(lines: List<String>): String {
        val start = lines.indexOfFirst { it.startsWith("\"main\"") }
        if (start < 0) return lines.take(40).joinToString("\n")
        val end = (start + 1 until lines.size).firstOrNull { lines[it].isBlank() } ?: lines.size
        return lines.subList(start, minOf(end, start + 80)).joinToString("\n")
    }

    private fun reason(r: Int) = when (r) {
        ApplicationExitInfo.REASON_ANR -> "anr"
        ApplicationExitInfo.REASON_CRASH -> "crash"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash_native"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "low_memory"
        ApplicationExitInfo.REASON_EXIT_SELF -> "exit_self"
        ApplicationExitInfo.REASON_SIGNALED -> "signaled"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "user_requested"
        ApplicationExitInfo.REASON_USER_STOPPED -> "user_stopped"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "excessive_resource"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permission_change"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "dependency_died"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "init_failure"
        else -> "other_$r"
    }
}
