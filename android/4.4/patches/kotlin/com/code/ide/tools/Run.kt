package com.code.ide.tools

import android.content.Context
import java.io.File

/** Polecenie uruchomione przez użytkownika ([BunRun] albo [TermuxRun]): jedno naraz, wyjście w pamięci, działa także po wyjściu z ekranu [RunActivity]. */
abstract class Run(val command: String, val dir: File) {
    val output = Output()
    private val started = System.nanoTime()
    protected val id = started.toString()
    @Volatile var ms = 0L; private set
        get() = if (code == null) (System.nanoTime() - started) / 1000000 else field
    /** null – jeszcze działa. */
    @Volatile var code: Int? = null; private set
    @Volatile var stopped = false; protected set
    /** Program się nie uruchomił. */
    @Volatile var failed = false; protected set
    val running get() = code == null

    /** Adres strony z wyjścia, na przykład serwera `bun index.html`. */
    var url: String? = null; private set

    fun findUrl(text: String) { if (url == null) url = LOCAL.find(text)?.value?.replaceFirst("0.0.0.0", "localhost") }

    protected fun end(result: Int) { ms = ms; code = result }

    /** Wiersz na wejście programu. */
    abstract fun send(line: String)

    /** Najpierw prośba o zakończenie, po chwili przymus. */
    abstract fun stop()

    /** Folder, w którym działają polecenia; [lines] – gotowe polecenia pod strzałką, [start] – [done] w wątku roboczym. */
    abstract class Place(val dir: File) {
        abstract val termux: Boolean
        abstract fun lines(): List<String>
        abstract fun start(c: Context, line: String, done: (Run) -> Unit): Run
        /** Poprzednie polecenie musi być już zakończone. */
        fun run(c: Context, line: String, done: (Run) -> Unit) { current = start(c, line, done) }
    }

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
        const val GRACE = 1000L
        private val LOCAL = Regex("https?://(?:localhost|127\\.0\\.0\\.1|0\\.0\\.0\\.0|\\[::1?])(?::\\d+)?(?:/[^\\s\"'<>)]*)?")

        /** Ostatnie polecenie: działające albo zakończone. */
        @Volatile var current: Run? = null; private set
    }
}
