package com.code.ide.emmet

/**
 * Składnia pól bloków kodu i skrótów Emmet (`$1`, `${1:tekst}`, `$0`, `\$`, `<zmienna>`): jeden parser dla kolorowania
 * treści w edytorze snippetów i dla walidacji przed zapisem. Czysta logika, bez Androida. Gramatyka jak w
 * [CodeBlocks.render] – to, co tu jest polem, silnik rozwinie jako pole, a to, co tu jest błędem, rozwinie dosłownie.
 */
object BlockSyntax {
    enum class Kind {
        /** `\$` (w polu też `\}`) – dosłowny znak. */
        ESCAPE,
        /** `${n:` – początek pola z tekstem domyślnym; sam tekst to zwykły kod. */
        OPEN,
        /** `}` zamykający pole z tekstem. */
        CLOSE,
        /** `$n` albo `${n}` – pole bez tekstu (n ≥ 1). */
        FIELD,
        /** `$0` albo `${0}` – końcowy kursor. */
        FINAL,
        /** Zmienna ze skrótu: `<nazwa>` albo starsze `${nazwa}`. */
        VARIABLE,
        /** `${n:` bez zamykającego `}` – silnik wstawi to dosłownie. */
        UNCLOSED,
        /** `${` wewnątrz tekstu pola: pierwszy `}` zamknie pole zewnętrzne. */
        NESTED,
        /** Numer pola dłuższy niż [MAX_DIGITS] cyfr – dosłowny tekst. */
        BAD_INDEX,
    }

    /** Fragment treści [start, end); [index] dla pól, [name] dla zmiennych, [text] – tekst domyślny pola. */
    class Piece(val kind: Kind, val start: Int, val end: Int, val index: Int = -1, val name: String? = null, val text: String? = null)

    /** Problem do pokazania: [key] = klucz napisu `snip_<key>`, [arg] do formatowania, zakres do zaznaczenia (0,0 = brak). */
    class Issue(val key: String, val start: Int = 0, val end: Int = 0, val arg: String? = null)

    /** Najwięcej cyfr numeru pola (dłuższy numer silnik traktuje jak zwykły tekst). */
    const val MAX_DIGITS = 4

    /** Zmienna w treści: `<nazwa>` albo starsze `${nazwa}`. */
    internal val VAR = Regex("""\$\{([A-Za-z_][\w-]*)\}|<([A-Za-z_][\w-]*)>""")

    /** Numer pola z cyfr [from, to) albo null, gdy za długi. */
    @JvmStatic
    fun index(body: CharSequence, from: Int, to: Int): Int? =
        if (to - from in 1..MAX_DIGITS) body.subSequence(from, to).toString().toIntOrNull() else null

