package com.code.ide.storage

import android.content.Context
import android.os.Environment
import com.code.ide.files.Trash
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.local.LocalFileSystem
import com.code.ide.util.PathGuard
import java.io.File

/**
 * Folder Code IDE w pamięci współdzielonej: /storage/emulated/0/Android/media/<pakiet>. Zwykłe ścieżki bez żadnego uprawnienia,
 * widoczny dla menedżerów plików; system usuwa go razem z aplikacją i jej danymi.
 */
class MediaFileSystem(root: File) : AppStorageFileSystem(root) {
    override fun getUID(): String = "MEDIA"
    override fun getIcon(): String = "folder"
    override fun toString(): String = "Media"

    /** Pliki użytkownika, także ukryte (.git, .env); wewnętrzny jest tylko kosz. */
    override fun internal(relative: String): Boolean = relative.substringBefore('/') == Trash.FOLDER

    companion object {
        private const val serialVersionUID = 20261229L

        /** Folder aplikacji (system tworzy go przy pytaniu); pamięć niedostępna – ścieżka, której nie da się odczytać. */
        @Suppress("DEPRECATION")
        fun root(context: Context): File = context.externalMediaDirs.firstOrNull { it != null }
            ?: File(Environment.getExternalStorageDirectory(), "Android/media/" + context.packageName)

        fun of(context: Context) = MediaFileSystem(root(context))

        /** Miejsce pliku otwieranego spoza okien aplikacji: folder Code IDE albo pamięć telefonu. */
        fun at(context: Context, file: File): LocalFileSystem = root(context).let { if (PathGuard.contains(file.path, it.path)) MediaFileSystem(it) else LocalFileSystem() }

        /** Czy [file] da się zapisać bez pytania o dostęp (kopia pliku z innej aplikacji, plik utworzony przez Code IDE). */
        fun open(file: FSFile?): Boolean = file != null && File(file.getPath()).let { it.canRead() && it.canWrite() }
    }
}
