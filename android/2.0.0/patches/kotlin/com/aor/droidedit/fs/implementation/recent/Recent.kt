package com.aor.droidedit.fs.implementation.recent

import android.content.Context
import android.preference.PreferenceManager
import android.util.Log
import com.aor.droidedit.fs.implementation.FSElement
import com.aor.droidedit.fs.implementation.FSFile
import com.aor.droidedit.fs.implementation.FSFolder
import com.aor.droidedit.fs.implementation.FileSystem
import com.aor.droidedit.fs.implementation.FsJson
import com.aor.droidedit.fs.tasks.listeners.DownloadListener
import com.aor.droidedit.fs.tasks.listeners.UploadListener
import com.aor.droidedit.lib.R
import com.code.ide.compat.B64
import java.io.ByteArrayInputStream
import java.io.ObjectInputStream

class RecentFolder(lastModified: Long) : FSFolder(lastModified) {
    override fun getName(): String = "Recent"
    override fun getPath(): String = "/"

    companion object {
        private const val serialVersionUID = -2586798769975536026L
    }
}

/**
 * Recently opened files (newest first). 2.0.0: preference "recent.json" (FsJson list); 1.0.0 entries
 * "recent.0".."recent.9" (B64 of the serialized FSFile) are converted once and removed.
 * Operations are delegated to each file's own file system.
 */
class RecentFileSystem : FileSystem() {
    override fun getUID(): String = "RECENT"
    override fun getIcon(): Int = R.drawable.recent
    override fun toString(): String = "Recent"
    override fun canCreateFolders(): Boolean = false
    override fun hasDefaultFolder(): Boolean = false
    override fun getDefaultFolder(): FSFolder = RecentFolder(0L)
    override fun initialize(context: Context, start: Boolean): INIT = INIT.SUCCESS
    override fun isInitialized(context: Context): Boolean = true
    override fun unlink(context: Context) {}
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
        private const val TAG = "DroidEdit"
        const val MAX = 10
        const val KEY = "recent.json"
        private fun legacyKey(i: Int) = "recent.$i"

        @Suppress("DEPRECATION")
        private fun prefs(context: Context) = PreferenceManager.getDefaultSharedPreferences(context)

        /** 1.0.0 entries that still deserialize. */
        internal fun legacy(values: List<String?>): List<FSFile> = values.mapNotNull { value ->
            try {
                if (value == null) null
                else ObjectInputStream(ByteArrayInputStream(B64.decode(value))).use { it.readObject() } as FSFile
            } catch (e: Exception) {
                null   // damaged or from a removed class: dropped (1.0.0 logged and skipped it too)
            }
        }

        private fun load(context: Context): List<FSFile> {
            val prefs = prefs(context)
            val json = prefs.getString(KEY, null)
            if (json != null) return FsJson.decodeList(json, FsJson.resolver(context)).filterIsInstance<FSFile>()
            val old = legacy((0 until MAX).map { prefs.getString(legacyKey(it), null) })
            store(context, old)
            return old
        }

        private fun store(context: Context, files: List<FSFile>) {
            val edit = prefs(context).edit()
            for (i in 0 until MAX) edit.remove(legacyKey(i))
            edit.putString(KEY, FsJson.encodeList(files.take(MAX)))
            edit.apply()
        }

        /** Puts [file] first; drops older entries with the same working copy. */
        @JvmStatic
        fun addToRecentFiles(file: FSFile, context: Context) {
            try {
                val list = ArrayList<FSFile>(MAX)
                list.add(file)
                load(context).filterTo(list) { it.localPath != file.localPath }
                store(context, list)
            } catch (e: Exception) {
                Log.e(TAG, "addToRecentFiles", e)
            }
        }
    }
}
