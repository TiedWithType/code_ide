package com.code.ide.storage

import android.content.Context
import android.net.Uri
import com.aor.droidedit.fs.implementation.FileSystem
import com.aor.droidedit.fs.implementation.local.LocalFileSystem
import com.aor.droidedit.fs.implementation.recent.RecentFileSystem
import com.code.ide.compat.AppUi

/**
 * Lista systemów plików w oknach „Otwórz”, „Zapisz jako” i w szufladzie plików
 * (zastępuje FileSystem.getFileSystems): Lokalne, Pamięć aplikacji, foldery SAF, „Dodaj folder…”, Ostatnie.
 */
object FileSystems {
    @JvmStatic
    fun list(context: Context): MutableList<FileSystem> {
        Res.init(context)
        val out = ArrayList<FileSystem>()
        out.add(LocalFileSystem())
        out.add(AppStorageFileSystem.of(context))
        for (tree in SafTrees.list(context)) out.add(SafFileSystem(tree.toString()))
        out.add(SafFileSystem(null))
        out.add(RecentFileSystem())
        return out
    }

    /** Podpis pozycji listy w języku aplikacji. */
    @JvmStatic
    fun label(context: Context, fs: FileSystem?): String = when (fs) {
        is AppStorageFileSystem -> AppUi.text(context, "file_system_app")
        is SafFileSystem -> fs.tree?.let { SafTrees.label(context, Uri.parse(it)) } ?: AppUi.text(context, "file_system_saf_add")
        is LocalFileSystem -> AppUi.text(context, "file_system_local")
        is RecentFileSystem -> AppUi.text(context, "file_system_recent")
        else -> fs?.toString() ?: ""
    }
}
