package com.code.ide.files

import android.content.Context
import com.code.ide.fs.implementation.FSElement
import com.code.ide.fs.implementation.FSFolder
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.tasks.FsTask
import com.code.ide.fs.tasks.ListFilesTask
import com.code.ide.fs.tasks.listeners.FileListingListener

/**
 * Listowanie folderu wspólne dla szuflady (LeftDrawerManager) i okna plików (FileActivity) – AUD1-5:
 * zadanie w tle, zapamiętanie ostatniego folderu (niepusta lista) lub zapomnienie po błędzie, wynik tylko
 * ostatniego żądania (szybkie przełączanie folderów albo źródeł nie pokaże spóźnionej, starej listy).
 */
class FolderLister(private val context: Context, private val alive: () -> Boolean = { true }) {
    private var token = 0

    fun list(fs: FileSystem, folder: FSFolder, done: (List<FSElement>) -> Unit, failed: () -> Unit) {
        val t = ++token
        ListFilesTask(context, fs, folder, object : FileListingListener {
            override fun listingComplete(files: List<FSElement>) {
                if (!alive() || t != token) return
                done(files)
                if (files.isNotEmpty()) fs.saveLastFolder(context, folder)
            }

            override fun listingFailed() {
                fs.forgetLastFolder(context)
                if (!alive() || t != token) return
                failed()
            }
        }).execute()
    }

    /** Ponowne wczytanie pokazywanego folderu: bez komunikatów i próśb o dostęp; null = nieudane. */
    fun refresh(fs: FileSystem, folder: FSFolder, result: (List<FSElement>?) -> Unit) {
        val t = ++token
        object : FsTask<List<FSElement>?>() {
            override fun doInBackground() = try { fs.getFiles(context, folder).also(fs::sortFiles) } catch (_: Exception) { null }
            override fun onPostExecute(r: List<FSElement>?) { if (alive() && t == token) result(r) }
        }.execute()
    }

    /** Wynik trwającego listowania zostanie pominięty. */
    fun cancel() { token++ }
}
