package com.code.ide.document

/**
 * EOL1: końce linii pliku. W pamięci jest zawsze LF; licznik wypełnia odczyt ([LargeFileGuard.readSequence]),
 * a zapis oddaje te, które w pliku przeważają.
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
        const val WINDOWS = "windows"
        const val MAC = "mac"
        const val LINUX = "linux"
    }
}