    /** Rozbiór treści na fragmenty; [vars] – zmienne zadeklarowane w skrócie (tylko takie są zmiennymi). */
    @JvmStatic
    fun scan(body: String, vars: Collection<String> = emptyList()): List<Piece> {
        val out = ArrayList<Piece>()
        val n = body.length
        var i = 0
        while (i < n) {
            val c = body[i]
            if (c == '\\' && i + 1 < n && body[i + 1] == '$') { out.add(Piece(Kind.ESCAPE, i, i + 2)); i += 2; continue }
            if (c == '$' && i + 1 < n && body[i + 1].isDigit()) {
                var j = i + 1
                while (j < n && body[j].isDigit()) j++
                val idx = index(body, i + 1, j)
                out.add(if (idx == null) Piece(Kind.BAD_INDEX, i, j) else Piece(if (idx == 0) Kind.FINAL else Kind.FIELD, i, j, idx))
                i = j; continue
            }
            if (c == '$' && i + 2 < n && body[i + 1] == '{' && body[i + 2].isDigit()) {
                var j = i + 2
                while (j < n && body[j].isDigit()) j++
                val idx = index(body, i + 2, j)
                if (idx == null) { out.add(Piece(Kind.BAD_INDEX, i, j)); i = j; continue }
                if (j < n && body[j] == '}') {
                    out.add(Piece(if (idx == 0) Kind.FINAL else Kind.FIELD, i, j + 1, idx)); i = j + 1; continue
                }
                if (j < n && body[j] == ':') {
                    var k = j + 1
                    val inner = ArrayList<Piece>()
                    val text = StringBuilder()
                    while (k < n && body[k] != '}') {
                        if (body[k] == '\\' && k + 1 < n && (body[k + 1] == '}' || body[k + 1] == '$')) {
                            inner.add(Piece(Kind.ESCAPE, k, k + 2)); text.append(body[k + 1]); k += 2; continue
                        }
                        if (body[k] == '$' && k + 1 < n && body[k + 1] == '{') inner.add(Piece(Kind.NESTED, k, k + 2))
                        text.append(body[k]); k++
                    }
                    if (k >= n) { out.add(Piece(Kind.UNCLOSED, i, n, idx)); i = n; continue }
                    out.add(Piece(Kind.OPEN, i, j + 1, idx, text = text.toString()))
                    out.addAll(inner)
                    out.add(Piece(Kind.CLOSE, k, k + 1, idx))
                    i = k + 1; continue
                }
            }
            if ((c == '<' || c == '$') && vars.isNotEmpty()) {
                val m = VAR.matchAt(body, i)
                val name = m?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
                if (m != null && name in vars) { out.add(Piece(Kind.VARIABLE, i, m.range.last + 1, name = name)); i = m.range.last + 1; continue }
            }
            i++
        }
        return out
    }

    /**
     * Kopia treści o tej samej długości, w której składnia pól nie przeszkadza kolorowaniu językiem: pola i zmienne
     * to identyfikator (`x…`), reszta składni pól – spacje; tekst domyślny pól i znaki nowej linii zostają.
     */
    @JvmStatic
    fun mask(body: String, pieces: List<Piece>): String {
        val chars = body.toCharArray()
        for (p in pieces) {
            val fill = when (p.kind) {
                Kind.FIELD, Kind.FINAL, Kind.VARIABLE, Kind.ESCAPE, Kind.BAD_INDEX -> 'x'
                Kind.OPEN, Kind.CLOSE, Kind.NESTED -> ' '
                Kind.UNCLOSED -> ' '
            }
            for (k in p.start until p.end) if (chars[k] != '\n') chars[k] = fill
        }
        return String(chars)
    }

    /**
     * Problemy treści przed zapisem. [kind] – [SnippetData.KIND_TEXT] albo [SnippetData.KIND_EMMET], [mode] – język
     * snippetu. Wszystkie są ostrzeżeniami: zapis wymaga potwierdzenia, ale nic nie blokuje (silnik radzi sobie z każdą treścią).
     */
    @JvmStatic
    fun lint(body: String, shortcut: String, kind: String, mode: String): List<Issue> {
        val out = ArrayList<Issue>()
        val key = shortcut.trim()
        val pattern = CodeBlocks.pattern(key)
        val names = pattern?.names ?: emptyList()
        val rest = CodeBlocks.DECLARED.replace(key, " ")   // to, co po usunięciu poprawnych zmiennych nadal wygląda jak zmienna
        if (Regex("<[A-Za-z_]").containsMatchIn(rest) || rest.contains("\${")) out.add(Issue("lint_key_var"))
        if (kind == SnippetData.KIND_EMMET && pattern != null && pattern.parts.size == 1) out.add(Issue("lint_key_only_var"))
        val pieces = scan(body, names)
        for (p in pieces) when (p.kind) {
            Kind.UNCLOSED -> out.add(Issue("lint_unclosed", p.start, p.end))
            Kind.NESTED -> out.add(Issue("lint_nested", p.start, p.end))
            Kind.BAD_INDEX -> out.add(Issue("lint_index", p.start, p.end))
            else -> {}
        }
        pieces.filter { it.kind == Kind.FINAL }.drop(1).firstOrNull()?.let { out.add(Issue("lint_many_final", it.start, it.end)) }
        val texts = HashMap<Int, String>()
        for (p in pieces) if (p.kind == Kind.OPEN) {
            val first = texts.getOrPut(p.index) { p.text ?: "" }
            if (first != p.text) out.add(Issue("lint_mirror_text", p.start, p.end, "\$" + p.index))
        }
        for (name in names) if (pieces.none { it.kind == Kind.VARIABLE && it.name == name }) out.add(Issue("lint_unused_var", 0, 0, name))
        if (kind != SnippetData.KIND_TEXT) {
            // zmienne (`${nazwa}` w starszym zapisie) są podstawiane przed Emmetem – nie są polami
            val bound = if (pattern != null) CodeBlocks.bind(body, names, names) else body
            if (SnippetData.hasFieldOutsideBraces(mode, bound)) out.add(Issue("warn_fields"))
            if (unbalanced(mask(body, pieces))) out.add(Issue("lint_brackets"))
        }
        return out
    }

