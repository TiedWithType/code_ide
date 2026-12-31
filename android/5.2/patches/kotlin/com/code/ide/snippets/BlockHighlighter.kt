package com.code.ide.snippets

import android.content.Context
import android.graphics.Typeface
import android.text.Spannable
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import com.code.ide.syntax.ModeProvider
import com.code.ide.syntax.SyntaxEngine
import com.code.ide.syntax.SyntaxPreview
import com.code.ide.syntax.TokenMarker
import com.code.ide.theme.Theme
import com.code.ide.theme.ThemeIO
import com.code.ide.theme.ThemeJson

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

    private fun lum(c: Int): Double {
        fun ch(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4) }
        return 0.2126 * ch((c shr 16) and 0xFF) + 0.7152 * ch((c shr 8) and 0xFF) + 0.0722 * ch(c and 0xFF)
    }

    /** Kontrast WCAG dwóch nieprzezroczystych barw (1..21). */
    @JvmStatic
    fun contrast(a: Int, b: Int): Double {
        val x = lum(a); val y = lum(b)
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }

    /** Tło [bg] z nałożonym [over] (ARGB, z alfą). */
    @JvmStatic
    fun blend(bg: Int, over: Int): Int {
        val a = (over ushr 24) / 255.0
        fun mix(s: Int) = Math.round(((over shr s) and 0xFF) * a + ((bg shr s) and 0xFF) * (1 - a)).toInt()
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    /** Barwa tekstu pola czytelna na tle pola: dotychczasowa, a gdy kontrast < 3,5 (np. komentarz na akcencie) biel lub czerń. */
    @JvmStatic
    fun readable(fg: Int, bg: Int, mark: Int): Int {
        val under = blend(bg or (0xFF shl 24), mark)
        if (contrast(fg or (0xFF shl 24), under) >= 3.5) return fg
        return if (contrast(0xFFFFFFFF.toInt(), under) >= contrast(0xFF000000.toInt(), under)) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    }

    private val markers = HashMap<String, TokenMarker?>()
    private var markersAt = -1

    /** Znacznik składni dla języka snippetu (małe litery jak w menu; „*” i nieznany → null). */
    @Synchronized
    fun marker(context: Context, language: String?): TokenMarker? {
        if (language.isNullOrEmpty() || language == SnippetData.ALL) return null
        if (markersAt != ModeProvider.instance.generation) { markers.clear(); markersAt = ModeProvider.instance.generation }
        return markers.getOrPut(language) {
            try {
                SyntaxEngine.ready(context)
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
              issues: List<BlockSyntax.Issue>, accent: Int, error: Int, fields: Boolean = true, ranges: List<IntArray> = emptyList(), varRanges: List<IntArray> = emptyList()) {
        for (s in text.getSpans(0, text.length, CodeSpan::class.java)) text.removeSpan(s)
        if (text.isEmpty() || text.length > MAX_CHARS) return
        val src = text.toString()
        val pieces = if (fields) BlockSyntax.scan(src, vars) else emptyList()
        marker(context, language)?.let { m ->
            try {
                for ((id, from, to) in SyntaxPreview.spans(m, BlockSyntax.mask(src, pieces))) {
                    if (id in 1 until ThemeJson.SLOTS && to > from) text.setSpan(Color(theme.getColor(id)), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            } catch (e: Exception) { /* kolorowanie jest dodatkiem – edycja działa bez niego */ }
        }
        val soft = (accent and 0x00FFFFFF) or 0x40000000
        val strong = (accent and 0x00FFFFFF) or 0x66000000
        // tekst pola zachowuje barwę składni, ale musi być czytelny na tle pola (np. pole w komentarzu)
        fun legible(from: Int, to: Int, mark: Int) {
            val base = text.getSpans(from, from + 1, Color::class.java).lastOrNull()?.foregroundColor ?: theme.getColor(0)
            val fixed = readable(base, theme.getBackground(), mark)
            if (fixed != base) text.setSpan(Color(fixed), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        for (p in pieces) {
            if (p.end <= p.start) continue
            when (p.kind) {
                BlockSyntax.Kind.FIELD, BlockSyntax.Kind.FINAL, BlockSyntax.Kind.OPEN, BlockSyntax.Kind.CLOSE -> {
                    text.setSpan(Mark(soft), p.start, p.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    text.setSpan(Bold(), p.start, p.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    legible(p.start, p.end, soft)
                }
                BlockSyntax.Kind.VARIABLE -> {
                    text.setSpan(Mark(strong), p.start, p.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    legible(p.start, p.end, strong)
                    text.setSpan(Under(), p.start, p.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                BlockSyntax.Kind.ESCAPE -> text.setSpan(Bold(), p.start, p.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                BlockSyntax.Kind.UNCLOSED, BlockSyntax.Kind.NESTED, BlockSyntax.Kind.BAD_INDEX ->
                    text.setSpan(Mark(error), p.start, p.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        for (r in ranges) if (r[1] > r[0] && r[1] <= text.length) {
            text.setSpan(Mark(soft), r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(Bold(), r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)   // jak pola ${…} w treści
            legible(r[0], r[1], soft)
        }
        for (r in varRanges) if (r[1] > r[0] && r[1] <= text.length) {
            text.setSpan(Mark(strong), r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            legible(r[0], r[1], strong)
            text.setSpan(Under(), r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        for (i in issues) {
            if (i.end > i.start && i.end <= text.length) text.setSpan(Mark(error), i.start, i.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}
