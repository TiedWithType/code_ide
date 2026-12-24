package com.code.ide.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import java.util.Locale

/**
 * Lista folderów SAF z trwałą zgodą (źródłem prawdy są uprawnienia ContentResolver). W shared_prefs `storage` każdy
 * folder ma jeden wpis `saf:<uri>` = JSON {"label": nazwa od dostawcy, "name": własna nazwa} (STOR1;
 * wpisy folderów bez zgody są usuwane).
 */
object SafTrees {
    private const val PREFS = "storage"
    internal const val ENTRY = "saf:"
    private const val LABEL = "label"
    private const val CUSTOM = "name"
    const val MAX_NAME = 60

    @JvmStatic
    fun list(context: Context): List<Uri> {
        val trees = context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission && it.isWritePermission && DocumentsContract.isTreeUri(it.uri) }
            .map { it.uri }
        tidy(context, trees.map { it.toString() }.toSet())
        return trees.sortedBy { label(context, it).lowercase(Locale.ROOT) }
    }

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
            queryLabel(context, tree)?.let { name -> put(context, tree, entry(context, tree).copy(label = name)) }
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
        val t = tree.toString()
        prefs(context).edit().remove(ENTRY + t).apply()
    }

    /** Nazwa na liście folderów: własna (jeśli nadana) albo nazwa od dostawcy. */
    @JvmStatic
    fun label(context: Context, tree: Uri): String = customName(context, tree) ?: providerLabel(context, tree)

    /** Nazwa podana przez dostawcę przy dodaniu folderu (np. „home” dla Termux). */
    @JvmStatic
    fun providerLabel(context: Context, tree: Uri): String = entry(context, tree).label ?: fallbackLabel(tree)

    @JvmStatic
    fun customName(context: Context, tree: Uri): String? = entry(context, tree).name

    /** Własna nazwa folderu; pusta albo równa nazwie dostawcy przywraca nazwę dostawcy. */
    @JvmStatic
    fun rename(context: Context, tree: Uri, name: String?) {
        val clean = cleanName(name)
        val e = entry(context, tree)
        put(context, tree, e.copy(name = if (clean == null || clean == providerLabel(context, tree)) null else clean))
    }

    /** Wpis folderu: nazwa od dostawcy i własna. */
    data class Entry(val label: String?, val name: String?)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, 0)

    private fun entry(context: Context, tree: Uri): Entry = decode(prefs(context).getString(ENTRY + tree, null))

    private fun put(context: Context, tree: Uri, e: Entry) {
        val t = tree.toString()
        val edit = prefs(context).edit()
        encode(e)?.let { edit.putString(ENTRY + t, it) } ?: edit.remove(ENTRY + t)
        edit.apply()
    }

    /** Usunięcie wpisów folderów bez zgody (tylko gdy jest co zmienić). */
    private fun tidy(context: Context, trees: Set<String>) {
        val p = prefs(context)
        val drop = stale(p.all.keys, trees).ifEmpty { return }
        p.edit().apply { drop.forEach { remove(it) } }.apply()
    }

    @JvmStatic
    internal fun stale(keys: Set<String>, trees: Set<String>): List<String> = keys.filter { it.startsWith(ENTRY) && it.substring(ENTRY.length) !in trees }

    @JvmStatic
    internal fun decode(text: String?): Entry = try {
        val o = org.json.JSONObject(text ?: return Entry(null, null))
        Entry(o.optString(LABEL).ifEmpty { null }, o.optString(CUSTOM).ifEmpty { null })
    } catch (e: org.json.JSONException) {
        Entry(null, null)
    }

    @JvmStatic
    internal fun encode(e: Entry): String? {
        if (e.label == null && e.name == null) return null
        val o = org.json.JSONObject()
        e.label?.let { o.put(LABEL, it) }
        e.name?.let { o.put(CUSTOM, it) }
        return o.toString()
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
