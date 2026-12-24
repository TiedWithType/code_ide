package com.code.ide.theme

import android.content.Context
import com.code.ide.extension.Extensions
import com.code.ide.util.FontUtils
import com.code.ide.util.GoogleFonts

/**
 * TFONT1: czcionki motywu.
 *  - Lista `fonts` motywu to czcionki z jego JSON (i paczki ZIP); wybór w edytorze motywu tylko przestawia kolejność.
 *  - Czcionka ogólnodostępna ([shared]: z aplikacji albo z rozszerzenia) jest na liście tylko, dopóki jest wybrana.
 *  - [EDITOR] na początku listy = „Przywróć domyślną”: motyw używa czcionki edytora, a jego czcionki zostają na liście
 *    (starsze wersje traktują wpis jak nieznaną czcionkę i biorą następną).
 *  - Usunięcie motywu własnego usuwa jego pobrane czcionki Google, jeśli nie używa ich nic innego ([deleteUnused]).
 */
object ThemeFonts {
    const val EDITOR = "@editor"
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
     * Czcionka ogólnodostępna z listy [values], którą wskazuje [entry] (wprost, nazwą albo wpisem `google:…` z rozszerzenia – [named]),
     * albo null: czcionka należy do motywu.
     */
    fun shared(entry: String, values: List<String>, named: (String) -> String?): String? =
        entry.takeIf { it in values } ?: named(entry)?.takeIf { it in values }

    /** Etykieta wpisu: `google:IBM Plex Mono:500` → „IBM Plex Mono 500”, „Fira.ttf” → „Fira”. */
    @JvmStatic
    fun label(entry: String): String = GoogleFonts.parse(entry)?.label
        ?: Extensions.parseRef(entry)?.second
        ?: entry.substringBeforeLast('.')

    private fun prefs(c: Context) = @Suppress("DEPRECATION") android.preference.PreferenceManager.getDefaultSharedPreferences(c)

    /** Kasuje pobrane pliki [specs], których nie używa żadne zainstalowane rozszerzenie, motyw ani edytor. */
    fun deleteUnused(c: Context, specs: List<GoogleFonts.Spec>) {
        if (specs.isEmpty()) return
        val editor = prefs(c).getString(FONT_PREF, null)
        val used = Extensions.store(c).list().flatMap { it.manifest.fonts.values } + Theme.all(c).flatMap { it.getFonts() }
        val files = (used.mapNotNull { GoogleFonts.parse(it) } + listOfNotNull(FontUtils.spec(c, editor))).mapTo(HashSet()) { it.fileName }
        for (s in specs) if (s.fileName !in files) GoogleFonts.delete(c, s)
    }
}
