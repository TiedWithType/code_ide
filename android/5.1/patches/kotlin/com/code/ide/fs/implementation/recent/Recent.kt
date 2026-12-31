package com.code.ide.fs.implementation.recent

import com.code.ide.util.AppLog
import android.content.Context
import com.code.ide.fs.implementation.FSElement
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FSFolder
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.FsJson
import com.code.ide.fs.tasks.listeners.DownloadListener
import com.code.ide.fs.tasks.listeners.UploadListener
import com.code.ide.util.Prefs

class RecentFolder(lastModified: Long) : FSFolder(lastModified) {
    override fun getName(): String = "Recent"
    override fun getPath(): String = "/"

    companion object {
        private const val serialVersionUID = -2586798769975536026L
    }
}

/**
 * Recently opened files (newest first), stored in the preference "recent.json" (FsJson list).
 * Operations are delegated to each file's own file system.
 */
class RecentFileSystem : FileSystem() {
    override fun getUID(): String = "RECENT"
    override fun getIcon(): String = "recent"
    override fun toString(): String = "Recent"
    override fun canCreateFolders(): Boolean = false
    override fun hasDefaultFolder(): Boolean = false
    override fun getDefaultFolder(): FSFolder = RecentFolder(0L)
    override fun initialize(context: Context, start: Boolean): INIT = INIT.SUCCESS
    override fun isInitialized(context: Context): Boolean = true
    override fun createFile(folder: FSFolder, name: String): FSFile? = null
    override fun createFolder(context: Context, folder: FSFolder, name: String): FSFolder? = null

    override fun download(context: Context, file: FSFile, listener: DownloadListener?) = owner(file).download(context, file, listener)
    override fun upload(context: Context, file: FSFile, listener: UploadListener?) = owner(file).upload(context, file, listener)
    override fun fileExists(context: Context, file: FSFile): Boolean = owner(file).fileExists(context, file)
    override fun lastModified(context: Context, file: FSFile): Long = owner(file).lastModified(context, file)

    private fun owner(file: FSFile): FileSystem = file.fileSystem ?: throw IllegalStateException("file without file system")

    override fun getFiles(context: Context, folder: FSFolder): List<FSElement> =
        load(context).filter { it.fileSystem !is RecentFileSystem }.onEach { it.isDownloaded = false }

    companion object {
        private const val serialVersionUID = -620473270336815408L
        private const val TAG = "CodeIDE"
        const val MAX = 10
        const val KEY = "recent.json"

        private fun prefs(context: Context) = Prefs.of(context)

        private fun load(context: Context): List<FSFile> {
            val prefs = prefs(context)
            val json = prefs.getString(KEY, null) ?: return emptyList()
            return FsJson.decodeList(json, FsJson.resolver(context)).filterIsInstance<FSFile>()
        }

        private fun store(context: Context, files: List<FSFile>) {
            val edit = prefs(context).edit()
            edit.putString(KEY, FsJson.encodeList(files.take(MAX)))
            edit.apply()
        }

        /** After a delete or move: [change] gives the new file, null drops the entry. */
        @JvmStatic
        @Synchronized
        fun update(context: Context, change: (FSFile) -> FSFile?) {
            val list = load(context)
            val left = list.mapNotNull(change)
            if (left != list) store(context, left)
        }

        /** Puts [file] first; drops older entries with the same working copy. */
        @JvmStatic
        @Synchronized   // AUD-D: równoległe dodania (wątek otwierania i UI) nie gubią wpisów
        fun addToRecentFiles(file: FSFile, context: Context) {
            try {
                val list = ArrayList<FSFile>(MAX)
                list.add(file)
                load(context).filterTo(list) { it.localPath != file.localPath }
                store(context, list)
            } catch (e: Exception) {
                AppLog.e(TAG, "addToRecentFiles", e)
            }
        }
    }
}
