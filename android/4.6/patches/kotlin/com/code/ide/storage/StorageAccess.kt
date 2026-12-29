package com.code.ide.storage

import com.code.ide.ui.Notice
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings

import com.code.ide.CodeActivity
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.local.LocalFileSystem
import com.code.ide.storage.AppStorageFileSystem
import com.code.ide.storage.SafFileSystem
import com.code.ide.storage.SafTrees
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import com.code.ide.ui.AppUi

/**
 * Uprawnienia i dostęp do plików.
 *  - folder Code IDE (Android/media/<pakiet>): bez uprawnień, domyślny,
 *  - cała pamięć telefonu: opcjonalny „Dostęp do wszystkich plików” (MANAGE_EXTERNAL_STORAGE); system nie ma innej zgody na
 *    /storage/emulated/0 ani Download (wybór folderu ich nie przyjmuje),
 *  - pamięć aplikacji (/data/data/<pakiet>): bez uprawnień,
 *  - foldery SAF: zgoda na drzewo dokumentów (ACTION_OPEN_DOCUMENT_TREE, zgoda trwała).
 * 2026.12.13: usunięte martwe gałęzie (sieć lokalna po usunięciu FTP/SFTP, WRITE_EXTERNAL_STORAGE przy minSdk 31).
 */
object StorageAccess {
    const val REQ_ALL_FILES = 21409
    const val REQ_NOTIFICATIONS = 21411
    const val REQ_TREE = 21412

    private const val MISSING_NONE = 0
    const val MISSING_ALL_FILES = 1
    private const val MISSING_TREE = 3

    /** System plików czekający na wybór folderu SAF (przeżywa tylko w obrębie procesu). */
    private var pendingTree: WeakReference<SafFileSystem>? = null

    @JvmStatic
    fun activity(context: Context?): CodeActivity? {
        var c = context
        var depth = 16
        while (c != null && depth-- > 0) {
            if (c is CodeActivity) return c
            val base = (c as? ContextWrapper)?.baseContext ?: return null
            if (base === c) return null
            c = base
        }
        return null
    }

