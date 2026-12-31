package com.code.ide.emmet

import java.util.Locale
import com.code.ide.textops.Indents
import com.code.ide.textops.LineText

/**
 * Bloki kodu – własne rozwinięcia dosłownego tekstu (dowolny język), bez silnika Emmet.
 *
 * Składnia treści:
 *  - `$1`, `${1}`, `${1:tekst}` – pola (Tab przechodzi do następnego), `$0` / `${0}` – końcowy kursor;
 *  - `\$` – dosłowny znak „$”, w tekście pola `\}` – dosłowne „}”;
 *  - inne `$…` (np. `$var`, `${HOME}`) i odwrotne ukośniki zostają bez zmian;
 *  - tabulatory na początku linii zamieniane na wcięcie edytora; kolejne linie dostają wcięcie linii bazowej.
 * Powtórzony numer pola jest lustrem: dostaje tekst pierwszego wystąpienia i zmienia się razem z nim
 * (kursor odwiedza tylko pierwsze wystąpienie).
 *
 * Zmienne dynamiczne w skrócie: `log:<msg>` z treścią `console.log("<msg>")` (albo `${msg}`) – wpisane `log:start` daje
 * `console.log("start")`; podpowiedź dla `log:` wstawia zmienne jako pierwsze pola (`${1:msg}`).
 * Wartość zmiennej: litery, cyfry, `_`, `-`, `:`, `.` (najkrótsza pasująca – `<a>.<b>` dla `x.y.z` daje a=x, b=y.z).
 * Niepełny skrót (`module:foo` dla `module:<name>.<ts>`, `module:`) rozwija się, gdy wpisano cały stały początek
 * kończący się separatorem (np. `:`): wpisane zmienne dostają wartości, brakujące stają się pierwszymi polami.
 * W skrócie (nie w treści) zmienna może mieć dwa znaki: `<x.>` = wartość może zawierać kropki także w snippecie HTML
 * (`a:<x.>` ← `a:main.js`; pozostałe zmienne tego skrótu kropek wtedy nie biorą), `<x=main>` = tekst, gdy jej nie wpisano.
 * Gdy pasuje kilka skrótów, wygrywa ten z dłuższym stałym tekstem (`a:<x>.<y>` przed `a:<x>`). Te same zasady ma `pattern.ts`.
 * Niezadeklarowane `${nazwa}` w treści zostają bez zmian.
 */
object CodeBlocks {
    /** Wynik: zamiana [start, end) na [text]; pola względem start; [select] – zaznaczenie po wstawieniu. */
    class Expansion(val start: Int, val end: Int, val text: String, val fields: List<IntArray>, val select: IntArray,
                    val mirrors: List<List<IntArray>> = emptyList())

    /** [mirrors] – dla każdego pola z [fields] lista jego luster (pozycje w [text]). */
    class Rendered(val text: String, val fields: List<IntArray>, val select: IntArray, val mirrors: List<List<IntArray>>)

    private const val MAX_TOKEN = 64
    /** Dłuższe zaznaczenie nie jest skrótem ze zmiennymi. */
    private const val MAX_SELECTION = 256
    /** Kroki jednego dopasowania; wyczerpuje je tylko złośliwy skrót z powtórzonymi zmiennymi. */
    private const val MAX_STEPS = 20_000
    /** Zmienna w skrócie: jak w treści ([BlockSyntax.VAR]), a w `<…>` też znak „.” i wartość domyślna. */
    internal val DECLARED = Regex("""\$\{([A-Za-z_][\w-]*)\}|<([A-Za-z_][\w-]*)(\.?)(?:=([\w.:-]+))?>""")

    private fun name(m: MatchResult) = m.groupValues[1].ifEmpty { m.groupValues[2] }

    /** Nazwa do wyświetlenia: zmienne zawsze jako `<nazwa>`. */
    @JvmStatic
    fun label(key: String): String = DECLARED.replace(key) { "<" + name(it) + ">" }

