package com.code.ide.tools

import java.io.File

/** Sesja terminala z karty edytora: wyjście i folder, do zamknięcia karty. Bez zależności od Androida (testy hosta). */
class Terminal(/** folder roboczy: `~`, `cd` bez argumentu i początek pracy */ val home: File, val history: ArrayList<String> = ArrayList()) {
    val output = Output()
    var last: BunRun? = null
    /** Folder, w którym zaczyna polecenie; wynik `cd` w dłuższym poleceniu jest w [BunRun.dir]. */
    private var base = home
    val dir: File get() = last?.dir?.takeIf { it.isDirectory && inside(it) } ?: base.takeIf { it.isDirectory } ?: home

    /** Zaczyna w folderze [dir], niezależnie od wcześniejszego `cd`. */
    fun start(dir: File) { last = null; base = dir }

    /** Terminal nie wychodzi ponad folder projektu. To wygoda, nie zabezpieczenie: programy sięgną dalej pełną ścieżką. */
    private fun inside(f: File) = f.normalize().startsWith(home.normalize())

    /** Samo `cd`: null – to nie ono, więc zajmuje się nim powłoka; inaczej komunikat (tekst i folder) albo pusty, gdy folder zmieniony. */
    fun cd(line: String): Pair<String, String>? {
        val raw = CD.matchEntire(line)?.groupValues?.get(1)?.trim() ?: return null
        val path = when {
            raw.length > 1 && raw[0] in "'\"" && raw.last() == raw[0] && raw.indexOf(raw[0], 1) == raw.length - 1 && '$' !in raw -> raw.substring(1, raw.length - 1)
            Regex("(?:[^\\s\\\\'\"$`*?\\[{;&|<>()#]|\\\\.)*").matches(raw) && raw != "-" -> raw.replace(Regex("\\\\(.)"), "$1")
            else -> return null
        }
        val to = when {
            path.isEmpty() || path == "~" && raw == path -> home
            path.startsWith("~/") && raw[0] == '~' -> File(home, path.substring(2))
            path.startsWith("/") -> File(path)
            else -> File(dir, path)
        }.normalize()
        if (!inside(to)) return "terminal_outside" to name(home)
        if (!to.isDirectory) return "terminal_no_folder" to path
        start(to)
        return "" to ""
    }
    val prompt: String get() = name(dir) + " $ "

    /** Wiersz ze znakiem zachęty i poleceniem [line]. */
    fun echo(line: String) = output.start("\u001B[32m$prompt\u001B[0m$line\n")

    /** Kolejność jak wpisywane, bez powtórzeń. */
    fun remember(line: String) { history.remove(line); history.add(line); if (history.size > MAX_HISTORY) history.removeAt(0) }

    /** Tab po [text]: ile znaków z końca zastąpić i czym, a gdy nic nie przybywa – pasujące pliki do wypisania. */
    class Completion(val cut: Int, val insert: String, val names: List<String>)

    fun complete(text: String): Completion? {
        var from = text.length   // początek słowa; odstęp po \ należy do nazwy
        while (from > 0 && (text[from - 1] !in " |&;<>(" || (from > 1 && text[from - 2] == '\\'))) from--
        val word = text.substring(from)
        val typed = word.substringAfterLast('/')
        fun plain(s: String) = s.replace(Regex("\\\\(.)"), "$1")
        val name = plain(typed)
        val folder = plain(word.dropLast(typed.length)).let { if (it.startsWith("/")) File(it) else File(dir, it) }
        val found = folder.listFiles().orEmpty().filter { it.name.startsWith(name) && (name.isNotEmpty() || !it.isHidden) }
            .map { if (it.isDirectory) it.name + "/" else it.name }.sortedWith(String.CASE_INSENSITIVE_ORDER)
        val common = found.reduceOrNull { a, b -> a.commonPrefixWith(b) } ?: return null
        val end = if (found.size == 1 && !common.endsWith("/")) " " else ""
        return Completion(typed.length, common.replace(Regex("[^\\w./@:+,=%~\\-\\u0080-\\uFFFF]"), "\\\\$0") + end, if (common.length > name.length || found.size == 1) emptyList() else found)
    }

    /** Ostatnie [max] znaków wyjścia z barwami (kody SGR); samo `\r` zaczyna wiersz od nowa (paski postępu). Inne kody terminala są pomijane, także czyszczenie ekranu przy każdym przeładowaniu serwera. */
    class Output(private val max: Int = 100_000) {
        /** Wygląd tekstu od miejsca [at]: [color] 0–7 albo -1 (zwykły). */
        data class Run(val at: Int, val color: Int, val bold: Boolean, val dim: Boolean)

