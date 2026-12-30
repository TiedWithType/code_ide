package com.code.ide.tools

/**
 * AC-TYPES: pola i metody wyrażenia przed kropką. Bun nie ma trybu uzupełniania, więc wyrażenie trafia do funkcji [PROBE] z błędnym argumentem,
 * a opis błędu wymienia wszystkie nazwy typu – w tym miejscu kodu, więc z zawężeniami, importami, paczkami i tsconfig.json projektu. Bez Androida (testy hosta).
 */
internal object Members {
    /** Miejsce kropki: wyrażenie [start]..[dot], pisana nazwa kończy się w [end]; [closing] domyka to, co otwarte przed kropką. */
    class Spot(val start: Int, val dot: Int, val end: Int, val closing: String)

    /** Nazwa pola albo metody. */
    class Name(val name: String, val method: Boolean)

    /** [partial]: typ nie podał wszystkiego (`this` bez prywatnych pól, parametr generyczny). */
    class Found(val names: List<Name>, val partial: Boolean)

    private const val ARGUMENT = "{all:0,names:0})"
    const val PROBE = "__codeIde"
    /** Deklaracja sondy; `names` dodaje „()” do metod, `all` działa też dla `this` i parametrów generycznych. */
    const val TYPES = "type __CodeIdeKey<T, K> = K extends keyof T & string ? `\${K}\${NonNullable<T[K]> extends (...a: never[]) => unknown ? \"()\" : \"\"}` : never;\n" +
        "declare function $PROBE<T>(value: T, at: { all: keyof NonNullable<T>, names: __CodeIdeKey<NonNullable<T>, keyof NonNullable<T>> }): any;\n"

    fun nameChar(c: Char) = Character.isLetterOrDigit(c) || c == '_' || c == '$'

    /** Początek nazwy pisanej po kropce przed [cursor]; -1, gdy to nie jest dostęp do pola. */
    fun nameStart(text: CharSequence, cursor: Int): Int {
        if (cursor < text.length && nameChar(text[cursor])) return -1
        var i = cursor
        while (i > 0 && cursor - i < 64 && nameChar(text[i - 1])) i--
        if (i < 2 || text[i - 1] != '.' || text[i - 2] == '.' || i < cursor && text[i].isDigit()) return -1
        return i
    }

    /** Słowa, po których zaczyna się nowe wyrażenie. */
    private val OPERATORS = setOf("return", "typeof", "await", "in", "of", "instanceof", "void", "delete", "case", "else", "do", "yield", "throw", "extends", "as", "satisfies",
        "keyof", "default", "const", "let", "var", "if", "for", "while", "switch", "with", "catch", "function", "class", "import", "export", "static", "async", "try", "finally")
    private val NO_VALUE = setOf("super", "import")

    /** Poziom nawiasów: [chain] – początek ostatniego wyrażenia; [open] – znak otwierający albo '$' dla `${`. */
    private class Level(val open: Char, val block: Boolean, val attempt: Boolean = false) {
        var chain = -1
        var created = -1        // `new` czekające na nawias: bez niego kropka dotyczy samej klasy
        var word = ""           // ostatnie słowo, gdy nic po nim nie było
    }

    private const val NONE = 0; private const val OPERATOR = 1; private const val OPERAND = 2; private const val DOT = 3; private const val NEW = 4

