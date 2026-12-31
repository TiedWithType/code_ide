package com.code.ide.files

import android.content.Context
import android.net.Uri
import com.code.ide.ui.AppUi
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.worker
import java.util.concurrent.Executor

/**
 * Lista systemów plików w oknach „Otwórz”, „Zapisz jako” i w szufladzie plików
 * (zastępuje FileSystem.getFileSystems): Lokalne, Pamięć aplikacji, foldery SAF, „Dodaj folder…”, Ostatnie.
 */
object FilesEngine {
    @JvmStatic
    fun list(context: Context): MutableList<FileSystem> {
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

    /** Praca na plikach w tle, po jednej na raz i w kolejności (zapis i następne sprawdzenie daty nie mogą się minąć); podmieniają ją testy hosta. */
    internal var background: Executor = worker("files")
    internal var main: Executor = Executor { Ui.main.post(it) }

    /** Wykonuje [work] w tle; [done] na głównym wątku dostaje wynik albo błąd (zapisany w dzienniku jako [what]). */
    fun <T> run(what: String, work: () -> T, done: (Result<T>) -> Unit) = background.execute {
        val r = try { Result.success(work()) } catch (e: Exception) { AppLog.e("CodeIDE", what, e); Result.failure(e) }
        main.execute { done(r) }
    }

    /** Sprawdza dostęp do źródła; [FileSystem.INIT.WAIT] prosi o brakujące uprawnienie. */
    fun initialize(context: Context, fs: FileSystem, done: (FileSystem.INIT) -> Unit) = run("initialize", { fs.initialize(context, true) }) {
        val r = it.getOrDefault(FileSystem.INIT.FAILED)
        done(r)
        if (r == FileSystem.INIT.WAIT && StorageAccess.missing(context, fs) != 0) StorageAccess.request(context, fs)
    }

    /** Posortowana zawartość folderu (null = błąd). Gdy brakuje dostępu do plików, prosi o niego i próbuje jeszcze raz; inny błąd pokazuje. */
    fun files(context: Context, fs: FileSystem, folder: FSFolder, done: (List<FSElement>?) -> Unit): Unit = run("getFiles", { fs.getFiles(context, folder).also(fs::sortFiles) }) { r ->
        val host = if (r.isFailure && StorageAccess.missing(context, fs) != 0) StorageAccess.host(context) else null
        if (host != null) {
            host.setCompatAction(object : StorageAccess.Waiting {
                override fun execute() = files(context, fs, folder, done)
                override fun cancel() = done(null)
            })
            StorageAccess.request(context, fs)
        } else {
            r.exceptionOrNull()?.message?.let { Notice.show(context, it) }
            done(r.getOrNull())
        }
    }
}