    /**
     * Skrót ze zmiennymi: [head] – stały początek, [names] – zmienne w kolejności wystąpienia, [parts] – kolejne części
     * skrótu: tekst stały (String) albo numer zmiennej w [names] (Int). Dla każdej zmiennej [dots] – czy wartość może mieć
     * kropki, [defaults] – tekst, gdy jej nie wpisano (bez deklaracji: nazwa). [fixed] – długość stałego tekstu.
     */
    class Pattern(val key: String, val names: List<String>, val parts: List<Any>, val dots: List<Boolean>, val defaults: List<String>) {
        val head: String = parts[0] as? String ?: ""
        val fixed: Int = parts.sumOf { (it as? String)?.length ?: 0 }
        /** Powtórzona zmienna: wynik zależy też od jej wartości, więc nieudanych prób nie wolno pomijać. */
        val repeated: Boolean = parts.size - parts.count { it is String } > names.size
    }

    /** Dopasowany skrót: początek w tekście, klucz bloku, wartości zmiennych (null – niewpisana, staje się polem). */
    class Match(val start: Int, val key: String, val values: List<String?> = emptyList())

    /** Podpowiedź bloku: [key] do wyświetlenia, [values] – wartości zmiennych (null – pole) albo null (same pola). */
    class Candidate(val key: String, val values: List<String?>?)

    private fun valueChar(c: Char, dots: Boolean) = wordChar(c) || c == ':' || c == '-' || (dots && c == '.')

    /** Wartości zmiennych w [s] (najkrótsze pasujące) albo null; [open] – tekst może się urwać w dowolnym miejscu skrótu. */
    private fun walk(p: Pattern, s: String, open: Boolean): List<String?>? {
        if (!s.startsWith(p.head)) return null
        val values = arrayOfNulls<String>(p.names.size)
        val failed = java.util.BitSet()
        var steps = MAX_STEPS
        fun visit(k: Int, pos: Int): Boolean {
            if (pos == s.length) return open || k == p.parts.size
            if (k == p.parts.size) return false
            val part = p.parts[k]
            val fixed = part as? String ?: values[part as Int]
            if (fixed != null) return if (s.startsWith(fixed, pos)) visit(k + 1, pos + fixed.length) else open && fixed.startsWith(s.substring(pos))
            val i = part as Int
            val id = k * (s.length + 1) + pos
            if (!p.repeated && failed[id]) return false
            var end = pos
            while (end < s.length && valueChar(s[end], p.dots[i]) && --steps >= 0) {
                end++
                values[i] = s.substring(pos, end)
                if (visit(k + 1, end)) return true
            }
            values[i] = null
            failed.set(id)
            return false
        }
        return if (visit(0, 0)) values.toList() else null
    }

    /** Wartości zmiennych, gdy [s] to cały skrót [p], albo null. */
    @JvmStatic
    fun full(p: Pattern, s: String): List<String?>? = walk(p, s, false)

    /**
     * Niepełny skrót: [s] to początek tekstu pasującego do [p] (cały stały początek wpisany, kończy się separatorem).
     * Zwraca wartości zmiennych (null – jeszcze niewpisana) albo null.
     */
    @JvmStatic
    fun partial(p: Pattern, s: String): List<String?>? =
        if (p.head.isEmpty() || wordChar(p.head.last())) null else walk(p, s, true)

    private val patterns = java.util.WeakHashMap<String, Array<Pattern?>>()

    /** Skrót ze zmiennymi albo null, gdy ich nie ma. [dots] – nieoznaczone zmienne przyjmują kropki (bloki i CSS tak, HTML nie). */
    @JvmStatic
    @JvmOverloads
    fun pattern(key: String, dots: Boolean = true): Pattern? = synchronized(patterns) {
        patterns.getOrPut(key) { arrayOf(parse(key, false), parse(key, true)) }[if (dots) 1 else 0]
    }

    private fun parse(key: String, dots: Boolean): Pattern? {
        val names = ArrayList<String>()
        val parts = ArrayList<Any>()
        val marked = HashSet<Int>()
        val defaults = HashMap<Int, String>()
        var last = 0
        for (m in DECLARED.findAll(key)) {
            if (m.range.first > last) parts.add(key.substring(last, m.range.first))
            var at = names.indexOf(name(m))
            if (at < 0) { at = names.size; names.add(name(m)) }
            if (m.groupValues[3].isNotEmpty()) marked.add(at)
            if (m.groupValues[4].isNotEmpty()) defaults.putIfAbsent(at, m.groupValues[4])
            parts.add(at)
            last = m.range.last + 1
        }
        if (names.isEmpty()) return null
        if (last < key.length) parts.add(key.substring(last))
        return Pattern(key, names, parts, names.indices.map { if (marked.isEmpty()) dots else it in marked }, names.mapIndexed { i, n -> defaults[i] ?: n })
    }

