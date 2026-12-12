package com.code.ide.compat

import com.aor.droidedit.highlighting.base.Segment
import com.aor.droidedit.highlighting.syntax.TokenHandler
import com.aor.droidedit.highlighting.syntax.TokenMarker

/**
 * Bardzo długie linie (np. zminifikowany JSON w jednej linii) nie są kolorowane. Każdy token to jeden span,
 * a każdy span dodany do tekstu w edytorze przelicza układ całego akapitu – przy linii z milionami znaków
 * dawało to setki tysięcy przeliczeń i zawieszenie aplikacji. Kontekst składni przechodzi dalej bez zmian.
 */
object LongLines {
    const val MAX_HIGHLIGHT = 10_000

    @JvmStatic
    fun markTokens(marker: TokenMarker, context: TokenMarker.LineContext?, handler: TokenHandler, line: Segment): TokenMarker.LineContext? =
        if (line.count > MAX_HIGHLIGHT) context else marker.markTokens(context, handler, line)
}
