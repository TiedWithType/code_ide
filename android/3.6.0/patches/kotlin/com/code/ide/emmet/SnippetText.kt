package com.code.ide.emmet

import android.content.Context
import com.code.ide.syntax.ModeProvider
import com.code.ide.theme.Theme
import com.code.ide.ui.AppUi

/**
 * Napisy ekranów snippetów i bloków kodu – zasoby „snip_*” (EN/PL), dodawane łatką.
 * 2026.12.13: wcześniej tłumaczenia były tabelą w kodzie, zależną od Locale.getDefault()
 * zamiast od konfiguracji zasobów aplikacji.
 */
internal object SnippetText {
    fun t(c: Context, key: String): String = AppUi.text(c, "snip_$key")

    fun f(c: Context, key: String, vararg args: Any): String = AppUi.text(c, "snip_$key", *args)

    fun snippets(c: Context, n: Int): String = plural(c, "snip_n_snippets", n)
    fun groups(c: Context, n: Int): String = plural(c, "snip_n_groups", n)

    /** „12 wzorców i 2 grupy”; bez grup – same wzorce. */
    fun summary(c: Context, n: Int, groups: Int): String =
        if (groups == 0) snippets(c, n) else f(c, "summary", snippets(c, n), groups(c, groups))

    /** Wpis bez grupy należy do domyślnej grupy „Ogólne” – w danych pusta nazwa, więc nie zależy od języka aplikacji. */
    fun groupLabel(c: Context, group: String): String = group.ifEmpty { t(c, "ungrouped") }

    /** Nazwa z pola tekstowego do danych; puste pole i „Ogólne” to ta sama grupa. */
    fun groupValue(c: Context, typed: String): String = SnippetData.cleanGroup(typed).let { if (it.equals(t(c, "ungrouped"), true)) "" else it }

    private fun plural(c: Context, name: String, n: Int): String {
        val id = AppUi.id(c, name, "plurals")
        return if (id == 0) n.toString() else c.resources.getQuantityString(id, n, n)
    }

    /** Komunikat po usunięciu wpisu; mówi też, co teraz działa pod tym skrótem (odsłonięty wpis własny albo z innego pluginu). */
    fun deleted(c: Context, mode: String, key: String): String {
        val now = EmmetSnippets.layers(c)
        if (now.effective[mode, key] == null) return t(c, "deleted")
        return now.origin(mode, key)?.let { f(c, "deleted_plugin", it.name) } ?: t(c, "deleted_own")
    }

    /** Błąd wpisu z walidacji pluginu „klucz|argument” -> tekst. */
    fun problem(c: Context, p: String): String {
        val i = p.indexOf('|')
        return if (i < 0) p else t(c, p.substring(0, i)) + p.substring(i + 1)
    }

    /** Czytelna nazwa języka: „*” -> „Wszystkie języki”, inaczej etykieta z okna składni; język bez zainstalowanej składni – nazwa trybu. */
    fun language(c: Context, mode: String): String =
        if (mode == SnippetData.ALL) t(c, "all_languages") else {
            if (ModeProvider.instance.getModes().isEmpty()) Theme.loadModeCatalog(c)
            ModeProvider.instance.getMode(mode)?.getProperty("label") as? String ?: NAMES[mode] ?: mode.replaceFirstChar { it.uppercase() }
        }

    /** Nazwy trybów z etykietami, w kolejności okna składni; „*” osobno, na początku. */
    fun languages(c: Context, modes: Collection<String>): List<Pair<String, String>> =
        modes.distinct().map { it to language(c, it) }.sortedWith(compareBy<Pair<String, String>> { it.first != SnippetData.ALL }.then(Theme.BY_LABEL))

    private val NAMES = mapOf("xhtml" to "XHTML", "sql" to "SQL", "php" to "PHP")
}
