package com.code.ide.storage

import android.content.Context
import com.aor.droidedit.fs.implementation.FSElement
import com.aor.droidedit.fs.implementation.FSFolder
import com.aor.droidedit.fs.implementation.FileSystem
import com.aor.droidedit.fs.implementation.local.LocalFile
import com.aor.droidedit.fs.implementation.local.LocalFolder
import com.aor.droidedit.fs.implementation.local.LocalFileSystem
import com.code.ide.compat.PlatformCompat
import java.io.File
import java.io.IOException

/**
 * Prywatna pamięć aplikacji: katalog danych (/data/data/<pakiet>, w praktyce /data/user/N/<pakiet>).
 * Nie wymaga uprawnień; przechodzenie w górę kończy się na katalogu danych.
 * Dziedziczy po LocalFileSystem, więc pliki są „lokalne” (udostępnianie, podgląd w przeglądarce).
 */
class AppStorageFileSystem(root: File) : LocalFileSystem() {
    private val rootPath: String = root.absolutePath

    private val root: File get() = File(rootPath)

    override fun getUID(): String = "APP"

    override fun getIcon(): Int = Res.drawable("ic_fs_app")

    override fun toString(): String = "App storage"

    override fun initialize(context: Context, start: Boolean): FileSystem.INIT = FileSystem.INIT.SUCCESS

    override fun isInitialized(context: Context): Boolean = true

    override fun getDefaultFolder(): FSFolder = LocalFolder(root)

    override fun getLastFolder(context: Context): FSFolder {
        val last = super.getLastFolder(context)
        return if (last is LocalFolder && inside(last.file) && last.file.isDirectory) last else getDefaultFolder()
    }

    @Throws(IOException::class)
    override fun getFiles(context: Context, folder: FSFolder): List<FSElement> {
        val dir = (folder as LocalFolder).file
        if (!inside(dir)) throw IOException("Outside app storage: " + dir.path)
        val files = dir.listFiles() ?: throw IOException("Cannot read folder: " + dir.path)
        val list = ArrayList<FSElement>(files.size + 1)
        for (f in files) list.add(if (f.isDirectory) LocalFolder(f) else LocalFile(f))
        val parent = dir.parentFile
        if (parent != null && dir.canonicalPath != root.canonicalPath && inside(parent)) list.add(LocalFolder(parent, ".."))
        return list
    }

    private fun inside(file: File): Boolean = try {
        PlatformCompat.contains(file.canonicalPath, root.canonicalPath)
    } catch (e: IOException) {
        false
    }

    companion object {
        private const val serialVersionUID = 20261213L

        @JvmStatic
        fun of(context: Context) = AppStorageFileSystem(File(context.applicationInfo.dataDir))
    }
}
