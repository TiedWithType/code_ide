package com.code.ide.theme

import android.content.Context
import com.code.ide.plugin.Plugins
import com.code.ide.util.CustomFonts
import com.code.ide.util.FontUtils
import com.code.ide.util.GoogleFonts

/**
 * TFONT1: czcionki motywu.
 *  - Lista `fonts` motywu to czcionki z jego JSON (i paczki ZIP); wybór w edytorze motywu tylko przestawia kolejność.
 *  - Czcionka ogólnodostępna ([shared]: z pluginu albo „Własnych czcionek”) jest na liście tylko, dopóki jest wybrana.
 *  - [EDITOR] na początku listy = „Przywróć domyślną”: motyw używa czcionki edytora, a jego czcionki zostają na liście
 *    (starsze wersje traktują wpis jak nieznaną czcionkę i biorą następną).
 *  - Czcionki dodane z paczką motywu należą do motywu ([owned]); usunięcie motywu usuwa jego czcionki, jeśli nie używa ich
 *    inny motyw ani edytor. Pobrane czcionki Google motywu – tak samo.
 */
object ThemeFonts {
    const val EDITOR = "@editor"
    private const val PREF = "themeFonts."
    private const val FONT_PREF = "fontFace"

    /** Wpisy czcionek motywu bez znacznika [EDITOR]. */
    @JvmStatic fun entries(fonts: List<String>): List<String> = fonts.filter { it != EDITOR }

    @JvmStatic fun usesEditorFont(fonts: List<String>): Boolean = fonts.firstOrNull() == EDITOR

    /**
     * Wybór czcionki: [entry] na początek (null = czcionka edytora); kolejność czcionek motywu bez zmian, a poprzednio wybrana
     * ogólnodostępna ([isShared]) znika z listy, żeby nie stała się czcionką motywu. Motyw bez czcionek = pusta lista.
     */
    fun choose(fonts: List<String>, entry: String?, isShared: (String) -> Boolean): List<String> {
        val rest = entries(fonts).filter { it != entry && !isShared(it) }
        if (entry == null && rest.isEmpty()) return emptyList()
        return (listOf(entry ?: EDITOR) + rest).take(ThemeJson.MAX_FONTS + 1)
    }

    /**
     * Czcionka ogólnodostępna z listy [values], którą wskazuje [entry] (wprost, nazwą albo wpisem `google:…` z pluginu – [named] – albo nazwą pliku
     * czcionki użytkownika), albo null: czcionka należy do motywu.
     */
    fun shared(entry: String, values: List<String>, named: (String) -> String?): String? {
        if (entry in values) return entry
        named(entry)?.let { return it.takeIf { ref -> ref in values } }
        if (':' in entry) return null
        val files = values.filter { it.startsWith(CustomFonts.PREFIX) }
        return files.firstOrNull { it.removePrefix(CustomFonts.PREFIX).equals(entry, ignoreCase = true) }
            ?: files.firstOrNull { label(it).equals(entry.substringBeforeLast('.'), ignoreCase = true) }
    }

    /** Etykieta wpisu: `google:IBM Plex Mono:500` → „IBM Plex Mono 500”, `custom:Fira.ttf` → „Fira”. */
    @JvmStatic
    fun label(entry: String): String = GoogleFonts.parse(entry)?.label
        ?: Plugins.parseRef(entry)?.second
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

    /** Po usunięciu motywu własnego [id] (z listą [fonts]): kasuje jego czcionki z paczki i pobrane Google, których nic innego nie używa. */
    @JvmStatic
    fun cleanup(c: Context, id: String, fonts: List<String>) {
        val others = Theme.own(c).flatMap { it.getFonts() }.toSet()
        val otherOwned = prefs(c).all.filterKeys { it.startsWith(PREF) && it != PREF + id }.values
            .flatMap { (it as? String)?.split('\n').orEmpty() }.toSet()
        val editor = prefs(c).getString(FONT_PREF, null)
        for (file in owned(c, id)) {
            val entry = CustomFonts.PREFIX + file
            if (entry !in others && file !in otherOwned && entry != editor) CustomFonts.remove(c, file)
        }
        setOwned(c, id, emptyList())
        deleteUnused(c, entries(fonts).mapNotNull { GoogleFonts.parse(it) })
    }

    /** Kasuje pobrane pliki [specs], których nie używa żaden zainstalowany plugin, motyw ani edytor. */
    fun deleteUnused(c: Context, specs: List<GoogleFonts.Spec>) {
        if (specs.isEmpty()) return
        val editor = prefs(c).getString(FONT_PREF, null)
        val used = Plugins.store(c).list().flatMap { it.manifest.fonts.values } + Theme.all(c).flatMap { it.getFonts() }
        val files = (used.mapNotNull { GoogleFonts.parse(it) } + listOfNotNull(FontUtils.spec(c, editor))).mapTo(HashSet()) { it.fileName }
        for (s in specs) if (s.fileName !in files) GoogleFonts.delete(c, s)
    }
}
