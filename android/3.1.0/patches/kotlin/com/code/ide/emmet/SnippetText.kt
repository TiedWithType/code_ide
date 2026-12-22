package com.code.ide.emmet

import android.content.Context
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

    /** Czytelna nazwa języka: „*” -> „Wszystkie języki”, inaczej WIELKIE LITERY jak w menu składni. */
    fun language(c: Context, mode: String): String =
        if (mode == SnippetData.ALL) t(c, "all_languages") else mode.uppercase()
}
