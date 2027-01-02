package com.code.ide.tools

import com.code.ide.util.replaceText
import java.io.File
import java.io.IOException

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
    private fun inside(f: File) = f.normalize().startsWith(home.normalize()) ||
        try { f.canonicalFile.startsWith(home.canonicalFile) } catch (e: IOException) { false }   // ten sam folder pod innym adresem: /sdcard

    /** Jedno słowo powłoki bez zmiennych, wzorców i łączenia poleceń; null – nim zajmuje się powłoka. */
    private fun word(raw: String): String? = when {
        raw.length > 1 && raw[0] in "'\"" && raw.last() == raw[0] && raw.indexOf(raw[0], 1) == raw.length - 1 && '$' !in raw -> raw.substring(1, raw.length - 1)
        WORD.matches(raw) -> raw.replace(Regex("\\\\(.)"), "$1")
        else -> null
    }

    /** Miejsce wskazane słowem [path]; `~` tylko bez cudzysłowu ([raw]). */
    private fun resolve(path: String, raw: String): File = when {
        path.isEmpty() || path == "~" && raw == path -> home
        path.startsWith("~/") && raw[0] == '~' -> File(home, path.substring(2))
        path.startsWith("/") -> File(path)
        else -> File(dir, path)
    }.normalize()

    /** Samo `cd`: null – to nie ono, więc zajmuje się nim powłoka; inaczej komunikat (tekst i folder) albo pusty, gdy folder zmieniony. */
    fun cd(line: String): Pair<String, String>? {
        val raw = CD.matchEntire(line)?.groupValues?.get(1)?.trim() ?: return null
        val path = word(raw)?.takeIf { raw != "-" } ?: return null
        val to = resolve(path, raw)
        if (!inside(to)) return "terminal_outside" to name(home)
        if (!to.isDirectory) return "terminal_no_folder" to path
        start(to)
        return "" to ""
    }

    /** Miejsce w pliku, liczone od zera. */
    data class Place(val file: File, val line: Int, val column: Int)

    /** `open plik[:wiersz[:kolumna]]`: null – to nie ono; inaczej miejsce albo komunikat (tekst i nazwa). */
    fun open(line: String): Pair<Place?, Pair<String, String>>? {
        val raw = OPEN.matchEntire(line)?.groupValues?.get(1)?.trim() ?: return null
        val path = word(raw)?.takeIf { it.isNotEmpty() } ?: return null to ("terminal_open_usage" to "")
        val whole = resolve(path, raw)
        if (whole.isFile) return Place(whole, 0, 0) to ("" to "")
        val at = PLACE.matchEntire(path)?.groupValues
        val file = if (at == null) whole else resolve(at[1], raw)
        return if (file.isFile) Place(file, number(at?.get(2)), number(at?.get(3))) to ("" to "")
        else null to ((if (file.isDirectory) "terminal_is_folder" else "terminal_no_file") to (at?.get(1) ?: path))
    }

    /** Odnośnik do pliku w wyjściu: znaki [start]–[end]. */
    data class Link(val start: Int, val end: Int, val place: Place)

    private val found = HashMap<String, File?>()

    /** Miejsca w istniejących plikach (`src/a.ts:12:5`, `a.ts(12,5)`, ślad stosu) w [text] od [from]; [starts] – foldery poleceń z [Output.text]. */
    fun links(text: String, from: Int = 0, starts: List<Pair<Int, File>> = emptyList()): List<Link> {
        if (found.size > MAX_FOUND) found.clear()
        return LINK.findAll(text, from).mapNotNull { m ->
            val g = m.groupValues
            val path = g[1].ifEmpty { g[2] }
            // folder polecenia, a gdy samo go zmieniło – ten, w którym skończyło
            val at = if (path.startsWith("/")) emptyList() else starts.indexOfLast { it.first <= m.range.first }.let { i -> listOf(starts.getOrNull(i)?.second ?: base, starts.getOrNull(i + 1)?.second ?: dir, home) }
            val file = found.getOrPut("$path\n$at") { if (at.isEmpty()) File(path).takeIf(File::isFile) else at.map { File(it, path) }.firstOrNull(File::isFile) } ?: return@mapNotNull null
            Link(m.range.first, m.range.last + 1, Place(file.normalize(), number(g[3].ifEmpty { g[5] }), number(g[4].ifEmpty { g[6] })))
        }.toList()
    }

    /** Podpowiedź po „not found” w ostatnim wyjściu: tekst i jego argumenty; null – powłoka nie zgłosiła braku polecenia. */
    fun hint(line: String): Pair<String, List<String>>? {
        val name = MISSING.findAll(output.latest()).lastOrNull()?.groupValues?.get(1)?.takeIf { '/' !in it } ?: return null   // ścieżka: błąd powłoki wystarczy
        // argumenty do końca tego polecenia, pierwsze wystąpienie nazwy w miejscu polecenia
        val rest = Regex("(?:^|[;&|(]\\s*)" + Regex.escape(name) + "(?=[\\s;&|)]|$)([^;&|)]*)").find(line)?.groupValues?.get(1)?.trim().orEmpty()
        if (name in EDITORS) return if (rest.isEmpty()) "terminal_open_usage" to listOf() else "terminal_use" to listOf(name, "open " + (ARGUMENT.findAll(rest).lastOrNull()?.value ?: rest))
        bun(name, rest)?.let { return "terminal_use" to listOf(name, it) }
        return if (name in ABSENT) "terminal_absent" to listOf(name) else "terminal_unknown" to listOf(name)
    }

    val prompt: String get() = name(dir) + " $ "

    /** Wiersz ze znakiem zachęty i poleceniem [line]. */
    fun echo(line: String) { found.clear(); output.start("\u001B[32m$prompt\u001B[0m$line\n", dir) }

    /** Kolejność jak wpisywane, bez powtórzeń. */
    fun remember(line: String) { history.remove(line); history.add(line); if (history.size > MAX_HISTORY) history.removeAt(0) }

    /** Historia poleceń folderów roboczych w [folder]: plik na projekt, w pierwszym wierszu jego ścieżka. Zostaje [MAX_PROJECTS] ostatnio używanych. */
    class History(private val folder: File) {
        private fun file(home: File) = File(folder, Integer.toHexString(home.path.hashCode()))

        fun load(home: File): ArrayList<String> = try {
            file(home).readLines().let { if (it.firstOrNull() == home.path) ArrayList(it.drop(1).takeLast(MAX_HISTORY)) else ArrayList() }
        } catch (e: IOException) { ArrayList() }

        @Throws(IOException::class)
        fun save(home: File, lines: List<String>) {
            folder.mkdirs()
            file(home).replaceText((listOf(home.path) + lines).joinToString("\n"))
            folder.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(MAX_PROJECTS).forEach { it.delete() }
        }
    }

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
        private val starts = ArrayList<Pair<Int, File>>()
        private val code = StringBuilder()
        private var escape = 0   // 1 – po ESC, 2 – „[…”, 3 – „]…”
        private var back = false
        private var style = PLAIN
        private var from = 0
        @Volatile var version = 0; private set

        /** Tekst aplikacji od nowego wiersza, bez barwy zostawionej przez poprzedni program; [dir] – folder polecenia, które się tu zaczyna. */
        @Synchronized fun start(line: String, dir: File? = null) {
            escape = 0; back = false
            if (text.isNotEmpty() && !text.endsWith("\n")) text.append('\n')
            style(PLAIN)
            from = text.length
            if (dir != null) starts.add(from to dir)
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
            val kept = starts.indexOfLast { it.first <= n }
            starts.subList(0, maxOf(kept, 0)).clear()
            starts.replaceAll { maxOf(2, it.first - shift) to it.second }
        }

        @Synchronized fun clear() { text.setLength(0); runs.clear(); starts.clear(); style = PLAIN; from = 0; version++ }

        /** Tekst, początki jego barw i początki poleceń z ich folderami. */
        @Synchronized fun text(): Triple<String, List<Run>, List<Pair<Int, File>>> { if (text.length > max) cut(); return Triple(text.toString(), runs.toList(), starts.toList()) }

        /** Tylko wyjście ostatniego polecenia. */
        @Synchronized fun latest(): String = text.substring(minOf(from, text.length))
    }

    companion object {
        /** Nazwa folderu w znaku zachęty i na karcie; pamięć telefonu (`…/0`) pod swoim krótkim adresem. */
        fun name(dir: File) = if (dir.path == "/storage/emulated/0") "sdcard" else dir.name.ifEmpty { "/" }

        private val CD = Regex("cd(\\s.*)?")
        private val OPEN = Regex("open(\\s.*)?")
        private val WORD = Regex("(?:[^\\s\\\\'\"$`*?\\[{;&|<>()#]|\\\\.)*")
        private val PLACE = Regex("(.+?):(\\d{1,7})(?::(\\d{1,7}))?:?")
        /** Ścieżka ze spacjami tylko w śladzie stosu: `at f (/a b/c.ts:1:2)`, `at /a b/c.ts:1:2`. Część adresu strony nie pasuje, bo stoi przed nią dwukropek albo ukośnik. */
        private val LINK = Regex("(?:(?<=\\(|\\bat )(?:file://)?(/[^\\n():]++)|(?<=^|[\\s'\"`(\\[<>|,])(?:file://)?([^\\s:'\"`()<>|,]++))(?::(\\d{1,7})(?::(\\d{1,7}))?|\\((\\d{1,7}),(\\d{1,7})\\))")
        private val MISSING = Regex("([^\\s:]+): (?:inaccessible or )?not found")
        /** Jeden argument powłoki, także ze spacjami w cudzysłowie. */
        private val ARGUMENT = Regex("(?:\"[^\"]*\"|'[^']*'|\\\\.|\\S)+")
        private val EDITORS = setOf("vi", "vim", "nvim", "nano", "code", "edit")
        private val ABSENT = setOf("git", "python", "python3", "pip", "pip3", "apt", "pkg", "sudo", "ssh", "make", "gcc", "clang", "cargo", "go", "java", "docker", "php", "ruby", "deno")

        /** Wiersz i kolumna z tekstu liczone są od jednego. */
        private fun number(s: String?) = maxOf(0, (s?.toIntOrNull() ?: 1) - 1)

        /** Odpowiednik w Bunie polecenia [name] innego menedżera pakietów albo programu uruchamiającego skrypty. */
        private fun bun(name: String, args: String): String? {
            val verb = args.substringBefore(' ')
            val rest = args.substringAfter(' ', "").trim()
            fun line(vararg p: String) = p.filter { it.isNotEmpty() }.joinToString(" ")
            return when (name) {
                "npx", "pnpx" -> line("bunx", args)
                "node", "nodejs", "tsx", "ts-node" -> line("bun", args)
                "npm", "pnpm", "yarn" -> when (verb) {
                    "", "ci" -> if (name == "npm" && verb.isEmpty()) "bun" else "bun install"
                    "install", "i", "add" -> if (rest.isEmpty()) "bun install" else line("bun add", rest)
                    "uninstall", "remove", "rm", "un" -> line("bun remove", rest)
                    "update", "upgrade", "up" -> line("bun update", rest)
                    "exec", "dlx" -> line("bunx", rest)
                    "run", "init", "create", "link", "outdated", "why", "publish" -> line("bun", args)
                    "test", "start" -> line("bun run", args)
                    else -> if (name == "npm" || verb.startsWith("-")) "bun" else line("bun run", args)
                }
                else -> null
            }
        }

        /** Zamyka terminal, z kodem albo bez. */
        val EXIT = Regex("exit(\\s+\\d+)?\\s*;?")
        private const val MAX_HISTORY = 200
        private const val MAX_FOUND = 1000
        private const val MAX_PROJECTS = 30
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
