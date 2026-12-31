package com.code.ide.files

import android.app.ActivityManager
import android.content.Context
import java.io.File
import java.nio.file.Files

/**
 * STOR3: zajętość pamięci aplikacji i jej czyszczenie (Ustawienia → Pamięć i foldery).
 * Pamięć podręczna = cache/ (wewnętrzna i zewnętrzna). Czyszczenie pomija kopie plików otwartych z innych aplikacji, które są
 * w kartach (cache/uri_docs/<hash>/…), i pobierane właśnie wydanie (cache/update); dowiązania symboliczne nie są śledzone.
 */
object AppSpace {
    /** Ścieżki plików otwartych kart (ustawiane przy pauzie edytora); null = edytor nie działał w tym procesie. */
    @Volatile
    @JvmStatic
    var openFiles: Set<String>? = null

    /** Rozmiar katalogu w bajtach (bez śledzenia dowiązań). */
    @JvmStatic
    fun size(f: File?): Long {
        if (f == null || Files.isSymbolicLink(f.toPath())) return 0
        if (!f.isDirectory) return f.length()
        return f.listFiles()?.sumOf { size(it) } ?: 0
    }

    fun cacheDirs(c: Context): List<File> = listOfNotNull(c.cacheDir, c.externalCacheDir)

    fun cacheSize(c: Context): Long = cacheDirs(c).sumOf { size(it) }

    /** Wszystkie dane aplikacji: katalog danych (files, shared_prefs, cache, …) i katalogi zewnętrzne aplikacji. */
    fun dataSize(c: Context): Long =
        size(File(c.applicationInfo.dataDir)) + size(c.getExternalFilesDir(null)) + size(c.externalCacheDir)

    /** Czyści pamięć podręczną ([installing]: bez pobranej aktualizacji); zwraca liczbę zwolnionych bajtów. Blokuje – poza głównym wątkiem. */
    fun clearCache(c: Context, installing: Boolean): Long = cacheDirs(c).sumOf { clear(it, openFiles, installing) }

    /**
     * Usuwa zawartość [root] poza: `update` (gdy [installing]), w `uri_docs` – folderami z plikiem z [open]
     * (przy [open] == null cały `uri_docs` zostaje: nie wiadomo, które kopie są w kartach). Zwraca zwolnione bajty.
     */
    @JvmStatic
    fun clear(root: File, open: Set<String>?, installing: Boolean): Long {
        var freed = 0L
        for (f in root.listFiles().orEmpty()) {
            when {
                f.name == "update" && installing -> continue
                f.name == "uri_docs" && f.isDirectory && !Files.isSymbolicLink(f.toPath()) -> {
                    if (open == null) continue
                    for (doc in f.listFiles().orEmpty()) {
                        val inUse = doc.listFiles().orEmpty().any { it.absolutePath in open }
                        if (!inUse) freed += delete(doc)
                    }
                }
                else -> freed += delete(f)
            }
        }
        return freed
    }

    /** Usuwa plik albo folder; w dowiązania nie wchodzi (`File.deleteRecursively` by weszło). Zwraca zwolnione bajty. */
    @JvmStatic
    fun delete(f: File): Long {
        if (Files.isSymbolicLink(f.toPath())) { f.delete(); return 0 }
        var freed = 0L
        if (f.isDirectory) for (child in f.listFiles().orEmpty()) freed += delete(child)
        val len = if (f.isDirectory) 0 else f.length()
        if (f.delete()) freed += len
        return freed
    }

    /** Usuwa wszystkie dane aplikacji (system kończy proces). False, gdy system odmówił. */
    fun clearAll(c: Context): Boolean =
        (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).clearApplicationUserData()
}
