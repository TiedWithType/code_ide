// Port of com.aor.droidedit.fs.implementation (M2). These objects are Java-serialized in droidedit.tmp (open tabs),
// in preferences "recent.N" and in "last_folder_*" files: class names, field names/types and serialVersionUID
// must stay as in 1.0.0 (checked by the host test SerialCompat).
package com.aor.droidedit.fs.implementation

import android.content.Context
import android.util.Log
import com.aor.droidedit.document.DocumentIo
import com.aor.droidedit.fs.exception.FSException
import com.aor.droidedit.fs.tasks.listeners.DownloadListener
import com.aor.droidedit.fs.tasks.listeners.UploadListener
import com.aor.droidedit.lib.R
import com.code.ide.compat.B64
import com.code.ide.storage.FileSystems
import java.io.File
import java.io.ObjectInputStream
import java.io.FileInputStream
import java.io.Serializable
import org.json.JSONObject
import java.security.MessageDigest
import java.text.DateFormat
import java.util.Date

abstract class FSElement(private var mLastModified: Long) : Serializable {
    private var mFileSystem: FileSystem? = null

    var fileSystem: FileSystem?
        get() = mFileSystem
        set(value) { mFileSystem = value }

    var lastModified: Long
        get() = mLastModified
        set(value) { mLastModified = value }

    open fun getLastModified(format: DateFormat): String =
        if (mLastModified == -1L) "" else format.format(Date(mLastModified))

    abstract fun getIcon(): Int
    abstract fun getName(): String
    abstract fun getPath(): String
    abstract fun getSize(): String

    companion object {
        private const val serialVersionUID = -747849275731442819L
    }
}

abstract class FSFile(lastModified: Long) : FSElement(lastModified) {
    private var mDownloaded = false
    private var mLocalPath: String? = null

    var isDownloaded: Boolean
        get() = mDownloaded
        set(value) { mDownloaded = value }

    var localPath: String?
        get() = mLocalPath
        set(value) { mLocalPath = value }

    open fun getDisplayPath(): String = getPath()
    override fun getIcon(): Int = R.drawable.file

    companion object {
        private const val serialVersionUID = -2473518798268553934L
    }
}

abstract class FSFolder(lastModified: Long) : FSElement(lastModified) {
    open fun getDisplayPath(): String = getPath()
    override fun getIcon(): Int = R.drawable.folder
    override fun getSize(): String = ""

    companion object {
        private const val serialVersionUID = -4046607524651487039L
    }
}

abstract class FileSystem : Serializable {
    private var mInitializationCanceled = false

    enum class INIT { FAILED, SUCCESS, WAIT, CANCELED }

    abstract fun getUID(): String
    abstract fun getIcon(): Int
    abstract fun getDefaultFolder(): FSFolder
    abstract fun getFiles(context: Context, folder: FSFolder): List<FSElement>
    abstract fun createFile(folder: FSFolder, name: String): FSFile?
    abstract fun createFolder(context: Context, folder: FSFolder, name: String): FSFolder?
    abstract fun download(context: Context, file: FSFile, listener: DownloadListener?)
    abstract fun upload(context: Context, file: FSFile, listener: UploadListener?)
    abstract fun fileExists(context: Context, file: FSFile): Boolean
    abstract fun lastModified(context: Context, file: FSFile): Long
    abstract fun initialize(context: Context, start: Boolean): INIT
    abstract fun isInitialized(context: Context): Boolean
    abstract fun unlink(context: Context)

    open fun canCreateFolders(): Boolean = true
    open fun hasDefaultFolder(): Boolean = true

    fun cancelInitialization() {
        mInitializationCanceled = true
    }

    fun isInitializationCanceled(): Boolean = mInitializationCanceled

    private fun lastFolderName(): String = "last_folder_" + B64.encodeBytes(getUID().toByteArray()).replace('/', '_')

    /** 2.0.0: "<name>.json" (FsJson); the 1.0.0 serialized file "<name>" is converted on first read. */
    open fun getLastFolder(context: Context): FSFolder? {
        val app = context.applicationContext
        val json = app.getFileStreamPath(lastFolderName() + ".json")
        if (json.exists()) return try {
            FsJson.decode(JSONObject(json.readText()), FsJson.resolver(app)) as? FSFolder
        } catch (e: Exception) {
            null
        }
        val legacy = app.getFileStreamPath(lastFolderName())
        if (!legacy.exists()) return null
        val folder = try {
            ObjectInputStream(FileInputStream(legacy)).use { it.readObject() as? FSFolder }
        } catch (e: Exception) {
            null
        }
        saveLastFolder(app, folder)
        return folder
    }

    fun saveLastFolder(context: Context, folder: FSFolder?) {
        val app = context.applicationContext
        try {
            val json = app.getFileStreamPath(lastFolderName() + ".json")
            val o = FsJson.encode(folder)
            if (o == null) json.delete()
            else DocumentIo.writeAtomically(json) { it.write(o.toString().toByteArray()) }
            app.deleteFile(lastFolderName())
        } catch (e: Exception) {
            Log.w(TAG, "saveLastFolder", e)
        }
    }

    fun forgetLastFolder(context: Context) {
        context.deleteFile(lastFolderName())
        context.deleteFile(lastFolderName() + ".json")
    }

    /** Name of the local working copy: MD5 of "UID://path" in hex + ".tmp". */
    fun getLocalPath(context: Context?, file: FSFile): String = try {
        MessageDigest.getInstance("MD5").digest((getUID() + "://" + file.getPath()).toByteArray())
            .joinToString("", postfix = ".tmp") { "%02x".format(it.toInt() and 0xff) }
    } catch (e: Exception) {
        "HASHFAIL"
    }

    fun updateLocalPath(context: Context, file: FSFile?) {
        if (file != null) file.localPath = File(context.filesDir, getLocalPath(context, file)).absolutePath
    }

    /** Folders first, then by name ignoring case. */
    fun sortFiles(files: List<FSElement>) {
        java.util.Collections.sort(files, ORDER)
    }

    companion object {
        private const val serialVersionUID = 6368253508473950325L
        internal const val TAG = "DroidEdit"

        private val ORDER = Comparator<FSElement> { a, b ->
            when {
                a is FSFolder && b is FSFile -> -1
                a is FSFile && b is FSFolder -> 1
                else -> a.getName().compareTo(b.getName(), ignoreCase = true)
            }
        }

        @JvmStatic
        fun getFileSystems(context: Context): List<FileSystem> = FileSystems.list(context)
    }
}
