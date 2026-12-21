package com.code.ide.storage

import com.code.ide.ui.Ui

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import com.code.ide.ui.AppUi
import com.code.ide.util.PathGuard

/**
 * Otwieranie plików przekazanych jako content:// (z innych aplikacji lub selektora systemowego).
 * Gdy URI wskazuje zwykły plik w pamięci współdzielonej (i mamy do niego dostęp), edytowany jest
 * bezpośrednio; inaczej kopia w cache/uri_docs, zapisywana z powrotem do URI po każdym zapisie.
 */
object UriBridge {
    private const val PREFS = "uri_bridge"
    private const val MAX_COPY = 64L * 1024 * 1024   // kopia content:// do cache – większe pliki odrzucane

    @JvmStatic
    fun open(context: Context, uri: Uri?): File? {
        if (uri == null) return null
        prune(context)
        resolveRealFile(context, uri)?.let { return it }
        // AUD-A2: bez grantu zapisu edytujemy kopię; zapis nie wróci do źródła – użytkownik dostaje komunikat od razu
        if (!hasWriteGrant(context, uri) && !ownAccess(context, uri)) toast(context, AppUi.text(context, "uri_read_only_copy"))
        return copyToCache(context, uri)
    }

    /** AUD-A2: nadawca (lub wybór w selektorze) dał nam zapis do tego URI – grant tymczasowy albo trwały. */
    internal fun hasWriteGrant(context: Context, uri: Uri): Boolean = try {
        context.checkUriPermission(uri, android.os.Process.myPid(), android.os.Process.myUid(),
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) { false }

    /** AUD-A2: bezpośrednia edycja pliku wymaga grantu zapisu nadawcy ORAZ zapisywalnego pliku (inaczej kopia w cache). */
    internal fun directEdit(writeGrant: Boolean, fileWritable: Boolean, ownAccess: Boolean = false): Boolean = (writeGrant || ownAccess) && fileWritable

    /**
     * Własny dostęp użytkownika zamiast grantu nadawcy: aplikacja ma „dostęp do wszystkich plików”, a URI pochodzi od
     * dostawcy systemowego (ścieżka z identyfikatora dokumentu jest wiarygodna). Menedżery plików dają „Otwórz w…” zwykle
     * tylko odczyt, a zgodę na zapis użytkownik już dał w ustawieniach systemu.
     */
    internal fun ownAccess(context: Context, uri: Uri): Boolean = ownAccessFor(StorageAccess.hasStorage(context), uri.authority)

    internal fun ownAccessFor(allFiles: Boolean, authority: String?): Boolean = allFiles && authority in SYSTEM_DOCS

    private val SYSTEM_DOCS = setOf("com.android.externalstorage.documents", "com.android.providers.downloads.documents",
        "com.android.providers.media.documents", "media", "downloads")

    /**
     * 2026.12.13: sukces dopiero po close() strumienia – wielu dostawców zatwierdza zapis przy
     * zamknięciu, a błąd zamknięcia był wcześniej przemilczany.
     */
    @JvmStatic
    fun afterSave(context: Context?, file: File?) {
        if (context == null || file == null) return
        val target = prefs(context).getString(file.absolutePath, null) ?: return
        var ok = false
        try {
            val out = openForWrite(context.contentResolver, Uri.parse(target))
            if (out != null) {
                out.use { o -> FileInputStream(file).use { pump(it, o) } }
                ok = true
            }
        } catch (t: Throwable) {
        }
        if (!ok) toast(context, AppUi.text(context, "uri_write_back_failed"))
    }

    /** „wt” (z obcięciem); dostawcy bez tego trybu dostają „rwt”. */
    internal fun openForWrite(resolver: ContentResolver, uri: Uri): OutputStream? = try {
        resolver.openOutputStream(uri, "wt")
    } catch (e: IllegalArgumentException) {
        resolver.openOutputStream(uri, "rwt")
    } catch (e: UnsupportedOperationException) {
        resolver.openOutputStream(uri, "rwt")
    }

    internal fun resolveRealFile(context: Context, uri: Uri): File? {
        // AUD3-11: ścieżka tylko dla URI, które sami możemy otworzyć (grant nadawcy albo własny dostęp) –
        // obca aplikacja nie wymusi otwarcia pliku, do którego nie dała dostępu
        try { context.contentResolver.openFileDescriptor(uri, "r")?.close() ?: return null } catch (t: Throwable) { return null }
        // AUD-A2: tylko-do-odczytu udostępnienie nie daje prawa do zmiany oryginału – kopia w cache zamiast edycji pliku (wyjątek: własny dostęp do wszystkich plików + dostawca systemowy)
        val grant = hasWriteGrant(context, uri)
        val own = !grant && ownAccess(context, uri)
        if (!grant && !own) return null
        var path: String? = null
        try {
            if (DocumentsContract.isDocumentUri(context, uri)) {
                val id = DocumentsContract.getDocumentId(uri)
                when (uri.authority) {
                    "com.android.externalstorage.documents" -> {
                        val colon = id.indexOf(':')
                        if (colon > 0) {
                            val volume = id.substring(0, colon)
                            val rest = id.substring(colon + 1)
                            path = if (volume.equals("primary", true))
                                Environment.getExternalStorageDirectory().absolutePath + "/" + rest
                            else "/storage/$volume/$rest"
                        }
                    }
                    "com.android.providers.downloads.documents" -> when {
                        id.startsWith("raw:") -> path = id.substring(4)
                        id.matches(Regex("\\d+")) -> path = queryData(context,
                            ContentUris.withAppendedId(Uri.parse("content://downloads/public_downloads"), id.toLong()))
                    }
                    "com.android.providers.media.documents" -> {
                        val colon = id.indexOf(':')
                        if (colon > 0) {
                            val base = when (id.substring(0, colon)) {
                                "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                                "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                                "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                                else -> MediaStore.Files.getContentUri("external")
                            }
                            path = queryData(context, ContentUris.withAppendedId(base, id.substring(colon + 1).toLong()))
                        }
                    }
                }
            }
            // AUD2-3: kolumna _data tylko od systemowych dostawców; obcy dostawca → kopia w cache (null tutaj)
            if (path == null && uri.authority in DATA_AUTHORITIES) path = queryData(context, uri)
        } catch (t: Throwable) {
            path = null
        }
        if (path.isNullOrEmpty()) return null
        return try {
            val file = File(path).canonicalFile
            if (allowedLocation(context, file) && file.isFile && file.canRead() && directEdit(grant, file.canWrite(), own)) file else null
        } catch (t: Throwable) {
            null
        }
    }

    /** Tylko pamięć współdzielona; nigdy katalog danych aplikacji (te pliki idą przez kopię). */
    private val DATA_AUTHORITIES = setOf("media", "downloads")

    internal fun allowedLocation(context: Context, file: File): Boolean {
        val path = file.path
        val data = context.applicationInfo.dataDir
        if (data != null && PathGuard.contains(path, File(data).canonicalPath)) return false
        val external = Environment.getExternalStorageDirectory().canonicalPath
        // AUD-A: nigdy katalogi danych innych aplikacji (Android/data, Android/obb) ani własne
        if (Regex(".*/Android/(data|obb)(/.*)?").matches(path)) return false
        return path.startsWith("$external/") || path.startsWith("/storage/")
    }

    private fun queryData(context: Context, uri: Uri): String? = try {
        @Suppress("DEPRECATION")
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
            val i = c.getColumnIndex(MediaStore.MediaColumns.DATA)
            if (c.moveToFirst() && i >= 0) c.getString(i) else null
        }
    } catch (t: Throwable) {
        null
    }

