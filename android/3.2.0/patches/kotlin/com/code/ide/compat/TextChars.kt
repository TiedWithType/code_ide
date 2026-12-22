package com.code.ide.compat

import android.text.GetChars

/** Kopiowanie znaków bloku tekstu: PieceTable i GetChars (SpannableStringBuilder, String) bez pętli po znakach. */
object TextChars {
    @JvmStatic
    fun copy(text: CharSequence, start: Int, end: Int, dst: CharArray, dstStart: Int = 0) {
        when (text) {
            is PieceTable -> text.getChars(start, end, dst, dstStart)
            is GetChars -> text.getChars(start, end, dst, dstStart)
            is String -> text.toCharArray(dst, dstStart, start, end)
            else -> for (i in start until end) dst[dstStart + i - start] = text[i]
        }
    }
}
