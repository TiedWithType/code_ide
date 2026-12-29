package com.code.ide.storage

import android.content.Context
import com.code.ide.fs.implementation.FSElement
import com.code.ide.fs.implementation.FSFolder
import com.code.ide.fs.exception.FSException
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.tasks.listeners.DownloadListener
import com.code.ide.fs.tasks.listeners.UploadListener
import com.code.ide.fs.implementation.local.LocalFile
import com.code.ide.fs.implementation.local.LocalFolder
import com.code.ide.fs.implementation.local.LocalFileSystem
import com.code.ide.util.Config
import com.code.ide.util.PathGuard
import java.io.File
import java.io.IOException

/**
 * Prywatna pamięć aplikacji: od 2.3.0 (STOR2) tylko katalog `files` (/data/user/N/<pakiet>/files), bez shared_prefs,
 * baz i pamięci podręcznej. Pliki wewnętrzne (stan kart tabs.dat, pliki wymiany state/, czcionki fonts/, kopie robocze
 * .tmp i .remote, pliki ukryte) nie są widoczne ani dostępne. Nie wymaga uprawnień; przechodzenie w górę kończy się na
 * katalogu `files`. Dziedziczy po LocalFileSystem, więc pliki są „lokalne” (udostępnianie, podgląd w przeglądarce).
 */
open class AppStorageFileSystem(root: File) : LocalFileSystem() {
    private val rootPath: String = root.absolutePath

    private val root: File get() = File(rootPath)

    override fun getUID(): String = "APP"

    override fun getIcon(): String = "app_storage"

    override fun toString(): String = "App storage"

    override fun initialize(context: Context, start: Boolean): FileSystem.INIT = FileSystem.INIT.SUCCESS

    override fun isInitialized(context: Context): Boolean = true

    override fun getDefaultFolder(): FSFolder = LocalFolder(root)

    override fun getLastFolder(context: Context): FSFolder {
        val last = super.getLastFolder(context)
        return if (last is LocalFolder && allowed(last.file) && last.file.isDirectory) last else getDefaultFolder()
    }

    override fun createFile(folder: FSFolder, name: String): FSFile? =
        super.createFile(folder, name)?.takeIf { allowed(File(it.getPath())) }

    override fun createFolder(context: Context, folder: FSFolder, name: String): FSFolder? {
        val n = validName(name) ?: return null
        if (!allowed(File(folder.getPath(), n))) return null
        return super.createFolder(context, folder, name)
    }

    override fun download(context: Context, file: FSFile, listener: DownloadListener?) {
        guard(file)
        super.download(context, file, listener)
    }

    override fun upload(context: Context, file: FSFile, listener: UploadListener?) {
        guard(file)
        super.upload(context, file, listener)
    }

    override fun removable(item: FSElement): Boolean = movable(item)

    override fun read(context: Context, file: FSFile) = if (allowed(File(file.getPath()))) super.read(context, file) else null

    override fun delete(context: Context, item: FSElement): Boolean = movable(item) && super.delete(context, item)

    override fun place(item: FSElement, to: File, move: Boolean): FSElement? =
        if (movable(item) && allowed(to)) super.place(item, to, move) else null

    /** Plik użytkownika: nie wewnętrzny i nie sam katalog `files`. */
    private fun movable(item: FSElement): Boolean = File(item.getPath()).let { allowed(it) && it.canonicalPath != root.canonicalPath }

    private fun guard(file: FSFile) {
        if (!allowed(File(file.getPath()))) throw FSException("Outside app storage", FSException.REASON.UNKNOWN)
    }

    /** Czy ścieżka względem katalogu głównego jest niedostępna dla użytkownika. */
    protected open fun internal(relative: String): Boolean = hidden(relative)

    /** W katalogu `files` i nie wewnętrzny (ścieżka kanoniczna, więc dowiązania nie wyprowadzą poza katalog). */
    private fun allowed(file: File): Boolean = try {
        val root = root.canonicalPath
        val path = file.canonicalPath
        PathGuard.contains(path, root) && !internal(path.removePrefix(root).trimStart('/'))
    } catch (e: IOException) {
        false
    }

    @Throws(IOException::class)
    override fun getFiles(context: Context, folder: FSFolder): List<FSElement> {
        val dir = (folder as LocalFolder).file
        if (!allowed(dir)) throw IOException("Outside app storage: " + dir.path)
        val files = dir.listFiles() ?: throw IOException("Cannot read folder: " + dir.path)
        val list = ArrayList<FSElement>(files.size + 1)
        for (f in files) if (allowed(f)) list.add(if (f.isDirectory) LocalFolder(f) else LocalFile(f))
        val parent = dir.parentFile
        if (parent != null && dir.canonicalPath != root.canonicalPath && allowed(parent)) list.add(LocalFolder(parent, ".."))
        return list
    }

    companion object {
        private const val serialVersionUID = 20261213L

        /** Katalogi i pliki wewnętrzne w `files` (pierwszy człon ścieżki). */
        private val INTERNAL = setOf("tabs.dat", "state", "fonts", "gfonts", Config.Storage.EXTENSIONS)
        private val INTERNAL_SUFFIX = listOf(".tmp", ".remote", ".new", ".bak")

        /** Czy ścieżka względem `files` jest wewnętrzna: ukryty człon, [INTERNAL] albo kopia robocza/zapasowa w katalogu głównym. */
        @JvmStatic
        fun hidden(relative: String): Boolean {
            if (relative.isEmpty()) return false
            val parts = relative.split('/')
            if (parts.any { it.startsWith(".") }) return true
            val first = parts[0]
            return first in INTERNAL || parts.size == 1 && INTERNAL_SUFFIX.any { first.endsWith(it) }
                || INTERNAL.any { first.startsWith("$it.") }
        }

        @JvmStatic
        fun of(context: Context) = AppStorageFileSystem(context.filesDir)
    }
}
