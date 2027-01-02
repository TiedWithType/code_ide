package com.code.ide.text

/**
 * BUF3: blokowe odczytywanie znaków z tekstów bufora (String, StringBuilder, ChunkedCharSequence, PieceTable,
 * PieceTableEditable) bez wywołania charAt na każdy znak (w PieceTable każde charAt jest synchronizowane).
 */
internal object Chars {
    fun blockCopy(cs: CharSequence): Boolean =
        cs is String || cs is java.lang.StringBuilder || cs is ChunkedCharSequence || cs is PieceTable || cs is PieceTableEditable

    /** Znaki `[start, end)` z [cs] do [dst] od [at]; dla innych typów – charAt. */
    fun get(cs: CharSequence, start: Int, end: Int, dst: CharArray, at: Int = 0) {
        when (cs) {
            is String -> cs.toCharArray(dst, at, start, end)
            is java.lang.StringBuilder -> cs.toCharArray(dst, at, start, end)
            is ChunkedCharSequence -> cs.copy(start, end, dst, at)
            is PieceTable -> cs.copy(start, end, dst, at)
            is PieceTableEditable -> cs.copy(start, end, dst, at)
            else -> for (i in start until end) dst[at + i - start] = cs[i]
        }
    }

    /**
     * AUD-E: odczyt tekstu oknem 8 Ki znaków (get/startsWith/indexOf/lastIndexOf) zamiast toString() całego bufora
     * (do 1 MiB) przy akcjach klawiatury; okno przesuwa się w obie strony z zapasem [AHEAD] na porównania.
     */
    class Reader(private val cs: CharSequence) {
        val length = cs.length
        private val buf = CharArray(8192)
        private var from = 0
        private var to = 0

        operator fun get(i: Int): Char {
            if (i < from || i >= to) {
                from = if (i < from) maxOf(0, i - (buf.size - AHEAD)) else maxOf(0, i - AHEAD)
                to = minOf(length, from + buf.size)
                get(cs, from, to, buf)
            }
            return buf[i - from]
        }

        fun startsWith(s: String, at: Int, ignoreCase: Boolean = false): Boolean {
            if (at < 0 || at + s.length > length) return false
            for (k in s.indices) if (!this[at + k].equals(s[k], ignoreCase)) return false
            return true
        }

        fun indexOf(s: String, start: Int): Int {
            var i = maxOf(0, start)
            while (i + s.length <= length) { if (startsWith(s, i)) return i; i++ }
            return -1
        }

        /** Ostatnie wystąpienie [s] kończące się najpóźniej w [end]. */
        fun lastIndexOf(s: String, end: Int, ignoreCase: Boolean = false): Int {
            var i = minOf(end, length) - s.length
            while (i >= 0) { if (startsWith(s, i, ignoreCase)) return i; i-- }
            return -1
        }

        fun substring(start: Int, end: Int): String = StringBuilder(end - start).also { b -> for (i in start until end) b.append(this[i]) }.toString()

        private companion object { const val AHEAD = 64 }
    }
}
