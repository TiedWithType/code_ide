package com.code.ide.ui

import android.content.Context
import android.os.LocaleList
import com.code.ide.util.Config
import java.util.Locale

/**
 * SIZE-STR: napisy aplikacji ze skompresowanych plików assets/texts (names, en, pl – ta sama kolejność, separator U+0000);
 * resources.arsc musi leżeć w APK bez kompresji, więc są w nim tylko napisy dla manifestu i układów XML oraz liczba mnoga.
 * Język wybiera Android tak jak dla zasobów (napis `texts_language`). Źródło: patches/texts.json.
 */
object Texts {
    private class Table(val locales: LocaleList, val texts: Map<String, String>)

    @Volatile private var table: Table? = null

    /** Napis o tej nazwie w języku [c] albo null. */
    @JvmStatic
    fun get(c: Context, name: String): String? {
        val locales = c.resources.configuration.locales
        val t = table?.takeIf { it.locales == locales } ?: load(c, locales).also { table = it }
        return t.texts[name]
    }

    /** Jak Context.getString(id, args): formatowanie w języku konfiguracji. */
    @JvmStatic
    fun format(c: Context, name: String, args: Array<out Any?>): String? =
        get(c, name)?.let { String.format(c.resources.configuration.locales[0] ?: Locale.getDefault(), plurals(it, args), *args) }

    private val PLURAL = Regex("\\{([^{}]*\\|[^{}]*)\\}")
    private val NUMBER = Regex("%(\\d)\\\$d")

    /** `%1$d {plik|pliki|plików}`: forma dla ostatniej liczby przed nawiasem – dwie formy (EN: 1, reszta) albo trzy (PL: 1, 2–4, reszta). */
    internal fun plurals(text: String, args: Array<out Any?>): String = if ('|' !in text) text else PLURAL.replace(text) { m ->
        val n = NUMBER.findAll(text.substring(0, m.range.first)).lastOrNull()?.let { args.getOrNull(it.groupValues[1].toInt() - 1) as? Int } ?: 0
        val forms = m.groupValues[1].split('|')
        forms[when { n == 1 -> 0; forms.size < 3 || n % 10 in 2..4 && n % 100 !in 12..14 -> 1; else -> 2 }]
    }

    private fun load(c: Context, locales: LocaleList): Table {
        fun read(file: String) = c.assets.open(Config.Assets.TEXTS + "/$file").use { it.readBytes() }
        return Table(locales, parse(read("names"), read(c.getString(AppUi.id(c, "texts_language", "string")))))
    }

    internal fun parse(names: ByteArray, texts: ByteArray): Map<String, String> {
        val n = String(names, Charsets.UTF_8).split('\u0000')
        val t = String(texts, Charsets.UTF_8).split('\u0000')
        require(n.size == t.size) { "assets/texts: ${n.size} nazw, ${t.size} napisów" }
        return n.indices.associate { n[it] to t[it] }
    }
}
