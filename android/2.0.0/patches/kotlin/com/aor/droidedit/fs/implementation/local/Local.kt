package com.aor.droidedit.fs.implementation.local

import android.content.Context
import android.os.Environment
import android.util.Log
import com.aor.droidedit.fs.exception.FSException
import com.aor.droidedit.fs.implementation.FSElement
import com.aor.droidedit.fs.implementation.FSFile
import com.aor.droidedit.fs.implementation.FSFolder
import com.aor.droidedit.fs.implementation.FileSystem
import com.aor.droidedit.fs.tasks.listeners.DownloadListener
import com.aor.droidedit.fs.tasks.listeners.UploadListener
import com.aor.droidedit.lib.R
import com.aor.droidedit.util.StringFormatter
import com.code.ide.compat.AppUi
import com.code.ide.compat.StorageAccess
import java.io.File
import java.io.IOException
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
    override fun getIcon(): Int = R.drawable.local
    override fun toString(): String = "Local"

    override fun initialize(context: Context, start: Boolean): INIT = when {
        StorageAccess.missing(context, this) == 0 -> INIT.SUCCESS
        start -> INIT.WAIT
        else -> INIT.FAILED
    }

    override fun isInitialized(context: Context): Boolean = StorageAccess.missing(context, this) == 0
    override fun unlink(context: Context) {}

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
        for (f in files) list.add(if (f.isDirectory) LocalFolder(f) else LocalFile(f))
        val parent = dir.parentFile
        if (parent != null && Environment.getExternalStorageDirectory() != dir && StorageAccess.readableDirectory(parent)) {
            list.add(LocalFolder(parent, ".."))
        }
        return list
    }

    override fun createFile(folder: FSFolder, name: String): FSFile? = LocalFile(File(folder.getPath(), name.trim()))

    override fun createFolder(context: Context, folder: FSFolder, name: String): FSFolder? {
        val created = LocalFolder(File(folder.getPath(), name.trim()), name.trim())
        return if (created.file.mkdir()) created else null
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
        copy(File(file.localPath ?: throw FSException(FSException.REASON.UNKNOWN)), File(file.getPath()))
        file.lastModified = File(file.getPath()).lastModified()
    }

    private fun copy(from: File, to: File) {
        try {
            StorageAccess.copy(from, to)
        } catch (e: IOException) {
            Log.e(TAG, "copy", e)
            throw FSException(e.toString(), FSException.REASON.UNKNOWN)
        } catch (e: SecurityException) {
            Log.e(TAG, "copy", e)
            throw FSException(e.toString(), FSException.REASON.UNKNOWN)
        }
    }

    companion object {
        private const val serialVersionUID = 1660432210286062427L
        private const val TAG = "DroidEdit"
    }
}
