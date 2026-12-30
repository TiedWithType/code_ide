package com.code.ide.editor

import com.code.ide.syntax.KeywordMap
import com.code.ide.syntax.ParserRuleSet
import com.code.ide.syntax.Segment
import com.code.ide.syntax.Token
import com.code.ide.syntax.TokenHandler
import com.code.ide.syntax.TokenMarker
import com.code.ide.textops.LongLines

/**
 * Podpowiedzi słów (AC-WORDS) i słów kluczowych składni (AC-KEYWORDS): wyszukiwanie i kolejność. Bez Androida (testy hosta).
 * To nie jest analiza kodu: słowo to ciąg liter, cyfr i „_”, w składniach typu CSS także „-” ([dash]).
 */
object Words {
    const val MIN_PREFIX = 2
    const val MAX = 8
    private const val MIN_WORD = 3
    private const val MAX_WORD = 64
    /** Ile miejsc mają słowa z bieżącego pliku i słowa kluczowe, zanim dojdą pozostałe. */
    private const val NEAR = 5
    private const val KEYWORDS = 3

    /** Podpowiedź; [start] – początek zamienianego tekstu (słowo kluczowe może zaczynać się od znaku, np. „@media”). */
    class Item(val word: String, val start: Int, val keyword: Boolean)

    /** Wynik; [complete] = wpisane słowo jest już całe (słowo kluczowe albo słowo z pliku), więc spacja go nie zamienia. */
    class Found(val items: List<Item>, val complete: Boolean)

    /**
     * Czy pasek zamknięty przy [end] dla słowa od [start] ma nadal milczeć: dopisane są tylko litery tego słowa.
     * Po „.” albo innym znaku i po skasowaniu słowa zaczyna się nowe, więc podpowiedzi wracają.
     */
    fun quiet(text: CharSequence, start: Int, end: Int, cursor: Int) = cursor > start && (end until cursor).all { wordChar(text[it], true) }

    /** Ile nazw i słów stoi przed snippetami w kodzie. */
    private const val FIRST = 3

    /**
     * Jeden pasek podpowiedzi: wpisany w całości skrót ([exact]) zawsze pierwszy; w kodzie [FIRST] nazw i słów, snippety, reszta słów;
     * w znacznikach i stylach ([markup]) snippety i Emmet przed słowami.
     */
    fun <T> merge(snippets: List<T>, words: List<T>, markup: Boolean, exact: (T) -> Boolean): List<T> {
        val (own, rest) = snippets.partition(exact)
        return if (markup) own + rest + words else own + words.take(FIRST) + rest + words.drop(FIRST)
    }

    fun wordChar(c: Char, dash: Boolean) = Character.isLetterOrDigit(c) || c == '_' || dash && c == '-'

    /** Początek słowa przed [cursor]; -1, gdy kursor stoi w środku słowa, a przed nim liczba albo zbyt długi ciąg. */
    fun start(text: CharSequence, cursor: Int, dash: Boolean): Int {
        if (cursor < text.length && wordChar(text[cursor], dash)) return -1
        var i = cursor
        while (i > 0 && cursor - i <= MAX_WORD && wordChar(text[i - 1], dash)) i--
        return if (cursor - i > MAX_WORD || i < cursor && !head(text[i])) -1 else i
    }

    private fun head(c: Char) = Character.isLetter(c) || c == '_'

    private inline fun scan(text: CharSequence, dash: Boolean, word: (Int, Int) -> Unit) {
        val n = text.length
        var i = 0
        while (i < n) {
            if (!wordChar(text[i], dash)) { i++; continue }
            val from = i
            while (i < n && wordChar(text[i], dash)) i++
            if (i - from in MIN_WORD..MAX_WORD && head(text[from])) word(from, i)
        }
    }

    /** Różne słowa pliku (inna karta; zapamiętywane do zmiany treści). */
    fun collect(text: CharSequence, dash: Boolean): Array<String> {
        val out = LinkedHashSet<String>()
        scan(text, dash) { a, b -> out.add(text.subSequence(a, b).toString()) }
        return out.toTypedArray()
    }