    /** Skróty ze zmiennymi od najbardziej szczegółowego (najwięcej stałego tekstu). */
    private fun specific(keys: Set<String>) = keys.mapNotNull { pattern(it) }.sortedByDescending { it.fixed }

    /** Kolejność dla niepełnego skrótu: najdłuższy stały początek, potem najmniej zmiennych. */
    private val OPEN = compareBy<Pattern>({ -it.head.length }, { it.names.size })

    /**
     * Wartości zmiennych dla przykładu użycia [text] skrótu [p] (podgląd w edytorze snippetów) albo null, gdy nie pasuje.
     * [heads] – jak w Emmecie: po skrócie może stać dalszy ciąg od „.” albo „#” (klasa, id).
     */
    @JvmStatic
    fun example(p: Pattern, text: String, heads: Boolean): List<String?>? {
        var end = text.length
        while (end > 0) {
            val s = text.substring(0, end)
            (full(p, s) ?: partial(p, s))?.let { return it }
            if (!heads) return null
            end = maxOf(text.lastIndexOf('.', end - 1), text.lastIndexOf('#', end - 1))
        }
        return null
    }

    /** [bind] z wartościami domyślnymi zadeklarowanymi w skrócie [p]. */
    @JvmStatic
    fun bind(body: String, p: Pattern, values: List<String?>?): String = bind(body, p.names, values, p.defaults)

    /**
     * Wstawia wartości zmiennych do treści. Zmienna bez wartości (values == null albo null na jej miejscu) staje się
     * polem przed własnymi polami treści (te są przesunięte o liczbę takich zmiennych).
     */
    @JvmStatic
    fun bind(body: String, names: List<String>, values: List<String?>?, defaults: List<String> = names): String {
        if (names.isEmpty()) return body
        val field = IntArray(names.size)
        var missing = 0
        for (i in names.indices) if (values?.getOrNull(i) == null) field[i] = ++missing
        val src = if (missing == 0) body else Regex("""(?<!\\)\$(\{?)(\d+)""").replace(body) {
            val n = BlockSyntax.index(it.groupValues[2], 0, it.groupValues[2].length)
            if (n == null || n == 0) it.value else "\$" + it.groupValues[1] + (n + missing)
        }
        return BlockSyntax.VAR.replace(src) {
            val i = names.indexOf(name(it))
            when {
                i < 0 -> it.value
                field[i] == 0 -> values?.getOrNull(i) ?: it.value // wynik lambdy jest wstawiany dosłownie
                else -> "\${" + field[i] + ":" + defaults[i] + "}"
            }
        }
    }

    /** Języki, w których szukane są bloki dla składni dokumentu (od najbardziej szczegółowego). */
    @JvmStatic
    fun languages(syntax: String?): List<String> {
        val lower = (syntax ?: "").lowercase(Locale.ROOT)
        val group: List<String> = when (lower) {
            "tsx" -> listOf("jsx", "typescript", "javascript")
            "jsx" -> listOf("javascript")
            "typescript" -> listOf("javascript")   // bloki JS działają też w TS
            "xsl", "svg" -> listOf("xml")
            "php", "shtml", "rhtml", "jsp", "gsp", "asp", "vue", "svelte", "django", "smarty", "handlebars", "jinja", "twig", "liquid" -> listOf("html")
            "scss", "sass", "less" -> listOf("css")
            "cuda" -> listOf("c++")
            else -> emptyList()
        }
        return (listOfNotNull(lower.ifEmpty { null }) + group + SnippetData.ALL).distinct()
    }

    private fun wordChar(c: Char) = Character.isLetterOrDigit(c) || c == '_'

    /** Skrót przed kursorem (albo zaznaczony) pasujący do bloku; zwraca (początek, skrót). */
    @JvmStatic
    fun find(text: CharSequence, selStart: Int, selEnd: Int, keys: Set<String>): Pair<Int, String>? =
        match(text, selStart, selEnd, keys)?.let { it.start to it.key }

