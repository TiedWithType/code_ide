package com.code.ide.editor

import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * Szukanie w tekście edytora (rdzeń bez Androida, testowany na hoście; okno: [FindDialog]).
 * Wzorzec jak w 1.0.0: MULTILINE; ignoruj wielkość liter = CASE_INSENSITIVE|UNICODE_CASE; bez regex = LITERAL.
 */
object SearchReplace {

    @JvmStatic
    fun pattern(query: String, ignoreCase: Boolean, regex: Boolean, word: Boolean = false): Pattern {
        var flags = Pattern.MULTILINE
        if (ignoreCase) flags = flags or Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
        if (word) {   // cały wyraz: bez litery/cyfry/_ po obu stronach trafienia (także w trybie dosłownym)
            val core = if (regex) query else Pattern.quote(query)
            return Pattern.compile("(?<![\\p{L}\\p{N}_])(?:$core)(?![\\p{L}\\p{N}_])", flags)
        }
        if (!regex) flags = flags or Pattern.LITERAL
        return Pattern.compile(query, flags)
    }

    /** Czy wzorzec da się skompilować (błędny regex = false). */
    @JvmStatic
    fun valid(query: String, regex: Boolean): Boolean = try { pattern(query, false, regex); true } catch (e: PatternSyntaxException) { false }

    /** Następne trafienie od [from] (start, koniec) albo null; błędny wzorzec = brak trafienia. */
    @JvmStatic
    fun next(text: CharSequence, query: String, from: Int, ignoreCase: Boolean, regex: Boolean, word: Boolean = false): IntArray? = try {
        if (query.isEmpty() || from !in 0..text.length) null else {
            val m = pattern(query, ignoreCase, regex, word).matcher(text).region(from, text.length)
            var hit: IntArray? = null
            while (hit == null && m.find()) if (m.end() > m.start()) hit = intArrayOf(m.start(), m.end())   // puste trafienia pomijane
            hit
        }
    } catch (e: Exception) { null }

    /** Trafienie od [from], a bez niego (gdy [wrap]) od początku tekstu. */
    @JvmStatic
    fun locate(text: CharSequence, query: String, from: Int, ignoreCase: Boolean, regex: Boolean, word: Boolean, wrap: Boolean): IntArray? =
        next(text, query, from, ignoreCase, regex, word) ?: if (wrap && from > 0) next(text, query, 0, ignoreCase, regex, word) else null

    /** Czy [s, t) w całym [text] jest trafieniem (z kontekstem: „cały wyraz” widzi znaki wokół zaznaczenia). */
    @JvmStatic
    fun matchesAt(text: CharSequence, s: Int, t: Int, query: String, ignoreCase: Boolean, regex: Boolean, word: Boolean): Boolean =
        s in 0 until t && t <= text.length && query.isNotEmpty() && try {
            pattern(query, ignoreCase, regex, word).matcher(text).region(s, t).useTransparentBounds(true).useAnchoringBounds(false).matches()
        } catch (e: Exception) { false }

    /**
     * Początek szukania po zatwierdzeniu okna: za bieżącym trafieniem (zaznaczenie jest trafieniem tego zapytania – kolejne
     * zatwierdzenie idzie dalej), w przeciwnym razie od początku tekstu (pierwsze wystąpienie).
     */
    @JvmStatic
    fun startFor(text: CharSequence, selStart: Int, selEnd: Int, query: String, ignoreCase: Boolean, regex: Boolean, word: Boolean): Int {
        val s = minOf(selStart, selEnd); val t = maxOf(selStart, selEnd)
        return if (matchesAt(text, s, t, query, ignoreCase, regex, word)) t else 0
    }
}
