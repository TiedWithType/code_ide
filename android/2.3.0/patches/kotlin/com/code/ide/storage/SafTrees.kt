package com.code.ide.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import java.util.Locale

/** Lista folderów SAF z trwałą zgodą (źródłem prawdy są uprawnienia ContentResolver). */
object SafTrees {
    private const val PREFS = "storage"
    private const val KEY = "saf_labels"
    private const val NAME = "saf_names"
    const val MAX_NAME = 60

    @JvmStatic
    fun list(context: Context): List<Uri> = context.contentResolver.persistedUriPermissions
        .filter { it.isReadPermission && it.isWritePermission && DocumentsContract.isTreeUri(it.uri) }
        .sortedBy { label(context, it.uri).lowercase(Locale.ROOT) }
        .map { it.uri }

    @JvmStatic
    fun granted(context: Context, tree: Uri): Boolean = context.contentResolver.persistedUriPermissions
        .any { it.uri == tree && it.isReadPermission && it.isWritePermission }

    /** Przyjmuje wynik ACTION_OPEN_DOCUMENT_TREE: zapamiętuje zgodę i nazwę folderu. */
    @JvmStatic
    fun add(context: Context, tree: Uri, flags: Int): Boolean {
        if (!DocumentsContract.isTreeUri(tree)) return false
        return try {
            val mode = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(tree, mode)
            queryLabel(context, tree)?.let { name ->
                context.getSharedPreferences(PREFS, 0).edit().putString(KEY + ":" + tree, name).apply()
            }
            true
        } catch (e: SecurityException) {
            false
        }
    }

    @JvmStatic
    fun remove(context: Context, tree: Uri) {
        try {
            context.contentResolver.releasePersistableUriPermission(tree,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (e: SecurityException) {
        }
        context.getSharedPreferences(PREFS, 0).edit().remove(KEY + ":" + tree).remove(NAME + ":" + tree).apply()
    }

    /** Nazwa na liście folderów: własna (jeśli nadana) albo nazwa od dostawcy. */
    @JvmStatic
    fun label(context: Context, tree: Uri): String = customName(context, tree) ?: providerLabel(context, tree)

    /** Nazwa podana przez dostawcę przy dodaniu folderu (np. „home” dla Termux). */
    @JvmStatic
    fun providerLabel(context: Context, tree: Uri): String =
        context.getSharedPreferences(PREFS, 0).getString(KEY + ":" + tree, null) ?: fallbackLabel(tree)

    @JvmStatic
    fun customName(context: Context, tree: Uri): String? =
        context.getSharedPreferences(PREFS, 0).getString(NAME + ":" + tree, null)

    /** Własna nazwa folderu; pusta albo równa nazwie dostawcy przywraca nazwę dostawcy. */
    @JvmStatic
    fun rename(context: Context, tree: Uri, name: String?) {
        val clean = cleanName(name)
        val edit = context.getSharedPreferences(PREFS, 0).edit()
        if (clean == null || clean == providerLabel(context, tree)) edit.remove(NAME + ":" + tree)
        else edit.putString(NAME + ":" + tree, clean)
        edit.apply()
    }

    /** Jedna linia bez znaków sterujących, najwyżej [MAX_NAME] znaków; pusta = null. */
    @JvmStatic
    fun cleanName(name: String?): String? {
        var n = (name ?: return null).replace(Regex("[\\s\\p{Cntrl}]+"), " ").trim()
        if (n.length > MAX_NAME) {
            n = n.substring(0, MAX_NAME)
            if (Character.isHighSurrogate(n.last())) n = n.dropLast(1)
            n = n.trimEnd()
        }
        return n.ifEmpty { null }
    }

    /** Nazwa z identyfikatora dokumentu, np. „primary:Documents/Notatki” -> „Notatki”. */
    @JvmStatic
    fun fallbackLabel(tree: Uri): String {
        val id = try { DocumentsContract.getTreeDocumentId(tree) } catch (e: Exception) { tree.lastPathSegment ?: "?" }
        val path = id.substringAfter(':', id).trimEnd('/')
        return path.substringAfterLast('/').ifEmpty { id.substringBefore(':').ifEmpty { id } }
    }

    /** Opis położenia: dostawca + ścieżka (np. „com.android.externalstorage.documents · primary:Documents”). */
    @JvmStatic
    fun describe(tree: Uri): String {
        val id = try { DocumentsContract.getTreeDocumentId(tree) } catch (e: Exception) { "" }
        return (tree.authority ?: "") + " · " + id
    }

    private fun queryLabel(context: Context, tree: Uri): String? = try {
        val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        context.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (e: Exception) {
        null
    }

    internal fun size(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = "KMGT"
        var v = bytes.toDouble()
        var u = -1
        while (v >= 1024 && u < units.length - 1) { v /= 1024; u++ }
        return String.format(Locale.US, "%.1f %siB", v, units[u])
    }
}
