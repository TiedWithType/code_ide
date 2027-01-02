package com.code.ide.files

import android.content.Context

/**
 * Listowanie folderu wspólne dla szuflady (LeftDrawerManager) i okna plików (FileActivity) – AUD1-5:
 * zadanie w tle, zapamiętanie ostatniego folderu (niepusta lista) lub zapomnienie po błędzie, wynik tylko
 * ostatniego żądania (szybkie przełączanie folderów albo źródeł nie pokaże spóźnionej, starej listy).
 */
class FolderLister(private val context: Context, private val alive: () -> Boolean = { true }) {
    private var token = 0

    fun list(fs: FileSystem, folder: FSFolder, done: (List<FSElement>) -> Unit, failed: () -> Unit) {
        val t = ++token
        FilesEngine.files(context, fs, folder) { files ->
            if (files == null) fs.forgetLastFolder(context)
            if (!alive() || t != token) return@files
            if (files == null) return@files failed()
            done(files)
            if (files.isNotEmpty()) fs.saveLastFolder(context, folder)
        }
    }

    /** Ponowne wczytanie pokazywanego folderu: bez komunikatów i próśb o dostęp; null = nieudane. */
    fun refresh(fs: FileSystem, folder: FSFolder, result: (List<FSElement>?) -> Unit) {
        val t = ++token
        FilesEngine.run("refresh", { fs.getFiles(context, folder).also(fs::sortFiles).also(FileKinds::prepare) }) { if (alive() && t == token) result(it.getOrNull()) }
    }

    /** Wynik trwającego listowania zostanie pominięty. */
    fun cancel() { token++ }
}