        private val text = StringBuilder()
        private val runs = ArrayList<Run>()
        private val code = StringBuilder()
        private var escape = 0   // 1 – po ESC, 2 – „[…”, 3 – „]…”
        private var back = false
        private var style = PLAIN
        private var from = 0
        @Volatile var version = 0; private set

        /** Tekst aplikacji od nowego wiersza, bez barwy zostawionej przez poprzedni program. */
        @Synchronized fun start(line: String) {
            escape = 0; back = false
            if (text.isNotEmpty() && !text.endsWith("\n")) text.append('\n')
            style(PLAIN)
            from = text.length
            add(line)
        }

        /** Przygaszony wiersz aplikacji, na przykład kod błędu po poleceniu. */
        fun note(line: String) = start("\u001B[2m$line\u001B[0m\n")

        fun add(line: String) = add(line.toCharArray(), line.length)

        @Synchronized fun add(chars: CharArray, count: Int) {
            for (i in 0 until count) {
                val c = chars[i]
                when {
                    escape == 1 -> { code.setLength(0); escape = when (c) { '[' -> 2; ']' -> 3; else -> 0 } }
                    escape == 2 -> if (c in '@'..'~') { escape = 0; if (c == 'm') sgr() } else if (code.length < MAX_CODE) code.append(c)
                    escape == 3 -> if (c == '\u0007') escape = 0 else if (c == '\u001B') escape = 1
                    c == '\u001B' -> escape = 1
                    c == '\r' -> back = true
                    else -> {
                        if (back && c != '\n') {
                            text.setLength(text.lastIndexOf("\n") + 1)
                            while (runs.isNotEmpty() && runs.last().at > text.length) runs.removeAt(runs.size - 1)
                            style(style)
                        }
                        back = false
                        if (c >= ' ' || c == '\n' || c == '\t') text.append(c)
                    }
                }
            }
            if (text.length > max * 2) cut()
            version++
        }

        private fun style(s: Run) {
            style = s
            if (runs.lastOrNull()?.at == text.length) runs.removeAt(runs.size - 1)
            val now = runs.lastOrNull() ?: PLAIN
            if (now.copy(at = 0) != s.copy(at = 0)) runs.add(s.copy(at = text.length))
        }

        private fun sgr() {
            val n = code.split(';').map { it.toIntOrNull() ?: 0 }
            var s = style; var i = 0
            while (i < n.size) when (val v = n[i++]) {
                0 -> s = PLAIN
                1 -> s = s.copy(bold = true)
                2 -> s = s.copy(dim = true)
                22 -> s = s.copy(bold = false, dim = false)
                in 30..37 -> s = s.copy(color = v - 30)
                in 90..97 -> s = s.copy(color = v - 90)
                39 -> s = s.copy(color = -1)
                38, 48 -> {   // 5;n – paleta, 2;r;g;b – dowolna barwa: zostaje zwykła
                    val p = n.getOrElse(i + 1) { 0 }
                    if (v == 38) s = s.copy(color = if (n.getOrNull(i) == 5 && p < 16) p % 8 else -1)
                    i += if (n.getOrNull(i) == 5) 2 else 4
                }
            }
            style(s)
        }

        /** Zostaje najwyżej [max] znaków razem z „…”, od początku wiersza. */
        private fun cut() {
            val at = text.length - max + 2
            val n = text.indexOf("\n", at - 1).let { if (it < 0) at else it + 1 }
            text.delete(0, n).insert(0, "…\n")
            val shift = n - 2
            val first = runs.lastOrNull { it.at <= n }
            runs.removeAll { it.at <= n }
            runs.replaceAll { it.copy(at = it.at - shift) }
            if (first != null) runs.add(0, first.copy(at = 2))
            from = maxOf(2, from - shift)
        }

        @Synchronized fun clear() { text.setLength(0); runs.clear(); style = PLAIN; from = 0; version++ }

        /** Tekst i początki jego barw. */
        @Synchronized fun text(): Pair<String, List<Run>> { if (text.length > max) cut(); return text.toString() to runs.toList() }

        /** Tylko wyjście ostatniego polecenia. */
        @Synchronized fun latest(): String = text.substring(minOf(from, text.length))
    }

