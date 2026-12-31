package com.code.ide.util

import java.nio.file.Paths

/** Sprawdzanie ścieżek: czy ścieżka leży w katalogu (UriBridge, AppStorageFileSystem). */
object PathGuard {
    /** Czy [path] leży w [root] (porównanie składników ścieżki po normalizacji „.”/„..”, nie prefiksu tekstu). */
    @JvmStatic
    fun contains(path: String, root: String): Boolean = Paths.get(path).normalize().startsWith(Paths.get(root).normalize())
}
