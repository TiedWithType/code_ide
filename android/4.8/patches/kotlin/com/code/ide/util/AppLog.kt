package com.code.ide.util

import android.util.Log

/**
 * AUD2-5: logi błędów bez treści wyjątków. Komunikaty wyjątków IO zawierają ścieżki i nazwy plików
 * użytkownika (czytelne przez adb logcat); tu zostaje klasa wyjątku i stos, bez komunikatów.
 */
object AppLog {
    @JvmStatic fun e(tag: String, what: String, t: Throwable) { Log.e(tag, what, redact(t)) }
    @JvmStatic fun w(tag: String, what: String, t: Throwable) { Log.w(tag, what, redact(t)) }

    internal fun redact(t: Throwable, depth: Int = 0): Throwable {
        val cause = t.cause?.takeIf { depth < 8 && it !== t }?.let { redact(it, depth + 1) }
        return Throwable(t.javaClass.name, cause).also { it.stackTrace = t.stackTrace }
    }
}
