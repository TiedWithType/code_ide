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
 * Niezadeklarowane `${nazwa}` w treści zostają bez zmian.
 */
object CodeBlocks {
    /** Wynik: zamiana [start, end) na [text]; pola względem start; [select] – zaznaczenie po wstawieniu. */
    class Expansion(val start: Int, val end: Int, val text: String, val fields: List<IntArray>, val select: IntArray,
                    val mirrors: List<List<IntArray>> = emptyList())

    /** [mirrors] – dla każdego pola z [fields] lista jego luster (pozycje w [text]). */
    class Rendered(val text: String, val fields: List<IntArray>, val select: IntArray, val mirrors: List<List<IntArray>>)

    private const val MAX_TOKEN = 64
    /** Zmienna w skrócie i treści: `<nazwa>` albo starsze `${nazwa}`. */
    private val VAR = Regex("""\$\{([A-Za-z_][\w-]*)\}|<([A-Za-z_][\w-]*)>""")

    private fun name(m: MatchResult) = m.groupValues[1].ifEmpty { m.groupValues[2] }

    /** Nazwa do wyświetlenia: zmienne zawsze jako `<nazwa>`. */
    @JvmStatic
    fun label(key: String): String = VAR.replace(key) { "<" + name(it) + ">" }

    /**
     * Skrót ze zmiennymi: [head] – stały początek, [names] – zmienne w kolejności wystąpienia,
     * [parts] – kolejne części skrótu: tekst stały (String) albo numer zmiennej w [names] (Int).
     */
    class Pattern(val key: String, val names: List<String>, val head: String, val regex: Regex, val parts: List<Any>)

    /** Dopasowany skrót: początek w tekście, klucz bloku, wartości zmiennych (null – niewpisana, staje się polem). */
    class Match(val start: Int, val key: String, val values: List<String?> = emptyList())

    /** Podpowiedź bloku: [key] do wyświetlenia, [values] – wartości zmiennych (null – pole) albo null (same pola). */
    class Candidate(val key: String, val values: List<String?>?)

    private fun valueChar(c: Char) = wordChar(c) || c == ':' || c == '-' || c == '.'

    /**
     * Niepełny skrót: [s] to początek tekstu pasującego do [p] (cały stały początek wpisany, kończy się separatorem).
     * Zwraca wartości zmiennych (null – jeszcze niewpisana) albo null.
     */
    @JvmStatic
    fun partial(p: Pattern, s: String): List<String?>? {
        if (p.head.isEmpty() || wordChar(p.head.last()) || !s.startsWith(p.head)) return null
        val values = arrayOfNulls<String>(p.names.size)
        fun walk(k: Int, pos: Int): Boolean {
            if (pos == s.length) return true
            if (k == p.parts.size) return false
            val part = p.parts[k]
            if (part is String) {
                if (s.startsWith(part, pos)) return walk(k + 1, pos + part.length)
                return part.startsWith(s.substring(pos))
            }
            val i = part as Int
            values[i]?.let { v ->
                if (s.startsWith(v, pos)) return walk(k + 1, pos + v.length)
                return v.startsWith(s.substring(pos))
            }
            var end = pos
            while (end < s.length && valueChar(s[end])) {
                end++
                values[i] = s.substring(pos, end)
                if (walk(k + 1, end)) return true
            }
            values[i] = null
            return false
        }
        return if (walk(0, 0)) values.toList() else null
    }

    private val patterns = java.util.WeakHashMap<String, Pattern?>()

    @JvmStatic
    fun pattern(key: String): Pattern? = synchronized(patterns) {
        if (patterns.containsKey(key)) return patterns[key]
        val names = ArrayList<String>()
        val parts = ArrayList<Any>()
        val src = StringBuilder("^")
        var last = 0
        for (m in VAR.findAll(key)) {
            if (m.range.first > last) { src.append(Regex.escape(key.substring(last, m.range.first))); parts.add(key.substring(last, m.range.first)) }
            val at = names.indexOf(name(m))
            if (at >= 0) { src.append("\\").append(at + 1); parts.add(at) }
            else { parts.add(names.size); names.add(name(m)); src.append("([\\w:.-]+?)") }
            last = m.range.last + 1
        }
        val p = if (names.isEmpty()) null else {
            if (last < key.length) { src.append(Regex.escape(key.substring(last))); parts.add(key.substring(last)) }
            Pattern(key, names, key.substring(0, VAR.find(key)?.range?.first ?: 0), Regex(src.append('$').toString()), parts)
        }
        patterns[key] = p
        p
    }

