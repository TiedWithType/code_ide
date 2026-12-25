package com.code.ide.textops

/**
 * Wcięcia zgodne z ustawieniami „Wcięcia ze spacji” i „Szerokość wcięcia” (na ekranie: [TabWidth]): jednostka z ustawień i zamiana wcięć
 * wstawianego tekstu (wklejanie, bloki kodu). Zmienia tylko białe znaki na początku linii.
 */
object Indents {
    const val MIN = 1
    const val MAX = 9

    /** Składnie, w których wcięcie jest treścią – wklejany tekst zostaje bez zmian. */
    private val LITERAL = setOf("text", "markdown", "makefile", "patch", "rest", "asciidoc", "csv")

    /** Tekst jednego wcięcia: tabulator albo [size] spacji. */
    @JvmStatic
    fun unit(spaces: Boolean, size: Int): String = if (spaces) " ".repeat(size.coerceIn(MIN, MAX)) else "\t"

    /** Jedno wcięcie z ustawień edytora. */
    @JvmStatic
    fun unit(p: android.content.SharedPreferences): String =
        unit(p.getBoolean("spaceTab", false), size(p))

    /** Szerokość jednego wcięcia w znakach: liczba spacji albo szerokość tabulatora na ekranie. */
    @JvmStatic
    fun size(p: android.content.SharedPreferences): Int =
        (p.getString("spaceTabSize", null)?.trim()?.toIntOrNull() ?: 2).coerceIn(MIN, MAX)

    /** Czy we wstawianym tekście wolno zamienić wcięcia na [unit] (YAML nie dopuszcza tabulatorów). */
    @JvmStatic
    fun converts(syntax: String?, unit: String): Boolean {
        val name = syntax?.lowercase(java.util.Locale.ROOT)
        return name !in LITERAL && !(name == "yaml" && unit == "\t")
    }

    /**
     * Zamienia poziomy wcięć [text] na [unit]. Tabulator to jeden poziom, szerokość poziomu ze spacji jest wykrywana;
     * gdy nie da się jej ustalić, spacje zostają. Nadmiar ponad pełne poziomy (wyrównanie) zostaje.
     * [whole]: pierwsza linia jest cała (blok kodu); przy wklejaniu mogła zostać skopiowana od środka.
     */
    @JvmStatic
    fun convert(text: String, unit: String, whole: Boolean = false): String {
        if (text.indexOf('\n') < 0) return text
        val step = step(text, whole)
        val out = StringBuilder(text.length + 16)
        var i = 0
        while (i < text.length) {
            var p = i
            while (p < text.length && text[p] == '\t') p++
            val tabs = p - i
            while (p < text.length && text[p] == ' ') p++
            var spaces = p - i - tabs
            var levels = tabs
            if (tabs == 0 && step > 0) { levels = spaces / step; spaces %= step }
            repeat(levels) { out.append(unit) }
            repeat(spaces) { out.append(' ') }
            var end = text.indexOf('\n', p)
            end = if (end < 0) text.length else end + 1
            out.append(text, p, end)
            i = end
        }
        return out.toString()
    }

    /** Jednostka dla bloku w tej składni: Makefile wymaga tabulatora, YAML go nie dopuszcza. */
    @JvmStatic
    fun unitFor(syntax: String?, unit: String): String = when (syntax?.lowercase(java.util.Locale.ROOT)) {
        "makefile" -> "\t"
        "yaml" -> if (unit == "\t") "  " else unit
        else -> unit
    }

    /**
     * Szerokość poziomu wcięcia ze spacji: najczęstsza różnica między kolejnymi liniami (remis → mniejsza), 0 = nieznana.
     * Inna niż 1–4 i 8 to wyrównanie do tekstu (np. SQL pod SELECT), nie poziomy.
     */
    private fun step(text: String, whole: Boolean): Int {
        val count = IntArray(MAX + 1)
        var first = true
        var before = -1
        var i = 0
        while (i < text.length) {
            var p = i
            while (p < text.length && text[p] == ' ') p++
            val indent = p - i
            var end = text.indexOf('\n', p)
            if (end < 0) end = text.length
            // puste linie, linie z tabulatorem i dalsze linie komentarza (" * …") nie mówią nic o szerokości
            if (p < end && text[p] != '\t' && text[p] != '\r' && text[p] != '*') {
                val diff = if (before < 0) 0 else Math.abs(indent - before)
                if (diff in 1..MAX) count[diff]++
                // linia skopiowana od środka: jej wcięcie jest nieznane
                before = if (first && !whole && indent == 0) -1 else indent
                first = false
            }
            i = end + 1
        }
        var best = 0
        for (n in 1..MAX) if (count[n] > count[best]) best = n
        return if (best <= 4 || best == 8) best else 0
    }
}
