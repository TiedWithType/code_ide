package com.code.ide.textops

/** Rozpoznaje kod zminifikowany: większość znaków stoi w długich liniach, a w nich gęsto od miejsc, w których formater łamie linię. */
object Minified {
    /** Tyle znaków ma długa linia; krótszych plików nie ma po co rozwijać. */
    const val LONG = 500
    /** Najwyżej tyle znaków na jedno miejsce łamania; rzadziej są dane (base64, długi napis) albo zwykły tekst. */
    private const val SPARSE = 200

    private val CODE = setOf("javascript", "typescript", "jsx", "tsx", "css", "css-plus", "scss", "less", "graphql")
    private val DATA = setOf("json", "jsonc", "json5")
    private val MARKUP = setOf("html", "vue", "svelte")

    /** Składnia, w której zapis w jednej linii znaczy to samo. */
    fun supports(language: String) = language in CODE || language in DATA || language in MARKUP

    fun looks(text: String, language: String): Boolean {
        if (text.length < LONG || !supports(language)) return false
        val data = language in DATA; val markup = language in MARKUP
        var long = 0; var breaks = 0; var at = 0
        while (at < text.length) {
            val end = text.indexOf('\n', at).let { if (it < 0) text.length else it }
            if (end - at >= LONG) {
                long += end - at
                for (i in at until end) when (text[i]) {
                    ';', '{', '}' -> breaks++
                    ',', '[' -> if (data) breaks++
                    '<' -> if (markup && i > at && text[i - 1] == '>') breaks++
                }
            }
            at = end + 1
        }
        return long >= text.length / 2 && breaks.toLong() * SPARSE >= long
    }
}
