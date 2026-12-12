package com.aor.droidedit.fs.implementation.recent

import android.content.Context
import android.preference.PreferenceManager
import android.util.Log
import com.aor.droidedit.fs.implementation.FSElement
import com.aor.droidedit.fs.implementation.FSFile
import com.aor.droidedit.fs.implementation.FSFolder
import com.aor.droidedit.fs.implementation.FileSystem
import com.aor.droidedit.fs.tasks.listeners.DownloadListener
import com.aor.droidedit.fs.tasks.listeners.UploadListener
import com.aor.droidedit.lib.R
import com.code.ide.compat.B64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

class RecentFolder(lastModified: Long) : FSFolder(lastModified) {
    override fun getName(): String = "Recent"
    override fun getPath(): String = "/"

    companion object {
        private const val serialVersionUID = -2586798769975536026L
    }
}

/**
 * Recently opened files: preferences "recent.0".."recent.9" hold B64 of the serialized FSFile (newest first).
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
        load(context).map { it.second }.filter { it.fileSystem !is RecentFileSystem }.onEach { it.isDownloaded = false }

    companion object {
        private const val serialVersionUID = -620473270336815408L
        private const val TAG = "DroidEdit"
        const val MAX = 10
        private fun key(i: Int) = "recent.$i"

        /** Stored entries that still deserialize: (stored value, file). */
        private fun load(context: Context): List<Pair<String, FSFile>> {
            @Suppress("DEPRECATION")
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val out = ArrayList<Pair<String, FSFile>>()
            for (i in 0 until MAX) {
                val value = prefs.getString(key(i), null) ?: continue
                try {
                    val file = ObjectInputStream(ByteArrayInputStream(B64.decode(value))).use { it.readObject() } as FSFile
                    out.add(value to file)
                } catch (e: Exception) {
                    Log.e(TAG, "recent entry $i", e)
                }
            }
            return out
        }

        /** Puts [file] first; drops older entries with the same working copy and entries that no longer load. */
        @JvmStatic
        fun addToRecentFiles(file: FSFile, context: Context) {
            try {
                val bytes = ByteArrayOutputStream()
                ObjectOutputStream(bytes).use { it.writeObject(file) }
                val list = ArrayList<String>(MAX)
                list.add(B64.encodeBytes(bytes.toByteArray()))
                load(context).filter { it.second.localPath != file.localPath }.mapTo(list) { it.first }
                @Suppress("DEPRECATION")
                val edit = PreferenceManager.getDefaultSharedPreferences(context).edit()
                for (i in 0 until MAX) edit.remove(key(i))
                list.take(MAX).forEachIndexed { i, v -> edit.putString(key(i), v) }
                edit.apply()
            } catch (e: Exception) {
                Log.e(TAG, "addToRecentFiles", e)
            }
        }
    }
}
