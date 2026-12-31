package com.code.ide.textops

import com.code.ide.syntax.Segment
import com.code.ide.syntax.TokenHandler
import com.code.ide.syntax.TokenMarker

/** Bardzo długa linia (np. zminifikowany JSON) nie jest rozkładana na słowa do podpowiedzi; kontekst składni przechodzi dalej bez zmian. */
object LongLines {
    const val MAX = 10_000

    @JvmStatic
    fun markTokens(marker: TokenMarker, context: TokenMarker.LineContext?, handler: TokenHandler, line: Segment): TokenMarker.LineContext? =
        if (line.count > MAX) context else marker.markTokens(context, handler, line)
}