    /**
     * Wstawia wartości zmiennych do treści. Zmienna bez wartości (values == null albo null na jej miejscu) staje się
     * polem przed własnymi polami treści (te są przesunięte o liczbę takich zmiennych).
     */
    @JvmStatic
    fun bind(body: String, names: List<String>, values: List<String?>?): String {
        if (names.isEmpty()) return body
        val field = IntArray(names.size)
        var missing = 0
        for (i in names.indices) if (values?.getOrNull(i) == null) field[i] = ++missing
        val src = if (missing == 0) body else Regex("""(?<!\\)\$(\{?)(\d+)""").replace(body) {
            val n = BlockSyntax.index(it.groupValues[2], 0, it.groupValues[2].length)
            if (n == null || n == 0) it.value else "\$" + it.groupValues[1] + (n + missing)
        }
        return VAR.replace(src) {
            val i = names.indexOf(name(it))
            when {
                i < 0 -> it.value
                field[i] == 0 -> values?.getOrNull(i) ?: it.value // wynik lambdy jest wstawiany dosłownie
                else -> "\${" + field[i] + ":" + names[i] + "}"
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
        val dynamic = keys.mapNotNull { pattern(it) }
        val lo = minOf(selStart, selEnd)
        val hi = maxOf(selStart, selEnd)
        if (lo < 0 || hi > text.length) return null
        if (lo != hi) {
            val sel = text.subSequence(lo, hi).toString()
            if (sel in keys) return Match(lo, sel)
            return dynamic.firstNotNullOfOrNull { p -> p.regex.matchEntire(sel)?.let { Match(lo, p.key, it.groupValues.drop(1)) } }
                ?: dynamic.firstNotNullOfOrNull { p -> partial(p, sel)?.let { Match(lo, p.key, it) } }
        }
        var start = hi
        while (start > 0 && hi - start < MAX_TOKEN && !Character.isWhitespace(text[start - 1])) start--
        val token = text.subSequence(start, hi).toString()
        for (i in token.indices) { // najdłuższy pasujący sufiks na granicy słowa
            val key = token.substring(i)
            if (i > 0 && wordChar(token[i - 1]) && wordChar(key[0])) continue
            if (key in keys) return Match(start + i, key)
            for (p in dynamic) p.regex.matchEntire(key)?.let { return Match(start + i, p.key, it.groupValues.drop(1)) }
        }
        for (i in token.indices) { // niepełny skrót: brakujące zmienne jako pola
            if (i > 0 && wordChar(token[i - 1]) && wordChar(token[i])) continue
            val key = token.substring(i)
            for (p in dynamic.sortedByDescending { it.head.length }) partial(p, key)?.let { return Match(start + i, p.key, it) }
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
        val dynamic = keys.mapNotNull { pattern(it) }
        for (i in token.indices) {
            val s = token.substring(i)
            if (i > 0 && wordChar(token[i - 1]) && wordChar(s[0])) continue
            val out = ArrayList<Candidate>()
            plain.filter { it.startsWith(s) }.sortedWith(compareBy({ it.length }, { it })).forEach { out.add(Candidate(it, emptyList())) }
            for (p in dynamic.sortedBy { it.key }) {
                val m = p.regex.matchEntire(s)
                if (m != null) { out.add(0, Candidate(p.key, m.groupValues.drop(1))); continue }
                val part = partial(p, s)
                if (part != null) out.add(Candidate(p.key, part))
                else if (p.head.startsWith(s) || (s.startsWith(p.head) && (p.head.isEmpty() || wordChar(p.head.last()))))
                    out.add(Candidate(p.key, null))
            }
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
        val body = pattern(m.key)?.let { bind(entry.body, it.names, m.values) } ?: entry.body
        val unit = Indents.unitFor(syntax, indentUnit)
        val r = render(tabs(body, syntax, unit), LineText.indentPrefix(text, start), unit)
        val end = maxOf(selStart, selEnd)
        return Expansion(start, end, r.text, r.fields, r.select, r.mirrors)
    }
}