    private fun copyToCache(context: Context, uri: Uri): File? {
        val resolver = context.contentResolver
        return try {
            resolver.openInputStream(uri)?.use { input ->
                val dir = File(File(context.cacheDir, "uri_docs"), sha1(uri.toString()))
                dir.mkdirs()
                val file = File(dir, safeName(displayName(resolver, uri)))
                val tmp = File(dir, file.name + ".part")
                var copied = 0L
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(16384)
                    while (true) {
                        val n = input.read(buf)
                        if (n == -1) break
                        copied += n
                        if (copied > MAX_COPY) { tmp.delete(); toast(context, AppUi.text(context, "large_file_too_big", "> 64 MB", "64 MB")); return null }
                        out.write(buf, 0, n)
                    }
                    out.flush()
                }
                if (!tmp.renameTo(file)) { tmp.delete(); return null }
                prefs(context).edit().putString(file.absolutePath, uri.toString()).apply()
                try {   // AUD-A2: trwały zapis tylko, gdy nadawca go dał (inaczej prośba o write jest bezcelowa)
                    resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        (if (hasWriteGrant(context, uri)) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0))
                } catch (t: Throwable) {
                }
                file
            }
        } catch (t: Throwable) {
            null
        }
    }

    /** Usuwa powiązania kopii, których plików już nie ma (np. po wyczyszczeniu cache). */
    private fun prune(context: Context) {
        val p = prefs(context)
        val dead = p.all.keys.filter { !File(it).exists() }
        if (dead.isNotEmpty()) p.edit().apply { dead.forEach { remove(it) } }.apply()
    }

    private fun displayName(resolver: ContentResolver, uri: Uri): String? = try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (c.moveToFirst() && i >= 0) c.getString(i) else null
        } ?: uri.lastPathSegment
    } catch (t: Throwable) {
        uri.lastPathSegment
    }

    internal fun safeName(name: String?): String {
        if (name == null) return "untitled.txt"
        val clean = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim()
        return if (clean.isEmpty() || clean == "." || clean == "..") "untitled.txt" else clean
    }

    internal fun pump(input: InputStream, output: OutputStream) {
        val buf = ByteArray(16384)
        while (true) {
            val n = input.read(buf)
            if (n == -1) break
            output.write(buf, 0, n)
        }
        output.flush()
    }

    private fun sha1(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).take(6).joinToString("") { "%02x".format(it) }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun toast(context: Context, text: String) {
        Ui.main.post {
            Toast.makeText(context.applicationContext, text, Toast.LENGTH_LONG).show()
        }
    }
}
