package com.code.ide.theme

import android.content.Context
import com.code.ide.util.CustomFonts
import com.code.ide.util.GoogleFonts

/**
 * TFONT1: czcionki motywu.
 *  - Lista `fonts` motywu to czcionki z jego JSON (i paczki ZIP); wybór w edytorze motywu tylko przestawia kolejność.
 *  - [EDITOR] na początku listy = „Przywróć domyślną”: motyw używa czcionki edytora, a jego czcionki zostają na liście
 *    (starsze wersje traktują wpis jak nieznaną czcionkę i biorą następną).
 *  - Czcionki dodane z paczką motywu należą do motywu ([owned]); usunięcie motywu usuwa jego czcionki, jeśli nie używa ich
 *    inny motyw ani edytor. Pobrane czcionki Google motywu – tak samo, poza DM Mono i Space Mono z listy edytora.
 */
object ThemeFonts {
    const val EDITOR = "@editor"
    private const val PREF = "themeFonts."
    private const val FONT_PREF = "fontFace"

    /** Wpisy czcionek motywu bez znacznika [EDITOR]. */
    @JvmStatic fun entries(fonts: List<String>): List<String> = fonts.filter { it != EDITOR }

    @JvmStatic fun usesEditorFont(fonts: List<String>): Boolean = fonts.firstOrNull() == EDITOR

    /** Wybór czcionki: [entry] na początek (null = czcionka edytora); kolejność pozostałych bez zmian. */
    @JvmStatic
    fun choose(fonts: List<String>, entry: String?): List<String> {
        val rest = entries(fonts).filter { it != entry }
        return (listOf(entry ?: EDITOR) + rest).take(ThemeJson.MAX_FONTS + 1)
    }

    /** Etykieta wpisu: `google:IBM Plex Mono:500` → „IBM Plex Mono 500”, `custom:Fira.ttf` → „Fira”. */
    @JvmStatic
    fun label(entry: String): String = GoogleFonts.parse(entry)?.label
        ?: if (entry.startsWith(CustomFonts.PREFIX)) CustomFonts.label(entry.removePrefix(CustomFonts.PREFIX)) else entry.substringBeforeLast('.')

    private fun prefs(c: Context) = @Suppress("DEPRECATION") android.preference.PreferenceManager.getDefaultSharedPreferences(c)

    /** Pliki czcionek użytkownika dodane z paczką motywu [id]. */
    @JvmStatic
    fun owned(c: Context, id: String): List<String> =
        prefs(c).getString(PREF + id, null)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()

    @JvmStatic
    fun setOwned(c: Context, id: String, files: List<String>) {
        prefs(c).edit().apply { if (files.isEmpty()) remove(PREF + id) else putString(PREF + id, files.joinToString("\n")) }.apply()
    }

    /** Czcionki należące do jakiegokolwiek motywu (nie pokazywane jako „Własne czcionki” w wyborze czcionki motywu). */
    @JvmStatic
    fun allOwned(c: Context): Set<String> = prefs(c).all.filterKeys { it.startsWith(PREF) }.values
        .flatMap { (it as? String)?.split('\n').orEmpty() }.filter { it.isNotEmpty() }.toSet()

    /**
     * Po usunięciu motywu [id] (z listą [fonts]): usuwa jego czcionki z paczki i pobrane czcionki Google, których nie używa
     * inny motyw ani ustawienie czcionki edytora. Zwraca liczbę usuniętych plików.
     */
    @JvmStatic
    fun cleanup(c: Context, id: String, fonts: List<String>): Int {
        val others = Theme.customIds(c).filter { it != id }.flatMap { Theme.custom(c, it)?.fonts.orEmpty() }.toSet()
        val otherOwned = prefs(c).all.filterKeys { it.startsWith(PREF) && it != PREF + id }.values
            .flatMap { (it as? String)?.split('\n').orEmpty() }.toSet()
        val editor = prefs(c).getString(FONT_PREF, null)
        var removed = 0
        for (file in owned(c, id)) {
            val entry = CustomFonts.PREFIX + file
            if (entry in others || file in otherOwned || entry == editor) continue
            if (CustomFonts.remove(c, file)) removed++
        }
        setOwned(c, id, emptyList())
        val otherSpecs = others.mapNotNull { GoogleFonts.parse(it)?.fileName }.toSet()
        for (spec in entries(fonts).mapNotNull { GoogleFonts.parse(it) }) {
            if (spec.fileName in otherSpecs || GoogleFonts.isEditorFont(spec)) continue
            if (GoogleFonts.delete(c, spec)) removed++
        }
        return removed
    }
}
