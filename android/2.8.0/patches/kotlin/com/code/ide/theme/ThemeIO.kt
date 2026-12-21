package com.code.ide.theme

import com.code.ide.util.AppLog
import android.content.Context
import java.io.File
import java.io.IOException

/**
 * Motywy własne: tworzenie, zapis, kopiowanie, usuwanie, eksport i import. Pliki filesDir/themes/<id>.json
 * w formacie [ThemeJson] (ten sam co eksport); po każdej zmianie [Theme.reloadCustomThemes].
 */
object ThemeIO {
    const val SLOTS = ThemeJson.SLOTS

    fun tokenName(slot: Int): String = ThemeJson.tokenName(slot)

    fun hex(color: Int): String = ThemeJson.hex(color)

    fun parse(value: String?): Int? = ThemeJson.color(value)

    /** Nazwy motywów wbudowanych w kolejności indeksów. */
    fun builtinNames(context: Context): List<String> = Theme.builtinNames(context)

    fun name(context: Context, id: String): String? = Theme.custom(context, id)?.name

    fun author(context: Context, id: String): String? = Theme.custom(context, id)?.author

    /** Nazwa/autor z pola edytora: przycięte, maks. 80 znaków, puste = brak. */
    fun clean(text: CharSequence?): String? = text?.toString()?.trim()?.take(80)?.ifEmpty { null }

    fun base(context: Context, id: String): Int = Theme.custom(context, id)?.base ?: -1

    private fun file(context: Context, id: String) = File(Theme.customDir(context).apply { mkdirs() }, "$id.json")

    private fun store(context: Context, id: String, d: ThemeJson.Data): Boolean = keepSelection(context) {
        try {
            Theme.write(file(context, id), d); true
        } catch (e: IOException) {
            AppLog.e("ThemeIO", "zapis motywu", e); false
        } finally {
            Theme.reloadCustomThemes()
        }
    }

    /**
     * Wybrany motyw edytora jest zapisany jako indeks (themePrefId, jak w 1.x). Dodanie/usunięcie motywu własnego
     * przesuwa kolejność – po zmianie indeks wskazuje ten sam motyw (usunięty → pierwszy wbudowany).
     */
    private fun <T> keepSelection(context: Context, change: () -> T): T {
        val prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val index = prefs.getString(THEME_PREF, "0")?.toIntOrNull() ?: 0
        val builtin = Theme.builtinNames(context).size
        val before = Theme.customIds(context)
        val result = change()
        val now = ThemeJson.remap(index, builtin, before, Theme.customIds(context))
        if (now != index) prefs.edit().putString(THEME_PREF, now.toString()).apply()
        return result
    }

    private const val THEME_PREF = "themePrefId"

    private fun newId(context: Context): String = ThemeJson.nextId(
        Theme.customIds(context) + (Theme.customDir(context).list()?.map { it.substringBefore('.') } ?: emptyList()))

    /** Nowy motyw własny; zwraca id albo null przy błędzie zapisu. */
    fun create(context: Context, name: String?, base: Int, background: Int, colors: IntArray, author: String? = null, fonts: List<String> = emptyList()): String? {
        val id = newId(context)
        return if (store(context, id, ThemeJson.Data(clean(name), base, background, colors, clean(author), fonts))) id else null
    }

    /** Zapis motywu własnego: kolory, nazwa i autor (motyw bazowy bez zmian). */
    fun save(context: Context, id: String, theme: Theme, name: String?, author: String?): Boolean {
        val old = Theme.custom(context, id)
        return store(context, id, theme.data(clean(name), old?.base ?: -1, clean(author)))
    }

    fun remove(context: Context, id: String) = keepSelection(context) {
        val fonts = Theme.custom(context, id)?.fonts.orEmpty()
        file(context, id).delete()
        Theme.reloadCustomThemes()
        ThemeFonts.cleanup(context, id, fonts)   // TFONT1: czcionki z paczki i pobrane Google tego motywu
    }

    /** Nowy motyw własny jako kopia wbudowanego; zwraca id. */
    fun copyBuiltin(context: Context, index: Int, suffix: String): String? {
        val source = Theme.getTheme(index, context)
        val name = builtinNames(context).getOrNull(index)?.let { it + suffix }
        return create(context, name, index, source.getBackground(), IntArray(SLOTS) { source.getColor(it) })
    }

    /** Eksport z nazwą i autorem z edytora (także niezapisanymi). */
    fun toJson(theme: Theme, name: String?, author: String?): String =
        ThemeJson.toJson(theme.data(clean(name), -1, clean(author)), export = true)

    /** Import z JSON; zwraca id nowego motywu albo null, gdy plik nie jest motywem. */
    /** [fonts]: lista czcionek po imporcie paczki (null = lista z pliku motywu). */
    fun importJson(context: Context, text: String, fonts: List<String>? = null): String? {
        val d = ThemeJson.parse(text) ?: return null
        return create(context, d.name, -1, d.background, d.colors, d.author, fonts ?: d.fonts)
    }
}