    /** Kopia pliku: najpierw do pliku tymczasowego obok celu, potem atomowa podmiana (gdy możliwa). */
    @JvmStatic
    @Throws(IOException::class)
    fun copy(from: File, to: File) {
        val src = from.canonicalFile
        val dst = to.canonicalFile
        if (src == dst) return
        val tmp = File(dst.parentFile, "." + dst.name + ".part")
        try {
            Files.copy(src.toPath(), tmp.toPath(), StandardCopyOption.REPLACE_EXISTING)
            try {
                Files.move(tmp.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (e: IOException) {
                Files.copy(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: IOException) {
            // katalog docelowy bez prawa tworzenia plików pomocniczych – kopia bezpośrednia
            if (tmp.exists()) tmp.delete()
            Files.copy(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    @JvmStatic
    fun hasStorage(context: Context): Boolean = Environment.isExternalStorageManager()

    @JvmStatic
    fun missing(context: Context, fs: FileSystem?): Int = when (fs) {
        is SafFileSystem -> if (fs.isInitialized(context)) MISSING_NONE else MISSING_TREE
        is AppStorageFileSystem -> MISSING_NONE
        is LocalFileSystem -> if (hasStorage(context)) MISSING_NONE else MISSING_ALL_FILES
        else -> MISSING_NONE
    }

    /** Czy [fs] (a gdy znany – sam [file]) jest dostępny bez pytania o zgodę. */
    fun ready(context: Context, fs: FileSystem, file: FSFile?): Boolean =
        fs.isInitialized(context) || fs is LocalFileSystem && MediaFileSystem.open(file)

    @JvmStatic
    fun readableDirectory(file: File): Boolean = try {
        file.isDirectory && file.canRead()
    } catch (e: SecurityException) {
        false
    }

    @JvmStatic
    fun request(context: Context, fs: FileSystem?) {
        val activity = activity(context) ?: return
        activity.saveCompatAction()
        when (missing(activity, fs)) {
            MISSING_NONE -> activity.resumeCompatAction()
            MISSING_TREE -> pickTree(activity, fs as SafFileSystem)
            else -> requestAllFiles(activity)
        }
    }

    private fun requestAllFiles(activity: Activity) {
        try {
            activity.startActivityForResult(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                .setData(Uri.fromParts("package", activity.packageName, null)), REQ_ALL_FILES)
        } catch (e: RuntimeException) {
            try {
                activity.startActivityForResult(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), REQ_ALL_FILES)
            } catch (e2: RuntimeException) {
                (activity as? CodeActivity)?.cancelCompatAction()
            }
        }
    }

    /** Otwiera systemowy wybór folderu; wynik trafia do [result]. */
    @JvmStatic
    fun pickTree(activity: Activity, fs: SafFileSystem?) {
        pendingTree = fs?.let { WeakReference(it) }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
        )
        fs?.tree?.let { intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(it)) }
        try {
            activity.startActivityForResult(intent, REQ_TREE)
        } catch (e: ActivityNotFoundException) {
            pendingTree = null
            Notice.show(activity, AppUi.text(activity, "storage_saf_unavailable"))
            (activity as? CodeActivity)?.cancelCompatAction()
        }
    }

    /**
     * Wynik aktywności dla żądań tej klasy (wołane z CodeActivity.onActivityResult przed
     * obsługą pozostałych kodów). Zwraca true, gdy wynik został obsłużony.
     */
    @JvmStatic
    fun result(activity: Activity, request: Int, code: Int, data: Intent?): Boolean {
        if (request != REQ_TREE) return false
        val fs = pendingTree?.get()
        pendingTree = null
        val uri = if (code == Activity.RESULT_OK) data?.data else null
        val host = activity as? CodeActivity
        if (uri == null || !SafTrees.add(activity, uri, data?.flags ?: 0)) {
            if (uri != null) Notice.show(activity, AppUi.text(activity, "storage_saf_failed"))
            host?.cancelCompatAction()
            return true
        }
        if (fs != null) {
            fs.tree = uri.toString()
            host?.resumeCompatAction()
        } else {
            Notice.show(activity, AppUi.text(activity, "storage_saf_added"))
        }
        return true
    }

    /** Komunikat po odmowie (wcześniej tekst wpisany na stałe po polsku w CodeActivity). */
    @JvmStatic
    fun deniedMessage(context: Context): String = AppUi.text(context, "storage_denied")

    @JvmStatic
    fun requestNotifications(context: Context) {
        if (context.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED) return
        activity(context)?.requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), REQ_NOTIFICATIONS)
    }

    /**
     * URI do udostępnienia pliku. Pliki spoza katalogów obsługiwanych przez FileShare
     * (np. z pamięci aplikacji poza files/ i cache/) są najpierw kopiowane do cache/share.
     */
    @JvmStatic
    fun shareUri(context: Context, file: File): Uri {
        val authority = context.packageName + ".files"
        return try {
            FileShare.getUriForFile(context, authority, file)
        } catch (e: IllegalArgumentException) {
            // AUD-B: każda kopia w osobnym podkatalogu – wcześniejsze udostępnienie (jeszcze czytane przez odbiorcę)
            // zostaje; podkatalogi starsze niż godzina usuwane
            val root = File(context.cacheDir, "share")
            val old = System.currentTimeMillis() - 3600_000L
            root.listFiles()?.forEach { if (it.lastModified() < old) it.deleteRecursively() }
            val dir = File(root, System.currentTimeMillis().toString(36) + "_" + System.nanoTime().toString(36))
            dir.mkdirs()
            val copy = File(dir, UriBridge.safeName(file.name))
            file.copyTo(copy, overwrite = true)
            FileShare.getUriForFile(context, authority, copy)
        }
    }
}