    /** Jedno przejście od początku pliku do [cursor]; null w komentarzu, napisie albo gdy przed kropką nie ma wartości. */
    fun spot(text: String, cursor: Int): Spot? {
        val name = nameStart(text, cursor)
        if (name < 0) return null
        val end = if (text[name - 2] == '?') name - 2 else name - 1
        val stack = ArrayList<Level>().apply { add(Level(' ', true)) }
        var before = OPERATOR; var last = ';'; var i = 0
        fun start(at: Int) { val l = stack.last(); if (before != DOT && before != NEW) { l.chain = at; l.created = -1 }; before = OPERAND }
        /** Treść szablonu od [from]; zwraca miejsce za nim albo za `${`. */
        fun template(from: Int): Int {
            var j = from
            while (j < end) when {
                text[j] == '\\' -> j += 2
                text[j] == '`' -> { before = OPERAND; return j + 1 }
                text.startsWith("\${", j) -> { stack.add(Level('$', false)); before = OPERATOR; last = '('; return j + 2 }
                else -> j++
            }
            return Int.MAX_VALUE
        }
        while (i < end) {
            val c = text[i]; val l = stack.last()
            if (c.isWhitespace()) { i++; continue }
            if (text.startsWith("//", i)) { i = text.indexOf('\n', i).let { if (it < 0) Int.MAX_VALUE else it }; continue }
            if (text.startsWith("/*", i)) { i = text.indexOf("*/", i + 2).let { if (it < 0) Int.MAX_VALUE else it + 2 }; continue }
            val word = l.word; l.word = ""
            when {
                c.isDigit() -> {
                    val from = i
                    start(i); while (i < end && (nameChar(text[i]) || text[i] == '.' && text.getOrNull(i + 1)?.isDigit() == true)) i++
                    if (i == end && (from until i).all { text[it].isDigit() }) return null   // `1.` to liczba
                }
                nameChar(c) || c == '#' -> {
                    var j = i + 1
                    while (j < end && nameChar(text[j])) j++
                    val w = text.substring(i, j)
                    if (before == DOT) before = OPERAND
                    else if (w == "new") { l.chain = i; l.created = j; before = NEW }
                    else if (w in OPERATORS) { if (w in NO_VALUE) l.chain = -1; before = OPERATOR }
                    else { start(i); if (w in NO_VALUE) l.chain = -1 }
                    l.word = w; i = j
                }
                c == '"' || c == '\'' -> {
                    var j = i + 1
                    while (j < text.length && text[j] != c && text[j] != '\n') j += if (text[j] == '\\') 2 else 1
                    start(i); i = if (text.getOrNull(j) == c) j + 1 else if (j >= end) Int.MAX_VALUE else j   // bez końca, np. apostrof w tekście JSX: do końca linii
                }
                c == '`' -> { if (before != OPERAND) start(i); i = template(i + 1) }
                c == '(' || c == '[' -> {
                    if (before != OPERAND) start(i) else if (word in OPERATORS) l.chain = -1
                    if (c == '(') l.created = -1
                    stack.add(Level(c, false)); before = OPERATOR; i++
                }
                c == '{' -> {
                    val block = last in ")>;{}" || word.isNotEmpty() && word !in setOf("return", "default", "typeof", "await", "yield", "throw", "in", "of", "as")
                    if (!block) start(i)
                    stack.add(Level(c, block, word == "try")); before = OPERATOR; i++
                }
                c == ')' || c == ']' || c == '}' -> {
                    val at = if (stack.size > 1) stack.removeAt(stack.size - 1) else null
                    before = if (c == '}' && at?.block != false) OPERATOR else OPERAND
                    i = if (at?.open == '$') template(i + 1) else i + 1
                }
                c == '?' && text.getOrNull(i + 1) == '.' && text.getOrNull(i + 2)?.isDigit() != true -> { before = DOT; i += 2; if (i < end && text[i] in "([") before = OPERAND }
                c == '.' && !text.startsWith("..", i) -> { before = DOT; i++ }
                c == '!' && before == OPERAND && text.getOrNull(i + 1) != '=' -> i++
                c == '<' && before == OPERAND && generics(text, i, end) > 0 -> i = generics(text, i, end)
                c == '/' && before != OPERAND -> {
                    var j = i + 1; var set = false
                    while (j < end && text[j] != '\n' && (set || text[j] != '/')) { if (text[j] == '[') set = true else if (text[j] == ']') set = false; j += if (text[j] == '\\') 2 else 1 }
                    if (j >= end) return null
                    if (text[j] == '/') { start(i); i = j + 1; while (i < end && text[i].isLetter()) i++ } else i++   // bez końca w linii: np. `</b>` w JSX
                }
                (c == '+' || c == '-') && text.getOrNull(i + 1) == c -> i += 2
                else -> { before = OPERATOR; i += if (text.startsWith("...", i)) 3 else 1 }
            }
            last = c
        }
        val l = stack.last()
        if (i != end || before != OPERAND || l.chain < 0) return null
        val from = if (l.created >= 0) (l.created until end).first { !text[it].isWhitespace() } else l.chain
        val closing = StringBuilder()
        for (n in stack.indices.reversed()) {
            val at = stack[n]
            when (at.open) {
                '(' -> closing.append(')')
                '[' -> closing.append(']')
                '$' -> closing.append("}`")
                '{' -> closing.append(if (at.block) ";}" else "}").append(if (at.attempt) "catch{}" else "")
            }
        }
        return Spot(from, end, cursor, closing.append(";").toString())
    }

