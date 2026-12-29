package com.code.ide.storage

import android.content.Context
import android.net.Uri
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.local.LocalFileSystem
import com.code.ide.fs.implementation.recent.RecentFileSystem
import com.code.ide.ui.AppUi

/**
 * Lista systemów plików w oknach „Otwórz”, „Zapisz jako” i w szufladzie plików
 * (zastępuje FileSystem.getFileSystems): Folder Code IDE, Pamięć telefonu, Pamięć aplikacji, foldery SAF, „Dodaj folder…”, Ostatnie.
 */
object FileSystems {
    @JvmStatic
    fun list(context: Context): MutableList<FileSystem> {
        val out = ArrayList<FileSystem>()
        val places = listOf(MediaFileSystem.of(context), LocalFileSystem())   // pierwsze = domyślne: cała pamięć telefonu, gdy jest na nią zgoda
        out.addAll(if (StorageAccess.hasStorage(context)) places.reversed() else places)
        out.add(AppStorageFileSystem.of(context))
        for (tree in SafTrees.list(context)) out.add(SafFileSystem(tree.toString()))
        out.add(SafFileSystem(null))
        out.add(RecentFileSystem())
        return out
    }

    /** Podpis pozycji listy w języku aplikacji. */
    @JvmStatic
    fun label(context: Context, fs: FileSystem?): String = when (fs) {
        is MediaFileSystem -> AppUi.text(context, "file_system_media")
        is AppStorageFileSystem -> AppUi.text(context, "file_system_app")
        is SafFileSystem -> fs.tree?.let { SafTrees.label(context, Uri.parse(it)) } ?: AppUi.text(context, "file_system_saf_add")
        is LocalFileSystem -> AppUi.text(context, "file_system_local")
        is RecentFileSystem -> AppUi.text(context, "file_system_recent")
        else -> fs?.toString() ?: ""
    }

    /** Dopisek pod nazwą miejsca: co trzeba wiedzieć, zanim się je wybierze; null = nic. */
    fun note(context: Context, fs: FileSystem): String? = when {
        fs is MediaFileSystem -> AppUi.text(context, "storage_media_note")
        StorageAccess.missing(context, fs) == StorageAccess.MISSING_ALL_FILES -> AppUi.text(context, "storage_phone_off")
        else -> null
    }
}
