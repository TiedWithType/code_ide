package com.code.ide.fs.implementation.local

import com.code.ide.util.AppLog
import android.content.Context
import android.os.Environment
import com.code.ide.files.Trash
import com.code.ide.fs.exception.FSException
import com.code.ide.fs.implementation.FSElement
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FSFolder
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.tasks.listeners.DownloadListener
import com.code.ide.fs.tasks.listeners.UploadListener
import com.code.ide.util.PathGuard
import com.code.ide.util.StringFormatter
import com.code.ide.ui.AppUi
import com.code.ide.storage.AppSpace
import com.code.ide.storage.StorageAccess
import com.code.ide.storage.UriBridge
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.text.DateFormat
import java.util.Date

open class LocalFile(private val mFile: File) : FSFile(mFile.lastModified()) {
    override fun getName(): String = mFile.name
    override fun getPath(): String = mFile.absolutePath
    override fun getSize(): String = StringFormatter.humanReadableByteCount(mFile.length(), true)

    companion object {
        private const val serialVersionUID = 1135022485266828508L
    }
}

/** [mName] overrides the shown name (".." for the parent entry). */
open class LocalFolder(private val mFile: File, private val mName: String?) : FSFolder(mFile.lastModified()) {
    constructor(file: File) : this(file, null)

    val file: File get() = mFile
    internal val shownName: String? get() = mName

    override fun getLastModified(format: DateFormat): String = format.format(Date(mFile.lastModified()))
    override fun getName(): String = mName ?: mFile.name
    override fun getPath(): String = mFile.absolutePath

    companion object {
        private const val serialVersionUID = 541415421367765076L
    }
}

/** Shared storage (all-files access). The working copy lives in the app's files dir (see FileSystem.updateLocalPath). */
open class LocalFileSystem : FileSystem() {
    override fun getUID(): String = "LOCAL"
    override fun getIcon(): String = "sd_card"
    override fun toString(): String = "Local"

    override fun initialize(context: Context, start: Boolean): INIT = when {
        StorageAccess.missing(context, this) == 0 -> INIT.SUCCESS
        start -> INIT.WAIT
        else -> INIT.FAILED
    }

    override fun isInitialized(context: Context): Boolean = StorageAccess.missing(context, this) == 0

    override fun getDefaultFolder(): FSFolder = LocalFolder(Environment.getExternalStorageDirectory())

    override fun getLastFolder(context: Context): FSFolder? {
        val last = super.getLastFolder(context)
        return if (last is LocalFolder && StorageAccess.readableDirectory(last.file)) last else getDefaultFolder()
    }

    @Throws(IOException::class)
    override fun getFiles(context: Context, folder: FSFolder): List<FSElement> {
        val dir = (folder as LocalFolder).file
        val files = dir.listFiles() ?: throw IOException(AppUi.text(context, "folder_unreadable", folder.getPath()))
        val list = ArrayList<FSElement>(files.size + 1)
        for (f in files) if (f.name != Trash.FOLDER) list.add(if (f.isDirectory) LocalFolder(f) else LocalFile(f))
        val parent = dir.parentFile
        if (parent != null && Environment.getExternalStorageDirectory() != dir && StorageAccess.readableDirectory(parent)) {
            list.add(LocalFolder(parent, ".."))
        }
        return list
    }

    /** Nazwa pliku/folderu: bez ścieżki (`/`, `\\`, `.`/`..`) i niepusta – nie wychodzi poza wybrany folder. */
    protected fun validName(name: String): String? {
        val n = name.trim()
        return if (n.isEmpty() || n == "." || n == ".." || n.any { it == '/' || it == '\\' || it == '\u0000' }) null else n
    }

    override fun createFile(folder: FSFolder, name: String): FSFile? =
        validName(name)?.let { LocalFile(File(folder.getPath(), it)) }

    override fun createFolder(context: Context, folder: FSFolder, name: String): FSFolder? {
        val n = validName(name) ?: return null
        val created = LocalFolder(File(folder.getPath(), n), n)
        return if (created.file.mkdir()) created else null
    }

    /** Czy [item] wolno usunąć albo przenieść do kosza. */
    open fun removable(item: FSElement): Boolean = item.getName() != ".." && item.getPath() != getDefaultFolder().getPath()