    /** Jak [find], ale rozpoznaje też skróty ze zmiennymi (`log:<msg>` ← `log:start`). */
    @JvmStatic
    fun match(text: CharSequence, selStart: Int, selEnd: Int, keys: Set<String>): Match? {
        if (keys.isEmpty()) return null
        val lo = minOf(selStart, selEnd)
        val hi = maxOf(selStart, selEnd)
        if (lo < 0 || hi > text.length) return null
        if (lo != hi) {
            val sel = text.subSequence(lo, hi).toString()
            if (sel in keys) return Match(lo, sel)
            if (sel.length > MAX_SELECTION) return null
            val dynamic = specific(keys)
            return dynamic.firstNotNullOfOrNull { p -> full(p, sel)?.let { Match(lo, p.key, it) } }
                ?: dynamic.sortedWith(OPEN).firstNotNullOfOrNull { p -> partial(p, sel)?.let { Match(lo, p.key, it) } }
        }
        var start = hi
        while (start > 0 && hi - start < MAX_TOKEN && !Character.isWhitespace(text[start - 1])) start--
        val token = text.subSequence(start, hi).toString()
        val dynamic = specific(keys)
        for (i in token.indices) { // najdłuższy pasujący sufiks na granicy słowa
            val key = token.substring(i)
            if (i > 0 && wordChar(token[i - 1]) && wordChar(key[0])) continue
            if (key in keys) return Match(start + i, key)
            for (p in dynamic) full(p, key)?.let { return Match(start + i, p.key, it) }
        }
        val open = dynamic.sortedWith(OPEN)
        for (i in token.indices) { // niepełny skrót: brakujące zmienne jako pola
            if (i > 0 && wordChar(token[i - 1]) && wordChar(token[i])) continue
            val key = token.substring(i)
            for (p in open) partial(p, key)?.let { return Match(start + i, p.key, it) }
        }
        return null
    }

    /**
     * Podpowiedzi bloków dla tekstu przed kursorem: najdłuższy fragment (od granicy słowa), który jest początkiem
     * jakiegoś skrótu. Zwraca (początek fragmentu, kandydaci) albo null.
     */
    @JvmStatic
    fun suggest(text: CharSequence, cursor: Int, keys: Set<String>): Pair<Int, List<Candidate>>? {
        if (keys.isEmpty() || cursor <= 0 || cursor > text.length) return null
        var start = cursor
        while (start > 0 && cursor - start < MAX_TOKEN && !Character.isWhitespace(text[start - 1])) start--
        val token = text.subSequence(start, cursor).toString()
        val plain = keys.filter { pattern(it) == null }
        val dynamic = keys.mapNotNull { pattern(it) }.sortedBy { it.key }
        for (i in token.indices) {
            val s = token.substring(i)
            if (i > 0 && (wordChar(token[i - 1]) || token[i - 1] == '.') && wordChar(s[0])) continue   // po kropce stoi składnik obiektu, nie skrót
            val out = ArrayList<Candidate>()
            val complete = ArrayList<Pair<Pattern, Candidate>>()
            plain.filter { it.startsWith(s) }.sortedWith(compareBy({ it.length }, { it })).forEach { out.add(Candidate(it, emptyList())) }
            for (p in dynamic) {
                val all = full(p, s)
                if (all != null) { complete.add(p to Candidate(p.key, all)); continue }
                val part = partial(p, s)
                if (part != null) out.add(Candidate(p.key, part))
                else if (p.head.startsWith(s) || (s.startsWith(p.head) && (p.head.isEmpty() || wordChar(p.head.last()))))
                    out.add(Candidate(p.key, null))
            }
            out.addAll(0, complete.sortedByDescending { it.first.fixed }.map { it.second })
            if (out.isNotEmpty()) return start + i to out
        }
        return null
    }

    /** Słowo przed kursorem (do podpowiedzi): litery, cyfry, _ i znaki interpunkcji bez spacji. */
    @JvmStatic
    fun prefix(text: CharSequence, cursor: Int): String {
        // „:” należy do skrótu (np. `link:css`, `nazwa:sub`) – inaczej po dwukropku podpowiedź gubi skrót
        var start = cursor
        while (start > 0 && cursor - start < MAX_TOKEN && !Character.isWhitespace(text[start - 1])) start--
        val token = text.subSequence(start, cursor).toString()
        var i = token.length
        while (i > 0 && (wordChar(token[i - 1]) || token[i - 1] in "-.!@#:")) i--
        return token.substring(i)
    }

    /** Treść bloku zapisana ze spacjami → tabulatory, które [render] zamienia na wcięcie z ustawień. */
    @JvmStatic
    fun tabs(body: String, syntax: String?, indentUnit: String): String =
        if (Indents.converts(syntax, indentUnit)) Indents.convert(body, "\t", true) else body