    /** `{…}` i `[…]` skrótu Emmet: nadmiarowe lub niezamknięte (poza zmaskowanymi polami, `\` zabezpiecza następny znak). */
    private fun unbalanced(s: String): Boolean {
        var braces = 0
        var brackets = 0
        var i = 0
        while (i < s.length) {
            when (s[i]) {
                '\\' -> i++
                '{' -> braces++
                '}' -> if (--braces < 0) return true
                '[' -> brackets++
                ']' -> if (--brackets < 0) return true
            }
            i++
        }
        return braces != 0 || brackets != 0
    }

    /** Znaczniki wartości zmiennych w podglądzie rozwinięcia (same litery, więc silnik Emmet ich nie zmienia). */
    const val VAR_OPEN = "qzvx"
    const val VAR_CLOSE = "xzvq"

    /** Wynik [unmark]: tekst bez znaczników, zakresy wartości zmiennych i pól przesunięte do nowego tekstu. */
    class Unmarked(val text: String, val vars: List<IntArray>, val fields: List<IntArray>)

    /**
     * Usuwa znaczniki [VAR_OPEN]…[VAR_CLOSE] z [text], zwraca zakresy zawartości (wartości zmiennych). [fields] – zakresy
     * w starym tekście, przeliczane na nowy (granice wewnątrz znacznika przechodzą na jego brzeg).
     */
    @JvmStatic
    fun unmark(text: String, fields: List<IntArray>): Unmarked {
        val out = StringBuilder(); val vars = ArrayList<IntArray>()
        val cuts = ArrayList<IntArray>()   // (pozycja w starym, ile znaków usunięto przed nią łącznie po tym cięciu)
        var i = 0; var removed = 0
        val old = ArrayList<Int>(); val gone = ArrayList<Int>()
        while (i < text.length) {
            val o = if (text.startsWith(VAR_OPEN, i)) i else -1
            val c = if (o >= 0) text.indexOf(VAR_CLOSE, i + VAR_OPEN.length) else -1
            if (o >= 0 && c >= 0) {
                old.add(i); gone.add(removed)
                removed += VAR_OPEN.length
                old.add(i + VAR_OPEN.length); gone.add(removed)
                val start = out.length
                out.append(text, i + VAR_OPEN.length, c)
                if (out.length > start) vars.add(intArrayOf(start, out.length))
                old.add(c); gone.add(removed)
                removed += VAR_CLOSE.length
                i = c + VAR_CLOSE.length
                old.add(i); gone.add(removed)
            } else { out.append(text[i]); i++ }
        }
        fun map(pos: Int): Int {
            var cut = 0
            for (k in old.indices) { if (old[k] <= pos) cut = gone[k] else break }
            return (pos - cut).coerceIn(0, out.length)
        }
        return Unmarked(out.toString(), vars, fields.map { intArrayOf(map(it[0]), map(it[1])) })
    }
}