    override fun read(context: Context, file: FSFile): InputStream? = File(file.getPath()).inputStream()

    /** Dowiązanie znika samo, bez zawartości celu ([AppSpace.delete]). */
    override fun delete(context: Context, item: FSElement): Boolean {
        if (item.getName() == "..") return false
        val file = File(item.getPath())
        AppSpace.delete(file)
        return !Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)
    }

    override fun rename(context: Context, item: FSElement, name: String): FSElement? {
        val from = File(item.getPath())
        return place(item, File(from.parentFile ?: return null, validName(name) ?: return null), true)
    }

    override fun transfer(context: Context, item: FSElement, to: FSFolder, move: Boolean): FSElement? {
        val from = File(item.getPath())
        val dir = File(to.getPath())
        if (item is FSFolder && PathGuard.contains(dir.canonicalPath, from.canonicalPath)) return null   // folder w samym sobie
        return place(item, File(dir, if (move) from.name else freeName(from.name, item is FSFolder) { exists(File(dir, it)) }), move)
    }

    private fun exists(f: File) = Files.exists(f.toPath(), LinkOption.NOFOLLOW_LINKS)

    protected open fun place(item: FSElement, to: File, move: Boolean): FSElement? {
        val from = File(item.getPath())
        if (item.getName() == ".." || !exists(from)) return null
        // pamięć telefonu nie rozróżnia wielkości liter: „a.txt” → „A.txt” to ten sam plik, nie zajęta nazwa
        val sameFile = from != to && from.path.equals(to.path, ignoreCase = true) && exists(to) && Files.isSameFile(from.toPath(), to.toPath())
        if (exists(to) && !sameFile) throw FileAlreadyExistsException(to.name)
        if (move) { if (!from.renameTo(to)) return null }
        else try { copyTree(from, to) } catch (e: FileAlreadyExistsException) { throw e } catch (e: Exception) { AppSpace.delete(to); throw e }   // sprząta tylko własną kopię
        return if (item is FSFolder) LocalFolder(to) else LocalFile(to)
    }

    private fun copyTree(from: File, to: File) {
        if (!from.isDirectory || Files.isSymbolicLink(from.toPath())) { Files.copy(from.toPath(), to.toPath(), LinkOption.NOFOLLOW_LINKS); return }
        if (!to.mkdir()) throw if (exists(to)) FileAlreadyExistsException(to.name) else IOException("mkdir: $to")
        for (f in from.listFiles() ?: throw IOException("list: $from")) copyTree(f, File(to, f.name))
    }

    override fun fileExists(context: Context, file: FSFile): Boolean = File(file.getPath()).exists()
    override fun lastModified(context: Context, file: FSFile): Long = File(file.getPath()).lastModified()

    /** Copies the file to its working copy (localPath). */
    override fun download(context: Context, file: FSFile, listener: DownloadListener?) {
        copy(File(file.getPath()), File(file.localPath ?: throw FSException(FSException.REASON.UNKNOWN)))
        file.lastModified = File(file.getPath()).lastModified()
    }

    /** Copies the working copy back to the file. */
    override fun upload(context: Context, file: FSFile, listener: UploadListener?) {
        val target = File(file.getPath())
        copy(File(file.localPath ?: throw FSException(FSException.REASON.UNKNOWN)), target)
        // kopia pliku content://: zapisany jest dopiero, gdy treść wróci do źródła (inaczej karta zostaje niezapisana)
        if (!UriBridge.writeBack(context, target)) throw FSException(FSException.REASON.UNKNOWN)
        file.lastModified = File(file.getPath()).lastModified()
    }

    private fun copy(from: File, to: File) {
        try {
            StorageAccess.copy(from, to)
        } catch (e: IOException) {
            AppLog.e(TAG, "copy", e)
            throw FSException(e.toString(), FSException.REASON.UNKNOWN)
        } catch (e: SecurityException) {
            AppLog.e(TAG, "copy", e)
            throw FSException(e.toString(), FSException.REASON.UNKNOWN)
        }
    }

    companion object {
        private const val serialVersionUID = 1660432210286062427L
        private const val TAG = "CodeIDE"
    }
}
