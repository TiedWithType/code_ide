// These objects are Java-serialized in tabs.dat (open tabs): class names, field names/types and
// serialVersionUID must stay stable between 2.x releases (tools/serial_compat.sh).
package com.code.ide.fs.implementation

import com.code.ide.util.AppLog
import android.content.Context
import com.code.ide.document.DocumentIo
import com.code.ide.fs.tasks.listeners.DownloadListener
import com.code.ide.fs.tasks.listeners.UploadListener
import com.code.ide.util.B64
import com.code.ide.storage.FileSystems
import java.io.File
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

    /** Nazwa ikony ([com.code.ide.ui.Icons]). */
    abstract fun getIcon(): String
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
    override fun getIcon(): String = "file"

    companion object {
        private const val serialVersionUID = -2473518798268553934L
    }
}

abstract class FSFolder(lastModified: Long) : FSElement(lastModified) {
    open fun getDisplayPath(): String = getPath()
    override fun getIcon(): String = "folder"
    override fun getSize(): String = ""

    companion object {
        private const val serialVersionUID = -4046607524651487039L
    }
}

abstract class FileSystem : Serializable {
    enum class INIT { FAILED, SUCCESS, WAIT }

    abstract fun getUID(): String
    /** Nazwa ikony ([com.code.ide.ui.Icons]). */
    abstract fun getIcon(): String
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

    /** Treść pliku prosto z miejsca, bez kopii roboczej (szukanie w folderze); null = nie da się. Wątek tła. */
    open fun read(context: Context, file: FSFile): java.io.InputStream? = null

    /** Usuwa plik albo folder z zawartością; true tylko, gdy nic nie zostało. Pozycja „..” nigdy nie jest usuwana. Wątek tła. */
    open fun delete(context: Context, item: FSElement): Boolean = false

    /** Nowa nazwa w tym samym folderze; null = nieudane, [java.nio.file.FileAlreadyExistsException] = nazwa zajęta. Wątek tła. */
    open fun rename(context: Context, item: FSElement, name: String): FSElement? = null

    /** Przeniesienie ([move]) albo kopia do folderu [to] tego samego miejsca; nic nie nadpisuje: jak [rename], a kopia dostaje wolną nazwę ([freeName]). */
    open fun transfer(context: Context, item: FSElement, to: FSFolder, move: Boolean): FSElement? = null

    /** Plik karty [file], który był w [old] (albo nim był), po przeniesieniu do [new]; null = nie znaleziono. Wątek tła. */
    fun relocated(context: Context, old: FSElement, new: FSElement, file: FSFile): FSFile? {
        val found = if (old !is FSFolder) new as? FSFile else {
            val path = file.getPath().removePrefix(old.getPath().trimEnd('/') + "/").split('/')
            var dir = new as? FSFolder
            for (name in path.dropLast(1)) dir = dir?.let { d -> getFiles(context, d).firstOrNull { it is FSFolder && it.getName() == name } as? FSFolder }
            dir?.let { d -> getFiles(context, d).firstOrNull { it is FSFile && it.getName() == path.last() } as? FSFile }
        } ?: return null
        found.fileSystem = this
        updateLocalPath(context, found)
        found.lastModified = lastModified(context, found)
        found.isDownloaded = file.isDownloaded
        file.localPath?.let { File(it) }?.takeIf { it.exists() }?.copyTo(File(found.localPath!!), true)
        return found
    }

    /** Czy [file] to [item] albo leży w folderze [item]; dostawca dokumentów rozróżnia też pliki o tej samej nazwie. */
    open fun covers(item: FSElement, file: FSFile): Boolean = inPath(item, file)

    /** Czy pliku karty już nie ma. Wątek tła. */
    open fun missing(context: Context, file: FSFile): Boolean = !fileExists(context, file)

    /** Jak [covers], ale tylko według ścieżki (oba z tego systemu plików). */
    fun inPath(item: FSElement, file: FSFile): Boolean =
        (file.fileSystem?.getUID() ?: "LOCAL") == getUID() &&
            (file.getPath() == item.getPath() || item is FSFolder && file.getPath().startsWith(item.getPath().trimEnd('/') + "/"))

    open fun canCreateFolders(): Boolean = true
    open fun hasDefaultFolder(): Boolean = true

    private fun lastFolderName(): String = "last_folder_" + B64.encodeBytes(getUID().toByteArray()).replace('/', '_')

    /** Last folder of this file system: "<name>.json" (FsJson) in the app's files. */
    open fun getLastFolder(context: Context): FSFolder? {
        val app = context.applicationContext
        val json = app.getFileStreamPath(lastFolderName() + ".json")
        if (!json.exists()) return null
        return try {
            FsJson.decode(JSONObject(json.readText()), FsJson.resolver(app)) as? FSFolder
        } catch (e: Exception) {
            null
        }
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
            AppLog.w(TAG, "saveLastFolder", e)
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
        internal const val TAG = "CodeIDE"

        /** Wolna nazwa kopii: „a.txt” → „a (1).txt”, folder „v1.2” → „v1.2 (1)”. */
        fun freeName(name: String, folder: Boolean, taken: (String) -> Boolean): String {
            if (!taken(name)) return name
            val dot = if (folder) -1 else name.lastIndexOf('.')
            val base = if (dot > 0) name.substring(0, dot) else name
            return generateSequence(1) { it + 1 }.map { base + " ($it)" + name.substring(base.length) }.first { !taken(it) }
        }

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