    private fun starts(text: CharSequence, from: Int, prefix: String): Boolean {
        for (i in prefix.indices) if (text[from + i].lowercaseChar() != prefix[i].lowercaseChar()) return false
        return true
    }

    /** Słowa bieżącego pliku z przedrostkiem słowa [start]..[cursor], od najbliższych kursora; samo pisane słowo się nie liczy. */
    private fun near(text: CharSequence, start: Int, cursor: Int, prefix: String, dash: Boolean): List<String> {
        val found = HashMap<String, Int>()
        scan(text, dash) { a, b ->
            if (a != start && b - a >= prefix.length && starts(text, a, prefix)) {
                val far = if (a < start) start - b else a - cursor
                val w = text.subSequence(a, b).toString()
                val old = found[w]
                if (old == null || far < old) found[w] = far
            }
        }
        return found.entries.sortedBy { it.value }.map { it.key }
    }

    /**
     * Do [MAX] podpowiedzi dla słowa [start]..[cursor]: najbliższe z pliku, słowa kluczowe [keywords] (najkrótsze najpierw), potem słowa
     * z innych kart. Zgodna wielkość liter ma pierwszeństwo. [text] = null: bez słów z plików.
     */
    fun find(source: CharSequence, start: Int, cursor: Int, dash: Boolean, text: CharSequence?, others: List<Array<String>>, keywords: KeywordMap?): Found {
        val prefix = source.subSequence(start, cursor).toString()
        fun order(words: List<String>) = words.sortedBy { !it.startsWith(prefix) }
        val near = if (text == null) emptyList() else near(text, start, cursor, prefix, dash)
        var keyStart = start
        var keys = emptyList<String>()
        if (keywords != null) {
            // znaki należące do słów kluczowych („@”, „#”, „-”): najpierw dłuższy początek, potem samo słowo
            val extra = keywords.getNonAlphaNumericChars()
            while (keyStart > 0 && cursor - keyStart < MAX_WORD && (wordChar(source[keyStart - 1], false) || source[keyStart - 1] in extra)) keyStart--
            keys = keywords.startingWith(source.subSequence(keyStart, cursor).toString())
            if (keys.isEmpty() && keyStart != start) { keyStart = start; keys = keywords.startingWith(prefix) }
        }
        val typed = source.subSequence(keyStart, cursor).toString()
        val complete = prefix in near || typed in keys
        keys = keys.filter { it.length >= MIN_WORD && it.length > typed.length }.distinct().sortedWith(compareBy({ it.length }, { it }))
        val known = keys.toHashSet()
        val words = order(near).filter { it.length > prefix.length && it !in known }
        val rest = order(others.flatMap { list -> list.filter { it.length > prefix.length && starts(it, 0, prefix) } })
        val out = LinkedHashMap<String, Item>()
        fun add(list: List<String>, keyword: Boolean) {
            for (w in list) if (out.size < MAX && w !in out) out[w] = Item(w, if (keyword) keyStart else start, keyword)
        }
        add(words.take(NEAR), false)
        add(keys.take(KEYWORDS), true)
        add(words.drop(NEAR), false)
        add(rest.filter { it !in known }, false)
        add(keys.drop(KEYWORDS), true)
        return Found(ArrayList(out.values), complete)
    }

    /**
     * Reguły składni w miejscu [column] linii [line] (język osadzony, wnętrze napisu albo komentarza) – przejście jednej linii
     * tym samym silnikiem co kolorowanie; [context] = stan na początku linii (null = początek pliku albo nieznany).
     */
    fun rulesAt(marker: TokenMarker, context: TokenMarker.LineContext?, line: Segment, column: Int): ParserRuleSet? {
        var rules = context?.rules ?: marker.getMainRuleSet()
        LongLines.markTokens(marker, context, object : TokenHandler {
            override fun handleToken(seg: Segment, id: Byte, offset: Int, length: Int, context: TokenMarker.LineContext) {
                if (id != Token.END && offset < column) rules = context.rules
            }
            override fun setLineContext(lineContext: TokenMarker.LineContext) {}
        }, line)
        return rules
    }
}