    companion object {
        /** Nazwa folderu w znaku zachęty i na karcie; pamięć telefonu (`…/0`) pod swoim krótkim adresem. */
        fun name(dir: File) = if (dir.path == "/storage/emulated/0") "sdcard" else dir.name.ifEmpty { "/" }

        private val CD = Regex("cd(\\s.*)?")

        /** Słowa, od których zaczyna się polecenie dla systemowej `sh`: składnia nieznana powłoce Buna, `ls` (w Bunie bez sortowania) i sam Bun (drugi proces tylko zajmowałby pamięć). */
        private val SYSTEM = ("for while until do done case esac select function if then elif else fi time { } ! [ [[ test . source eval exec command type trap set unset shift " +
            "return break continue local read wait jobs fg bg alias unalias readonly typeset let ulimit umask cd ls bun bunx node").split(' ').toSet()

        /** Czy polecenie [line] rozumie powłoka Buna (`bun exec`); reszta działa w systemowej `sh`. */
        fun bun(line: String): Boolean {
            var i = 0
            var depth = 0   // $( )
            var double = false
            var first = true   // miejsce na nazwę polecenia
            fun next(n: Int = 1) = line.getOrNull(i + n)
            while (i < line.length) {
                val c = line[i]
                when {
                    c == '\\' -> { if (next() == null) return false; i++; first = false }
                    c == '"' -> { double = !double; first = false }
                    c == '$' -> if (next() == '(') { if (double || next(2) == '(') return false; depth++; first = true; i++ }
                        else { if (next()?.let { it.isLetter() || it == '_' } != true) return false; first = false }
                    c == '`' -> return false
                    double -> {}
                    c == '\'' -> { i = line.indexOf('\'', i + 1); if (i < 0) return false; first = false }
                    c == '(' || c == '<' && next() == '<' -> return false
                    c == ')' -> { if (--depth < 0) return false; first = false }
                    c == ';' -> { if (next() == ';') return false; first = true }
                    c == '|' -> { if (next() == '|') i++; first = true }
                    c == '&' -> { if (next() != '&') return false; i++; first = true }
                    c == '>' && next() == '&' -> {   // tylko `2>&1` na końcu polecenia i bez zapisu do pliku
                        if (line.count { it == '>' } > 1 || line.getOrNull(i - 1) != '2' || next(2) != '1' || line.substring(i + 3).trimStart().let { it.isNotEmpty() && it[0] !in "|;&)" }) return false
                        i += 2
                    }
                    c.isWhitespace() || c in "<>" -> {}
                    c == '#' -> return false
                    else -> {
                        val from = i
                        while (i < line.length && !line[i].isWhitespace() && line[i] !in "\\\"'$`()<>;|&") i++
                        val word = line.substring(from, i)
                        if (first && word in SYSTEM) return false
                        if (!ASSIGN.containsMatchIn(word)) first = false
                        i--
                    }
                }
                i++
            }
            return !double && depth == 0
        }
        private val ASSIGN = Regex("^[A-Za-z_]\\w*=")

        /** Zamyka terminal, z kodem albo bez. */
        val EXIT = Regex("exit(\\s+\\d+)?\\s*;?")
        private const val MAX_HISTORY = 200
        private const val MAX_CODE = 64
        private val PLAIN = Output.Run(0, -1, false, false)
        /** Odcienie czerwieni, zieleni, żółci, błękitu, purpury i cyjanu. */
        private val HUES = intArrayOf(0, 110, 45, 220, 295, 185)

        /** Osiem barw terminala z motywu: [dim] i [text] na końcach, między nimi [colors] o najbliższym odcieniu; blade przegrywają z nasyconymi. */
        fun palette(dim: Int, text: Int, colors: List<Int>): IntArray =
            intArrayOf(dim) + HUES.map { hue -> colors.minByOrNull { distance(it, hue) } ?: text } + text

        private fun distance(color: Int, hue: Int): Float {
            val r = (color shr 16 and 255) / 255f; val g = (color shr 8 and 255) / 255f; val b = (color and 255) / 255f
            val max = maxOf(r, g, b); val min = minOf(r, g, b); val d = max - min
            if (d == 0f) return 400f
            val h = 60 * when (max) { r -> (g - b) / d; g -> 2 + (b - r) / d; else -> 4 + (r - g) / d }
            val away = Math.floorMod((h - hue).toInt(), 360).let { minOf(it, 360 - it) }
            return away + 40 * (1 - d / (1 - Math.abs(max + min - 1)))
        }
    }
}