    /** Miejsce za `<…>` przed wywołaniem, np. `useState<number>(0)`; -1, gdy to porównanie. */
    private fun generics(text: String, from: Int, end: Int): Int {
        var depth = 0
        for (i in from until minOf(end, from + 300)) when (text[i]) {
            '<' -> depth++
            '>' -> if (--depth == 0) return if (i + 1 < end && text[i + 1] in "(`") i + 1 else -1
            '(', ')', ';' -> return -1
        }
        return -1
    }

    private val NEXT = Regex("\\n(?=(?:export|import|function|async|class|abstract|interface|type|enum|declare|const|let|var)\\b)")

    /**
     * Treści z sondą, od najlepszej: cały plik; niedokończona instrukcja domknięta, a dalej następne deklaracje; tylko tekst do kropki.
     * Bun nie sprawdza typów, gdy w pliku jest błąd składni – a w trakcie pisania jest prawie zawsze.
     */
    fun probes(text: String, s: Spot): List<String> {
        val head = text.substring(0, s.start) + PROBE + "(" + text.substring(s.start, s.dot) + "," + ARGUMENT
        val next = NEXT.find(text, s.end)
        return listOfNotNull(head + text.substring(s.end), next?.let { head + s.closing + text.substring(it.range.first) }, head + s.closing).distinct()
    }

    private val ERROR = Regex("\\((\\d+),(\\d+)\\): error TS2322: .* is not assignable to type '(.*)'\\.$")
    private val NAME = Regex("\"([^\"\\\\]+)\"")

    /** Nazwy z błędów sondy w [probe]; [file] – nazwa sprawdzanego pliku. Kod wołany dla kilku typów naraz daje nazwy ze wszystkich. */
    fun parse(output: String, file: String, probe: String, s: Spot): Found {
        val from = s.start; val to = from + PROBE.length + 1 + (s.dot - s.start) + 1 + ARGUMENT.length
        val rows = output.lines()
        val sure = LinkedHashMap<String, Boolean>(); val rest = LinkedHashMap<String, Boolean>()
        for ((i, row) in rows.withIndex()) {
            if (!row.startsWith("$file(")) continue
            val m = ERROR.find(row, file.length)?.takeIf { it.range.first == file.length } ?: continue
            if (BunTool.offset(probe, m.groupValues[1].toInt(), m.groupValues[2].toInt() - 1) !in from until to) continue
            fun add(types: String, all: MutableMap<String, Boolean>) {
                for (n in NAME.findAll(types)) { val name = n.groupValues[1].removeSuffix("()"); if (valid(name)) all[name] = n.groupValues[1] != name || all[name] == true }
            }
            add(m.groupValues[3], sure)
            // `this` i parametry generyczne: nazwy dopiero w szczegółach
            for (d in rows.subList(i + 1, rows.size).takeWhile { it.startsWith("  ") }) add(d.substringAfter("assignable to type '", ""), rest)
        }
        val names = sure + rest.filterKeys { it !in sure }
        return Found(names.map { Name(it.key, it.value) }.sortedWith(compareBy({ it.name.startsWith("_") }, { it.name.lowercase() }, { it.name })), sure.isEmpty() || rest.isNotEmpty() || text(probe, s) == "this")
    }

    private fun text(probe: String, s: Spot) = (s.start + PROBE.length + 1).let { probe.substring(it, it + s.dot - s.start) }
    private fun valid(name: String) = !name[0].isDigit() && name.all(::nameChar) && name != PROBE

    /** Do [max] nazw dla [typed]: najpierw zaczynające się od niego (zgodna wielkość liter przed inną), od 2 znaków także zawierające. */
    fun filter(names: List<Name>, typed: String, max: Int): List<Name> = names.mapNotNull { n ->
        val rank = when {
            n.name.startsWith(typed) -> 0
            n.name.startsWith(typed, ignoreCase = true) -> 1
            typed.length > 1 && n.name.contains(typed, ignoreCase = true) -> 2
            else -> return@mapNotNull null
        }
        rank to n
    }.sortedBy { it.first }.map { it.second }.take(max)
}
