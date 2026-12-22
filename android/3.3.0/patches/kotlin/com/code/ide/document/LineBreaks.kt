package com.code.ide.document

import java.io.File
import java.io.FileInputStream
import java.io.IOException

/**
 * EOL1: końce linii pliku. W pamięci jest zawsze LF; licznik wypełnia odczyt ([LargeFileGuard.readSequence]),
 * a zapis domyślnie („jak w pliku”) oddaje te, które w pliku przeważają.
 */
class LineBreaks {
    var lf = 0
    var crlf = 0
    var cr = 0

    /** Przeważające końce linii; remis i plik bez nich → LF. */
    fun dominant(): String = when {
        crlf > lf && crlf >= cr -> WINDOWS
        cr > lf -> MAC
        else -> LINUX
    }

    companion object {
        /** Wartości preferencji „lineBreak”. Zapisane w 2.x/3.x „linux” (dawna domyślna) działa jak [AUTO]. */
        const val PREF = "lineBreak"
        const val AUTO = "auto"
        const val LF = "lf"
        const val WINDOWS = "windows"
        const val MAC = "mac"
        const val LINUX = "linux"

        /** Końce linii do zapisu: wybór w Ustawieniach albo [own] – te z pliku. */
        fun resolve(pref: String?, own: () -> String?): String = when (pref) {
            LF -> LINUX
            WINDOWS, MAC -> pref
            else -> own() ?: LINUX
        }

        /** Końce linii istniejącego pliku (karty zapisane przed 3.3.0 ich nie pamiętają); null = pliku nie da się przeczytać. */
        fun of(file: File, charset: String): String? = try {
            LineBreaks().also { LargeFileGuard.readSequence(null, FileInputStream(file), file.length(), charset, false, it) }.dominant()
        } catch (e: IOException) { null }
    }
}
