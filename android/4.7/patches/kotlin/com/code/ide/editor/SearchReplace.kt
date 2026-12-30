package com.code.ide.editor

import java.util.regex.Matcher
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
                .useAnchoringBounds(false).useTransparentBounds(true)   // `^` i (?<=…) widzą tekst przed [from]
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

    /** Cały tekst po zamianie wszystkich trafień (regex: odwołania do grup $1) albo null (pusty lub błędny wzorzec). */
    @JvmStatic
    fun replaceAll(text: CharSequence, query: String, replacement: String, ignoreCase: Boolean, regex: Boolean, word: Boolean = false): String? {
        if (query.isEmpty()) return null
        return try {
            pattern(query, ignoreCase, regex, word).matcher(text).replaceAll(if (regex) replacement else Matcher.quoteReplacement(replacement))
        } catch (e: Exception) { null }
    }

    /** Liczba niepustych trafień. */
    @JvmStatic
    fun count(text: CharSequence, query: String, ignoreCase: Boolean, regex: Boolean, word: Boolean = false): Int = try {
        if (query.isEmpty()) 0 else { val m = pattern(query, ignoreCase, regex, word).matcher(text); var n = 0; while (m.find()) if (m.end() > m.start()) n++; n }
    } catch (e: Exception) { 0 }

    /** Tekst wstawiany za trafienie [s, t): w trybie regex z odwołaniami do grup ($1; wzorzec widzi otoczenie trafienia), inaczej dosłownie. */
    @JvmStatic
    fun replacementFor(text: CharSequence, s: Int, t: Int, query: String, replacement: String, ignoreCase: Boolean, regex: Boolean, word: Boolean = false): String {
        if (!regex) return replacement
        return try {
            val m = pattern(query, ignoreCase, true, word).matcher(text).region(s, t).useTransparentBounds(true).useAnchoringBounds(false)
            if (m.matches()) StringBuffer().also { m.appendReplacement(it, replacement) }.substring(s) else replacement
        } catch (e: Exception) { replacement }
    }

    /** Najmniejszy zmieniony fragment: (początek, koniec w starym, koniec w nowym) – jedna mała zmiana do cofnięcia. */
    @JvmStatic
    fun diffRange(old: CharSequence, new: CharSequence): IntArray {
        val max = minOf(old.length, new.length)
        var p = 0
        while (p < max && old[p] == new[p]) p++
        var q = 0
        while (q < max - p && old[old.length - 1 - q] == new[new.length - 1 - q]) q++
        return intArrayOf(p, old.length - q, new.length - q)
    }

    /** Trafienie, które zamienia „Zamień” (bez „wszystkich”): zaznaczenie, jeśli jest trafieniem, inaczej następne od jego końca (z zawijaniem). */
    @JvmStatic
    fun replaceTarget(text: CharSequence, selStart: Int, selEnd: Int, query: String, ignoreCase: Boolean, regex: Boolean, word: Boolean = false): IntArray? {
        val s = minOf(selStart, selEnd); val t = maxOf(selStart, selEnd)
        return if (matchesAt(text, s, t, query, ignoreCase, regex, word)) intArrayOf(s, t)
        else locate(text, query, t, ignoreCase, regex, word, true)
    }
}
