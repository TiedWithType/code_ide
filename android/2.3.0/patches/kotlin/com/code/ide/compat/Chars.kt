package com.code.ide.compat

/**
 * BUF3: blokowe odczytywanie znaków z tekstów bufora (String, StringBuilder, ChunkedCharSequence, PieceTable,
 * PieceTableEditable) bez wywołania charAt na każdy znak (w PieceTable każde charAt jest synchronizowane).
 */
internal object Chars {
    fun blockCopy(cs: CharSequence): Boolean =
        cs is String || cs is java.lang.StringBuilder || cs is ChunkedCharSequence || cs is PieceTable || cs is PieceTableEditable

    /** Znaki `[start, end)` z [cs] do [dst] od 0; dla innych typów – charAt. */
    fun get(cs: CharSequence, start: Int, end: Int, dst: CharArray) {
        when (cs) {
            is String -> cs.toCharArray(dst, 0, start, end)
            is java.lang.StringBuilder -> cs.getChars(start, end, dst, 0)
            is ChunkedCharSequence -> cs.getChars(start, end, dst, 0)
            is PieceTable -> cs.getChars(start, end, dst, 0)
            is PieceTableEditable -> cs.getChars(start, end, dst, 0)
            else -> for (i in start until end) dst[i - start] = cs[i]
        }
    }
}
