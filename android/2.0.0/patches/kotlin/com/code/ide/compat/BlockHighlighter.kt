package com.code.ide.compat

import android.content.Context
import android.graphics.Typeface
import android.text.Spannable
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import com.code.ide.syntax.ModeProvider
import com.code.ide.syntax.SyntaxPreview
import com.code.ide.syntax.TokenMarker
import com.code.ide.theme.Theme
import com.code.ide.theme.ThemeIO

/**
 * Kolorowanie treści bloku kodu w edytorze snippetów: kod językiem docelowym (silnik składni edytora, barwy bieżącego
 * motywu) i znaczniki pól ([BlockSyntax]) na wierzchu. Pola maskowane są na czas kolorowania, więc `${1:x}` ani `<zmienna>`
 * nie psują rozbioru (np. `<nazwa>` w HTML nie staje się znacznikiem).
 */
object BlockHighlighter {
    /** Znacznik własnych spanów – tylko one są czyszczone przy ponownym kolorowaniu. */
    interface CodeSpan
    private class Color(c: Int) : ForegroundColorSpan(c), CodeSpan
    private class Mark(c: Int) : BackgroundColorSpan(c), CodeSpan
    private class Bold : StyleSpan(Typeface.BOLD), CodeSpan
    private class Under : UnderlineSpan(), CodeSpan

    /** Powyżej tej długości tekst zostaje bez kolorowania (limit treści bloku to 16 Ki). */
    const val MAX_CHARS = 20_000

    private val markers = HashMap<String, TokenMarker?>()

    /** Znacznik składni dla języka snippetu (małe litery jak w menu; „*” i nieznany → null). */
    @Synchronized
    fun marker(context: Context, language: String?): TokenMarker? {
        if (language.isNullOrEmpty() || language == SnippetData.ALL) return null
        return markers.getOrPut(language) {
            try {
                if (ModeProvider.instance.getModes().isEmpty()) Theme.loadModeCatalog(context)
                ModeProvider.instance.getModes().firstOrNull { it.getName().equals(language, ignoreCase = true) }?.getTokenMarker(context)
            } catch (e: Exception) { null }
        }
    }

    /**
     * Koloruje [text]: [language] (null = tylko pola), [vars] – zmienne ze skrótu, [issues] – zakresy problemów.
     * [accent] – tło pól, [error] – tło błędnych zakresów, [fields] – czy szukać pól w treści, [ranges] – dodatkowe pola
     * (podgląd rozwinięcia: pozycje pól w wyniku).
     */
    fun apply(context: Context, text: Spannable, language: String?, theme: Theme, vars: Collection<String>,
              issues: List<BlockSyntax.Issue>, accent: Int, error: Int, fields: Boolean = true, ranges: List<IntArray> = emptyList()) {
        for (s in text.getSpans(0, text.length, CodeSpan::class.java)) text.removeSpan(s)
        if (text.isEmpty() || text.length > MAX_CHARS) return
        val src = text.toString()
        val pieces = if (fields) BlockSyntax.scan(src, vars) else emptyList()
        marker(context, language)?.let { m ->
            try {
                for ((id, from, to) in SyntaxPreview.spans(m, BlockSyntax.mask(src, pieces))) {
                    if (id in 1 until ThemeIO.SLOTS && to > from) text.setSpan(Color(theme.getColor(id)), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            } catch (e: Exception) { /* kolorowanie jest dodatkiem – edycja działa bez niego */ }
        }
        val soft = (accent and 0x00FFFFFF) or 0x40000000
        val strong = (accent and 0x00FFFFFF) or 0x66000000
        for (p in pieces) {
            if (p.end <= p.start) continue
            when (p.kind) {
                BlockSyntax.Kind.FIELD, BlockSyntax.Kind.FINAL, BlockSyntax.Kind.OPEN, BlockSyntax.Kind.CLOSE -> {
                    text.setSpan(Mark(soft), p.start, p.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    text.setSpan(Bold(), p.start, p.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                BlockSyntax.Kind.VARIABLE -> {
                    text.setSpan(Mark(strong), p.start, p.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    text.setSpan(Under(), p.start, p.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                BlockSyntax.Kind.ESCAPE -> text.setSpan(Bold(), p.start, p.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                BlockSyntax.Kind.UNCLOSED, BlockSyntax.Kind.NESTED, BlockSyntax.Kind.BAD_INDEX ->
                    text.setSpan(Mark(error), p.start, p.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        for (r in ranges) if (r[1] > r[0] && r[1] <= text.length) text.setSpan(Mark(soft), r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        for (i in issues) {
            if (i.end > i.start && i.end <= text.length) text.setSpan(Mark(error), i.start, i.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}