    @JvmStatic
    fun render(body: String, baseIndent: String, indentUnit: String): Rendered {
        val out = StringBuilder()
        val fields = LinkedHashMap<Int, IntArray>()
        val mirrors = HashMap<Int, MutableList<IntArray>>()
        // pole o numerze [index] z domyślnym tekstem; powtórzenie = lustro z tekstem pierwszego wystąpienia
        fun emit(index: Int, text: CharSequence) {
            val first = fields[index]
            val begin = out.length
            if (first == null) { out.append(text); fields[index] = intArrayOf(begin, out.length); return }
            if (index == 0) return
            out.append(out.substring(first[0], first[1]))
            mirrors.getOrPut(index) { ArrayList() }.add(intArrayOf(begin, out.length))
        }
        var lineStart = true
        var i = 0
        while (i < body.length) {
            val c = body[i]
            if (lineStart && c == '\t') { out.append(indentUnit); i++; continue }
            lineStart = false
            when {
                c == '\\' && i + 1 < body.length && body[i + 1] == '$' -> { out.append('$'); i += 2 }
                c == '\n' -> { out.append('\n').append(baseIndent); lineStart = true; i++ }
                c == '$' && i + 1 < body.length && body[i + 1].isDigit() -> {
                    var j = i + 1
                    while (j < body.length && body[j].isDigit()) j++
                    val index = BlockSyntax.index(body, i + 1, j)
                    if (index == null) { out.append(body, i, j) } else emit(index, "")   // za długi numer – dosłownie
                    i = j
                }
                c == '$' && i + 2 < body.length && body[i + 1] == '{' && body[i + 2].isDigit() -> {
                    var j = i + 2
                    while (j < body.length && body[j].isDigit()) j++
                    val index = BlockSyntax.index(body, i + 2, j)
                    if (index == null) {
                        out.append(body, i, j); i = j
                    } else if (j < body.length && body[j] == '}') {
                        emit(index, ""); i = j + 1
                    } else if (j < body.length && body[j] == ':') {
                        var k = j + 1
                        val text = StringBuilder()
                        while (k < body.length && body[k] != '}') {
                            if (body[k] == '\\' && k + 1 < body.length && (body[k + 1] == '}' || body[k + 1] == '$')) { text.append(body[k + 1]); k += 2; continue }
                            if (body[k] == '\n') {
                                text.append('\n').append(baseIndent); k++
                                while (k < body.length && body[k] == '\t') { text.append(indentUnit); k++ }
                                continue
                            }
                            text.append(body[k]); k++
                        }
                        if (k >= body.length) { out.append(body, i, body.length); i = body.length } // brak „}” – dosłownie
                        else { emit(index, text); i = k + 1 }
                    } else {
                        out.append(c); i++
                    }
                }
                else -> { out.append(c); i++ }
            }
        }
        val keys = fields.keys.filter { it != 0 }.sorted()
        val ordered = keys.map { fields.getValue(it) }.toMutableList()
        val mirrorList = keys.map { mirrors[it].orEmpty() }.toMutableList()
        val final = fields[0]
        if (ordered.isNotEmpty()) { ordered.add(final ?: intArrayOf(out.length, out.length)); mirrorList.add(emptyList()) }
        val select = ordered.firstOrNull()?.clone() ?: final?.clone() ?: intArrayOf(out.length, out.length)
        return Rendered(out.toString(), ordered, select, mirrorList)
    }

    /** Pełne rozwinięcie w tekście: wyszukanie skrótu i wyrenderowanie treści. */
    @JvmStatic
    fun expand(text: CharSequence, selStart: Int, selEnd: Int, blocks: Map<String, SnippetData.Entry>, indentUnit: String,
        syntax: String? = null): Expansion? {
        val m = match(text, selStart, selEnd, blocks.keys) ?: return null
        val start = m.start
        val entry = blocks[m.key] ?: return null
        val body = pattern(m.key)?.let { bind(entry.body, it, m.values) } ?: entry.body
        val unit = Indents.unitFor(syntax, indentUnit)
        val r = render(tabs(body, syntax, unit), LineText.indentPrefix(text, start), unit)
        val end = maxOf(selStart, selEnd)
        return Expansion(start, end, r.text, r.fields, r.select, r.mirrors)
    }
}
