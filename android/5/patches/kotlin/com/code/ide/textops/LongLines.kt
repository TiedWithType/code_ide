package com.code.ide.textops

import com.code.ide.syntax.Segment
import com.code.ide.syntax.TokenHandler
import com.code.ide.syntax.TokenMarker

/**
 * Bardzo długie linie (np. zminifikowany JSON w jednej linii) nie są kolorowane. Każdy token to jeden span,
 * a każdy span dodany do tekstu w edytorze przelicza układ całego akapitu – przy linii z milionami znaków
 * dawało to setki tysięcy przeliczeń i zawieszenie aplikacji. Kontekst składni przechodzi dalej bez zmian.
 */
object LongLines {
    const val MAX_HIGHLIGHT = 10_000
    /** LONG2: dłuższe linie (np. zminifikowany JS) – kolorowany tylko widoczny fragment ± [MARGIN], najwyżej [MAX_SPANS] spanów. */
    const val MAX_TOKENIZE = 2_000_000
    const val MARGIN = 3_000
    const val MAX_SPANS = 3_000

    /** Zakres (bezwzględny) do pokolorowania w długiej linii [lineStart, lineStart+length) albo null (poza widokiem / za długa). */
    @JvmStatic
    fun window(lineStart: Int, length: Int, focusFrom: Int, focusTo: Int): IntRange? {
        if (length > MAX_TOKENIZE || focusFrom < 0 || focusTo < focusFrom) return null
        val lineEnd = lineStart + length
        if (focusTo < lineStart - MARGIN || focusFrom > lineEnd + MARGIN) return null
        val from = maxOf(lineStart, focusFrom - MARGIN)
        val to = minOf(lineEnd, focusTo + MARGIN)
        return if (from < to) from until to else null
    }

    @JvmStatic
    fun markTokens(marker: TokenMarker, context: TokenMarker.LineContext?, handler: TokenHandler, line: Segment): TokenMarker.LineContext? =
        if (line.count > MAX_HIGHLIGHT) context else marker.markTokens(context, handler, line)
}
