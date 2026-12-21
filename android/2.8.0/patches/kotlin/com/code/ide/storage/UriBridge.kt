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
        // kopia w cache bez grantu zapisu (np. nieznany dostawca): zapis może nie wrócić do źródła – komunikat od razu
        if (!hasWriteGrant(context, uri)) toast(context, AppUi.text(context, "uri_read_only_copy"))
        return copyToCache(context, uri)
    }

    /** AUD-A2: nadawca (lub wybór w selektorze) dał nam zapis do tego URI – grant tymczasowy albo trwały. */
    internal fun hasWriteGrant(context: Context, uri: Uri): Boolean = try {
        context.checkUriPermission(uri, android.os.Process.myPid(), android.os.Process.myUid(),
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) { false }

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
        if (path.isNullOrEmpty()) return foreignFile(context, uri)
        return try {
            val file = File(path).canonicalFile
            if (allowedLocation(context, file) && file.isFile && file.canRead() && file.canWrite()) file else null
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * Obcy dostawca (menedżer plików innej firmy, FileProvider): ścieżki nie podaje, ale zwykle da się ją odgadnąć z URI
     * (`…/root/storage/emulated/0/x`, zakodowane `file:///…`, nazwa katalogu FileProvidera + ścieżka względna) albo z `_data`.
     * Kandydat jest przyjmowany tylko przy własnym dostępie do wszystkich plików i gdy jest tym samym plikiem: rozmiar
     * zgodny i identyczna treść (do [VERIFY_MAX]; większe – także zgodna nazwa). Inaczej kopia w cache jak dotąd.
     */
    private fun foreignFile(context: Context, uri: Uri): File? {
        if (!StorageAccess.hasStorage(context)) return null
        val candidates = LinkedHashSet<String>()
        try { queryData(context, uri)?.let { candidates.add(it) } } catch (t: Throwable) {}
        candidates.addAll(guessPaths(uri.path, Environment.getExternalStorageDirectory().absolutePath))
        val meta = meta(context, uri) ?: return null
        for (p in candidates) {
            val file = try { File(p).canonicalFile } catch (t: Throwable) { continue }
            try {
                if (!allowedLocation(context, file) || !file.isFile || !file.canRead() || !file.canWrite()) continue
                if (sameFile(context, uri, file, meta.first, meta.second)) return file
            } catch (t: Throwable) {}
        }
        return null
    }

    /** Ścieżki-kandydaci z (zdekodowanej) ścieżki URI; [external] = katalog pamięci współdzielonej. */
    internal fun guessPaths(uriPath: String?, external: String): List<String> {
        if (uriPath.isNullOrEmpty()) return emptyList()
        val out = ArrayList<String>()
        val fileAt = uriPath.indexOf("file://")
        if (fileAt >= 0) out.add(uriPath.substring(fileAt + 7).substringBefore('?'))
        val segs = uriPath.split('/').filter { it.isNotEmpty() }
        for (i in segs.indices) {
            val rest = segs.subList(i, segs.size).joinToString("/")
            if (segs[i] == "storage" || segs[i] == "sdcard") out.add("/$rest")
        }
        // FileProvider: pierwszy segment to nazwa katalogu (np. external_files), reszta – względem pamięci współdzielonej
        for (i in 1 until minOf(segs.size, 3)) out.add(external + "/" + segs.subList(i, segs.size).joinToString("/"))
        return out.distinct().filter { it.startsWith("/") && !it.contains("/../") }.take(8)
    }

    private const val VERIFY_MAX = 16L * 1024 * 1024

    /** Rozmiar i nazwa od dostawcy (rozmiar -1, gdy nieznany). */
    private fun meta(context: Context, uri: Uri): Pair<Long, String?>? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE, OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (!c.moveToFirst()) null else {
                val si = c.getColumnIndex(OpenableColumns.SIZE); val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                Pair(if (si >= 0 && !c.isNull(si)) c.getLong(si) else -1L, if (ni >= 0) c.getString(ni) else null)
            }
        } ?: Pair(-1L, null)
    } catch (t: Throwable) { null }

    /** Ten sam plik: zgodny rozmiar i treść; ponad [VERIFY_MAX] wystarczy zgodny rozmiar i nazwa. */
    private fun sameFile(context: Context, uri: Uri, file: File, size: Long, name: String?): Boolean {
        val len = file.length()
        if (size >= 0 && size != len) return false
        if (len > VERIFY_MAX) return size == len && name != null && name == file.name
        val a = context.contentResolver.openInputStream(uri)?.use { digest(it) } ?: return false
        val b = FileInputStream(file).use { digest(it) }
        return a.contentEquals(b)
    }

    private fun digest(input: InputStream): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(65536); var total = 0L
        while (true) { val n = input.read(buf); if (n < 0) break; total += n; if (total > VERIFY_MAX + 1) break; md.update(buf, 0, n) }
        return md.digest()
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
