package com.aor.droidedit

import android.widget.Toast
import com.code.ide.compat.AppUi
import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Szukaj/zamień edytora (M5; dawniej executeFind…, executeReplace…, updateReplaceState w smali). Rdzeń bez Androida
 * (pattern/next/replaceAll) testowany na hoście. Poprawki względem 1.0.0: „zamień wszystko” i stan „zamień”
 * respektują tryb bez wyrażeń regularnych (wcześniej zawsze regex), a w trybie dosłownym zamiennik jest dosłowny
 * (znaki $ i \ nie są odwołaniami do grup).
 */
object SearchReplace {

    /** Wzorzec jak w 1.0.0: MULTILINE; ignoruj wielkość liter = CASE_INSENSITIVE|UNICODE_CASE; bez regex = LITERAL. */
    @JvmStatic
    fun pattern(query: String, ignoreCase: Boolean, regex: Boolean): Pattern {
        var flags = Pattern.MULTILINE
        if (ignoreCase) flags = flags or Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
        if (!regex) flags = flags or Pattern.LITERAL
        return Pattern.compile(query, flags)
    }

    /** Następne trafienie od [from] (start, koniec) albo null; błędny wzorzec = brak trafienia. */
    @JvmStatic
    fun next(text: CharSequence, query: String, from: Int, ignoreCase: Boolean, regex: Boolean): IntArray? = try {
        if (query.isEmpty() || from !in 0..text.length) null else {
            val m = pattern(query, ignoreCase, regex).matcher(text).region(from, text.length)
            var hit: IntArray? = null
            while (hit == null && m.find()) if (m.end() > m.start()) hit = intArrayOf(m.start(), m.end())   // puste trafienia pomijane
            hit
        }
    } catch (e: Exception) { null }

    /** Cały tekst po zamianie albo null (pusty lub błędny wzorzec). */
    @JvmStatic
    fun replaceAll(text: CharSequence, query: String, replacement: String, ignoreCase: Boolean, regex: Boolean): String? {
        if (query.isEmpty()) return null
        return try {
            pattern(query, ignoreCase, regex).matcher(text)
                .replaceAll(if (regex) replacement else Matcher.quoteReplacement(replacement))
        } catch (e: Exception) { null }
    }

    /** Czy zaznaczenie jest w całości trafieniem (włącza przycisk „zamień”). */
    @JvmStatic
    fun matches(selected: CharSequence, query: String, ignoreCase: Boolean, regex: Boolean): Boolean =
        selected.isNotEmpty() && try { pattern(query, ignoreCase, regex).matcher(selected).matches() } catch (e: Exception) { false }

    private fun ignoreCase(a: DroidEditActivity) = a.toggleIgnoreCase?.isChecked == true
    private fun regex(a: DroidEditActivity) = a.toggleRegularExpression?.isChecked == true
    private fun query(a: DroidEditActivity) = a.findText?.text?.toString().orEmpty()

    /** Zaznacza następne trafienie za zaznaczeniem; bez trafienia kursor na końcu zaznaczenia. */
    @JvmStatic
    fun find(a: DroidEditActivity): Boolean {
        val e = a.textEditor
        val hit = next(e.text, query(a), e.selectionEnd, ignoreCase(a), regex(a))
        if (hit == null) { e.setSelection(e.selectionEnd); return false }
        e.setSelection(hit[0], hit[1])
        return true
    }

    /** Szukaj dalej, z zawijaniem od początku ([wrap]); [notify] = komunikat „nie znaleziono”. */
    @JvmStatic
    fun findWrap(a: DroidEditActivity, wrap: Boolean, notify: Boolean): Boolean {
        if (query(a).isEmpty()) return false
        val e = a.textEditor
        if (find(a)) { e.requestFocus(); return true }
        if (wrap) {
            val s = e.selectionStart; val t = e.selectionEnd
            e.setSelection(0)
            if (find(a)) { e.requestFocus(); return true }
            e.setSelection(s, t)
        }
        if (notify) Toast.makeText(a.applicationContext, AppUi.text(a, "generic_not_found"), Toast.LENGTH_SHORT).show()
        return false
    }

    /** Szukaj dalej z ustawieniem „zawijaj” z panelu (skrót Szukaj dalej). */
    @JvmStatic
    fun findAgain(a: DroidEditActivity): Boolean = findWrap(a, a.toggleWrap?.isChecked == true, true)

    /** Tekst wstawiany za zaznaczenie: w trybie regex z odwołaniami do grup ($1), inaczej dosłownie. */
    @JvmStatic
    fun replacementFor(selected: CharSequence, query: String, replacement: String, ignoreCase: Boolean, regex: Boolean): String {
        if (!regex) return replacement
        return try {
            val m = pattern(query, ignoreCase, true).matcher(selected)
            if (m.matches()) m.replaceFirst(replacement) else replacement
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

    /** Zamienia zaznaczenie (regex: z grupami, inaczej dosłownie) i szuka dalej. */
    @JvmStatic
    fun replace(a: DroidEditActivity) {
        val e = a.textEditor
        val s = minOf(e.selectionStart, e.selectionEnd); val t = maxOf(e.selectionStart, e.selectionEnd)
        if (s < 0) return
        val text = replacementFor(e.text.subSequence(s, t), query(a), a.replaceText?.text?.toString().orEmpty(), ignoreCase(a), regex(a))
        e.editableText.replace(s, t, text)
        e.setSelection(s + text.length)
        findAgain(a)
    }

    /** Zamień wszystko jako jedna zmiana tylko zmienionego fragmentu (cofanie jednym krokiem, bez skoku na początek). */
    @JvmStatic
    fun replaceAll(a: DroidEditActivity) {
        val e = a.textEditor
        val old = e.text.toString()
        val out = replaceAll(old, query(a), a.replaceText?.text?.toString().orEmpty(), ignoreCase(a), regex(a)) ?: return
        if (out == old) return
        val d = diffRange(old, out)
        e.editableText.replace(d[0], d[1], out, d[0], d[2])
        e.setSelection(minOf(d[0], e.text.length))
    }

    /** Przycisk „zamień” aktywny tylko, gdy zaznaczenie jest trafieniem. */
    @JvmStatic
    fun updateReplaceState(a: DroidEditActivity) {
        val e = a.textEditor
        val s = minOf(e.selectionStart, e.selectionEnd); val t = maxOf(e.selectionStart, e.selectionEnd)
        a.replaceButton?.isEnabled = s in 0 until t && matches(e.text.subSequence(s, t), query(a), ignoreCase(a), regex(a))
    }
}
