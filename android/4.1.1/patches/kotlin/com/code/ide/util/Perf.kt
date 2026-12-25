package com.code.ide.util

import android.os.Trace

/** Sekcje Systrace dla długich operacji (wyłączają się po pierwszym błędzie). */
internal object Perf {
    @Volatile private var enabled = true

    fun begin(name: String): Boolean {
        if (!enabled) return false
        return try { Trace.beginSection(name); true } catch (t: Throwable) { enabled = false; false }
    }

    fun end(started: Boolean) {
        if (!started) return
        try { Trace.endSection() } catch (t: Throwable) { enabled = false }
    }
}
