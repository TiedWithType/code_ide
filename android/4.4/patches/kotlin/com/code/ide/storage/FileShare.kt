package com.code.ide.storage

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileNotFoundException
import java.util.Locale

/**
 * Content URIs for shared files (M4a, replaces android.support.v4.content.FileProvider and xml/compat_file_paths).
 * Same URI form as before: content://<authority>/<root>/<path>, roots "shared" (external storage),
 * "cache" and "documents" (files dir). Not exported; access only through granted URI permissions.
 */
class FileShare : ContentProvider() {
    /** Pierwszy kod w procesie, przed ekranami i odbiornikami: tu przenosiny danych z poprzedniego wydania. */
    override fun onCreate(): Boolean {
        com.code.ide.extension.Extensions.migrate(context!!)
        return true
    }

    override fun attachInfo(context: Context, info: ProviderInfo) {
        super.attachInfo(context, info)
        if (info.exported) throw SecurityException("FileShare must not be exported")
        if (!info.grantUriPermissions) throw SecurityException("FileShare must grant URI permissions")
    }

    private fun file(uri: Uri): File = fileFor(context!!, uri) ?: throw FileNotFoundException(uri.toString())

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor {
        val f = file(uri)
        val cols = (projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
            .filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }
        val c = MatrixCursor(cols.toTypedArray(), 1)
        c.addRow(cols.map { if (it == OpenableColumns.DISPLAY_NAME) f.name else f.length() })
        return c
    }

    override fun getType(uri: Uri): String {
        if (uri.encodedQuery == AS_HTML) return "text/html"   // podgląd HTML z pliku o innym rozszerzeniu
        val f = fileFor(context!!, uri) ?: return DEFAULT_TYPE
        val ext = f.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: DEFAULT_TYPE
    }

    /** AUD4-A6: tylko odczyt – aplikacja udziela wyłącznie zgód na odczyt. */
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("read only")
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException("No external inserts")
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int =
        throw UnsupportedOperationException("No external updates")
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0

    companion object {
        const val AS_HTML = "html"
        private const val DEFAULT_TYPE = "application/octet-stream"

        private fun roots(context: Context): List<Pair<String, File>> = listOf(
            "shared" to Environment.getExternalStorageDirectory(),
            "cache" to context.cacheDir,
            "documents" to context.filesDir,
        )

        /** Root name and path relative to it for [file] (longest matching root), or null. */
        internal fun locate(roots: List<Pair<String, File>>, file: File): Pair<String, String>? {
            val path = file.canonicalPath
            var best: Pair<String, String>? = null
            var bestLength = -1
            for ((name, dir) in roots) {
                val root = dir.canonicalPath.trimEnd('/')
                val inside = path == root || path.startsWith("$root/")
                if (inside && root.length > bestLength) {
                    best = name to path.substring(root.length).trimStart('/')
                    bestLength = root.length
                }
            }
            return best
        }

        /** File for a URI of [locate]'s form; null when the root is unknown or the path leaves it. */
        internal fun resolve(roots: List<Pair<String, File>>, segments: List<String>): File? {
            if (segments.isEmpty()) return null
            val root = roots.firstOrNull { it.first == segments[0] }?.second ?: return null
            val base = root.canonicalFile
            val f = File(base, segments.drop(1).joinToString("/")).canonicalFile
            return if (f == base || f.path.startsWith(base.path.trimEnd('/') + "/")) f else null
        }

        private fun fileFor(context: Context, uri: Uri): File? = resolve(roots(context), uri.pathSegments)

        @JvmStatic
        fun getUriForFile(context: Context, authority: String, file: File): Uri {
            val (root, rel) = locate(roots(context), file)
                ?: throw IllegalArgumentException("Failed to find configured root that contains ${file.path}")
            return Uri.Builder().scheme("content").authority(authority)
                .encodedPath(Uri.encode(root) + "/" + Uri.encode(rel, "/")).build()
        }
    }
}
