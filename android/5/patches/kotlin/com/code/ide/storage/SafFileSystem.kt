package com.code.ide.storage

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.webkit.MimeTypeMap
import com.code.ide.fs.exception.FSException
import com.code.ide.fs.implementation.FSElement
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FSFolder
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.tasks.listeners.DownloadListener
import com.code.ide.fs.tasks.listeners.UploadListener
import com.code.ide.storage.UriBridge
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.FileAlreadyExistsException
import java.util.Locale

/**
 * Folder udostępniony przez Storage Access Framework (dowolny dostawca dokumentów: pamięć
 * wewnętrzna, karta SD, Termux, chmura…). Pliki są pobierane do kopii roboczej i zapisywane
 * z powrotem przez ContentResolver – jak w pozostałych systemach plików aplikacji.
 *
 * [tree] == null oznacza pozycję „Dodaj folder…”: inicjalizacja otwiera systemowy wybór folderu.
 */
class SafFileSystem(var tree: String?) : FileSystem() {

    override fun getUID(): String = if (tree == null) "SAF" else "SAF:$tree"

    override fun getIcon(): String = if (tree == null) "add_folder" else "folder"

    override fun toString(): String = tree?.let { SafTrees.fallbackLabel(Uri.parse(it)) } ?: "SAF"

    override fun isInitialized(context: Context): Boolean = tree?.let { SafTrees.granted(context, Uri.parse(it)) } ?: false

    override fun initialize(context: Context, start: Boolean): FileSystem.INIT = when {
        isInitialized(context) -> FileSystem.INIT.SUCCESS
        start -> FileSystem.INIT.WAIT // StorageAccess.request otworzy wybór folderu
        else -> FileSystem.INIT.FAILED
    }

    private fun treeUri(): Uri = Uri.parse(tree ?: throw FSException(FSException.REASON.AUTH))

    override fun getDefaultFolder(): FSFolder {
        val t = treeUri()
        return SafFolder(tree!!, DocumentsContract.getTreeDocumentId(t), SafTrees.fallbackLabel(t), null, null)
    }

    override fun getLastFolder(context: Context): FSFolder {
        val last = try { super.getLastFolder(context) } catch (e: Exception) { null }
        return if (last is SafFolder && last.tree == tree) last else getDefaultFolder()
    }

    override fun getFiles(context: Context, folder: FSFolder): List<FSElement> {
        val dir = folder as SafFolder
        val real = dir
        val out = ArrayList<FSElement>()
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri(), real.documentId)
        query(context.contentResolver, uri) { c ->
            val id = c.getString(0) ?: return@query   // AUD-D: dostawca bez identyfikatora – wpis pominięty
            val name = c.getString(1) ?: id
            val mime = c.getString(2)
            val modified = if (c.isNull(3)) 0L else c.getLong(3)
            val size = if (c.isNull(4)) -1L else c.getLong(4)
            out.add(
                if (Document.MIME_TYPE_DIR == mime) SafFolder(tree!!, id, name, real, null).also { it.lastModified = modified }
                else SafFile(tree!!, id, name, real, modified, size)
            )
        } ?: throw FSException(FSException.REASON.PERMISSION)
        real.parent?.let { out.add(it.asParentLink()) }
        return out
    }

    override fun createFile(folder: FSFolder, name: String): FSFile? =
        name.trim().ifEmpty { null }?.let { SafFile(tree!!, null, it, folder as SafFolder, -1L, -1L) }

    override fun createFolder(context: Context, folder: FSFolder, name: String): FSFolder? {
        val parent = folder as SafFolder
        val uri = DocumentsContract.createDocument(context.contentResolver,
            DocumentsContract.buildDocumentUriUsingTree(treeUri(), parent.documentId), Document.MIME_TYPE_DIR, name.trim())
            ?: return null
        return SafFolder(tree!!, DocumentsContract.getDocumentId(uri), name.trim(), parent, null)
    }

    /** Identyfikator elementu listy; null = „..”, cały udostępniony folder albo plik, którego już nie ma. */
    private fun idOf(context: Context, item: FSElement): String? = when (item) {
        is SafFolder -> item.documentId.takeIf { item.parentLink == null && item.parent != null }
        is SafFile -> current(context, item)
        else -> null
    }

    private fun doc(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(treeUri(), id)

    private class Child(val id: String, val name: String, val dir: Boolean, val size: Long)

    private fun children(resolver: ContentResolver, id: String): List<Child> {
        val out = ArrayList<Child>()
        query(resolver, DocumentsContract.buildChildDocumentsUriUsingTree(treeUri(), id)) { c ->
            // lista jeszcze pobierana, z błędem albo bez identyfikatora: niepełna kopia udawałaby całą
            if (c.extras.getBoolean(DocumentsContract.EXTRA_LOADING) || c.extras.getString(DocumentsContract.EXTRA_ERROR) != null) throw FSException(FSException.REASON.UNKNOWN)
            out.add(Child(c.getString(0) ?: throw FSException(FSException.REASON.UNKNOWN), c.getString(1) ?: c.getString(0),
                c.getString(2) == Document.MIME_TYPE_DIR, if (c.isNull(4)) -1L else c.getLong(4)))
        } ?: throw FSException(FSException.REASON.PERMISSION)
        return out
    }

    override fun read(context: Context, file: FSFile): java.io.InputStream? =
        (file as SafFile).documentId?.let { context.contentResolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(treeUri(), it)) }

    override fun delete(context: Context, item: FSElement): Boolean =
        idOf(context, item)?.let { remove(context.contentResolver, it, item is SafFolder) } ?: false

    /** Najpierw całość (dowiązanie do folderu znika wtedy bez zawartości celu); dostawca, który usuwa tylko puste foldery (Termux) – od środka. */
    private fun remove(resolver: ContentResolver, id: String, dir: Boolean): Boolean {
        fun go() = try {
            DocumentsContract.deleteDocument(resolver, doc(id))
        } catch (e: Exception) {   // dostawca: FileNotFound, Security, UnsupportedOperation, IllegalState…
            false
        }
        if (go()) return true
        if (!dir) return false
        val inside = try { children(resolver, id) } catch (e: FSException) { return false }
        return inside.isNotEmpty() && inside.all { remove(resolver, it.id, it.dir) } && go()
    }

    override fun rename(context: Context, item: FSElement, name: String): FSElement? {
        val n = name.trim()
        val parent = parentOf(item) ?: return null
        if (n.isEmpty() || n == "." || n == ".." || '/' in n) return null
        val resolver = context.contentResolver
        val id = idOf(context, item) ?: return null
        if (children(resolver, parent.documentId).any { it.name == n || it.id != id && it.name.equals(n, ignoreCase = true) }) throw FileAlreadyExistsException(n)
        val renamed = try { DocumentsContract.renameDocument(resolver, doc(id), n) } catch (e: Exception) { null }   // Termux i inni bez zmiany nazwy: kopia
        val new = if (renamed != null) DocumentsContract.getDocumentId(renamed) else moveByCopy(resolver, id, item, parent.documentId, n)
        return element(resolver, item, new, n, parent)
    }

    override fun transfer(context: Context, item: FSElement, to: FSFolder, move: Boolean): FSElement? {
        val parent = parentOf(item) ?: return null
        val dir = item is SafFolder
        val resolver = context.contentResolver
        val id = idOf(context, item) ?: return null
        val target = to as SafFolder
        if (dir && generateSequence(target) { it.parent }.any { it.documentId == id }) return null   // folder w samym sobie
        val there = children(resolver, target.documentId)
        fun taken(n: String) = there.any { it.name.equals(n, ignoreCase = true) }
        if (move && taken(item.getName())) throw FileAlreadyExistsException(item.getName())
        val name = if (move) item.getName() else freeName(item.getName(), dir) { taken(it) }
        val moved = if (!move) null else try {
            DocumentsContract.moveDocument(resolver, doc(id), doc(parent.documentId), doc(target.documentId))
        } catch (e: Exception) {   // dostawca bez przenoszenia: kopia i usunięcie
            null
        }
        val new = if (moved != null) DocumentsContract.getDocumentId(moved)
        else if (move) moveByCopy(resolver, id, item, target.documentId, name)
        else copy(resolver, id, dir, target.documentId, name, sizeOf(resolver, id))
        return element(resolver, item, new, name, target)
    }

    /**
     * Dostawca bez zmiany nazwy i przenoszenia (Termux): plik przez kopię i usunięcie, a gdy oryginału nie da się usunąć, znika kopia.
     * Folder nie: kopia zgubiłaby dowiązania i prawa wykonywania, a oryginał byłby już usunięty.
     */
    private fun moveByCopy(resolver: ContentResolver, id: String, item: FSElement, parent: String, name: String): String {
        if (item is SafFolder) throw UnsupportedOperationException(name)
        val new = copy(resolver, id, false, parent, name, sizeOf(resolver, id))
        if (!remove(resolver, id, false)) { remove(resolver, new, false); throw FSException(FSException.REASON.PERMISSION) }
        return new
    }

    private fun sizeOf(resolver: ContentResolver, id: String): Long {
        var size = -1L
        query(resolver, doc(id)) { c -> if (!c.isNull(4)) size = c.getLong(4) }
        return size
    }

    /** Po identyfikatorach (dostawca może mieć w folderze dwa pliki o tej samej nazwie); bez nich po ścieżce. */
    override fun covers(item: FSElement, file: FSFile): Boolean = inPath(item, file) && when {
        file !is SafFile -> false
        item is SafFolder -> generateSequence(file.parent) { it.parent }.any { it.documentId == item.documentId }
        else -> (item as? SafFile)?.documentId.let { it == null || file.documentId == null || it == file.documentId }
    }

    override fun missing(context: Context, file: FSFile): Boolean {
        val id = (file as SafFile).documentId ?: return !fileExists(context, file)
        var there = false
        query(context.contentResolver, doc(id)) { there = true }
        return !there
    }

    private fun parentOf(item: FSElement): SafFolder? = (item as? SafFile)?.parent ?: (item as? SafFolder)?.parent

    /** Element po zmianie; nazwa od dostawcy (mógł ją poprawić). */
    private fun element(resolver: ContentResolver, item: FSElement, id: String, name: String, parent: SafFolder): FSElement {
        var shown = name
        query(resolver, doc(id)) { c -> c.getString(1)?.let { shown = it } }
        return if (item is SafFile) SafFile(tree!!, id, shown, parent, item.lastModified, item.sizeBytes) else SafFolder(tree!!, id, shown, parent, null)
    }

    /** Kopia pliku albo folderu z zawartością; błąd, urwany odczyt ([size]) i pętla dowiązań ([depth]) usuwają niepełną kopię. */
    private fun copy(resolver: ContentResolver, id: String, dir: Boolean, parent: String, name: String, size: Long, depth: Int = 0): String {
        if (depth > MAX_DEPTH) throw FSException(FSException.REASON.UNKNOWN)
        val inside = if (dir) children(resolver, id) else emptyList()
        val uri = DocumentsContract.createDocument(resolver, doc(parent), if (dir) Document.MIME_TYPE_DIR else mime(name), name)
            ?: throw FSException(FSException.REASON.PERMISSION)
        val new = DocumentsContract.getDocumentId(uri)
        try {
            if (dir) for (c in inside) copy(resolver, c.id, c.dir, new, c.name, c.size, depth + 1)
            else (resolver.openInputStream(doc(id)) ?: throw FSException(FSException.REASON.PERMISSION)).use { i ->
                (resolver.openOutputStream(doc(new)) ?: throw FSException(FSException.REASON.PERMISSION)).use {
                    if (UriBridge.pump(i, it) < size) throw FSException(FSException.REASON.UNKNOWN)
                }
            }
        } catch (e: Exception) {
            remove(resolver, new, dir)
            throw e
        }
        return new
    }

    /** Nieznane rozszerzenia jako octet-stream – dostawca nie dopisze wtedy własnego (np. „.txt”). */
    private fun mime(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase(Locale.ROOT)) ?: "application/octet-stream"

    override fun download(context: Context, file: FSFile, listener: DownloadListener?) {
        val f = file as SafFile
        val id = current(context, f) ?: throw FSException(FSException.REASON.NOTFOUND)
        val local = File(f.localPath ?: throw FSException(FSException.REASON.UNKNOWN))
        val tmp = File(local.path + ".part")
        try {
            val input = context.contentResolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(treeUri(), id))
                ?: throw FSException(FSException.REASON.PERMISSION)
            input.use { i -> FileOutputStream(tmp).use { UriBridge.pump(i, it) } }
            if (!tmp.renameTo(local)) {
                local.delete()
                if (!tmp.renameTo(local)) throw FSException(FSException.REASON.UNKNOWN)
            }
            f.lastModified = lastModified(context, f)
        } catch (e: FSException) {
            throw e
        } catch (e: SecurityException) {
            throw FSException(FSException.REASON.PERMISSION)
        } catch (e: Exception) {
            throw FSException(e.toString(), FSException.REASON.UNKNOWN)
        } finally {
            tmp.delete()
        }
    }

    override fun upload(context: Context, file: FSFile, listener: UploadListener?) {
        val f = file as SafFile
        try {
            val existing = current(context, f)
            if (existing == null || !replaceViaTemp(context, f, existing)) {
                val id = existing ?: create(context, f) ?: throw FSException(FSException.REASON.PERMISSION)
                write(context, DocumentsContract.buildDocumentUriUsingTree(treeUri(), id), f.localPath)
            }
            f.lastModified = lastModified(context, f)
        } catch (e: FSException) {
            throw e
        } catch (e: SecurityException) {
            throw FSException(FSException.REASON.PERMISSION)
        } catch (e: Exception) {
            throw FSException(e.toString(), FSException.REASON.UNKNOWN)
        }
    }

    private fun write(context: Context, uri: android.net.Uri, localPath: String?) {
        val out = UriBridge.openForWrite(context.contentResolver, uri) ?: throw FSException(FSException.REASON.PERMISSION)
        out.use { o -> FileInputStream(localPath).use { UriBridge.pump(it, o) } }
    }

    /**
     * AUD-A (2.3.0): nadpisanie istniejącego pliku bez ryzyka obcięcia – treść do dokumentu tymczasowego w tym samym
     * folderze, potem zamiana nazw (oryginał → .bak, tymczasowy → nazwa, usunięcie .bak). Błąd zapisu zostawia oryginał.
     * false = dostawca nie obsługuje tworzenia/zmiany nazwy (zwykły zapis „wt”, jak wcześniej).
     */
    private fun replaceViaTemp(context: Context, f: SafFile, id: String): Boolean {
        val parent = f.parent ?: return false
        val r = context.contentResolver
        val name = f.getName()
        val orig = DocumentsContract.buildDocumentUriUsingTree(treeUri(), id)
        val tmp = try {
            DocumentsContract.createDocument(r, DocumentsContract.buildDocumentUriUsingTree(treeUri(), parent.documentId),
                "application/octet-stream", ".$name.code-ide-tmp")
        } catch (e: Exception) { null } ?: return false
        try {
            write(context, tmp, f.localPath)
        } catch (e: Exception) {
            try { DocumentsContract.deleteDocument(r, tmp) } catch (_: Exception) {}
            throw e   // oryginał nietknięty
        }
        val bak = try { DocumentsContract.renameDocument(r, orig, ".$name.code-ide-bak") } catch (e: Exception) { null }
        if (bak == null) {   // bez zmiany nazwy: zwykły zapis, tymczasowy usunięty
            try { DocumentsContract.deleteDocument(r, tmp) } catch (_: Exception) {}
            return false
        }
        val done = try { DocumentsContract.renameDocument(r, tmp, name) } catch (e: Exception) { null }
        if (done == null) {   // przywróć oryginał
            // audyt 2.3.0: tymczasowy (nowa treść) usuwany tylko po przywróceniu oryginału – inaczej zostaje w folderze
            val restored = try { DocumentsContract.renameDocument(r, bak, name) != null } catch (_: Exception) { false }
            if (restored) try { DocumentsContract.deleteDocument(r, tmp) } catch (_: Exception) {}
            throw FSException(FSException.REASON.UNKNOWN)
        }
        try { DocumentsContract.deleteDocument(r, bak) } catch (_: Exception) {}
        f.documentId = DocumentsContract.getDocumentId(done)
        return true
    }

    override fun fileExists(context: Context, file: FSFile): Boolean = resolve(context, file as SafFile) != null

    override fun lastModified(context: Context, file: FSFile): Long {
        val id = resolve(context, file as SafFile) ?: return 0L
        var time = 0L
        query(context.contentResolver, DocumentsContract.buildDocumentUriUsingTree(treeUri(), id)) { c ->
            if (!c.isNull(3)) time = c.getLong(3)
        }
        return time
    }

    /**
     * AUD6: identyfikator sprawdzony przed odczytem i zapisem. Nieaktualny (inna aplikacja przeniosła albo zapisała plik od nowa) –
     * wyszukanie po nazwie w folderze; null = pliku już nie ma (zapis utworzy go od nowa).
     */
    private fun current(context: Context, file: SafFile): String? {
        val id = file.documentId ?: return resolve(context, file)
        val parent = file.parent ?: return id
        var valid = false
        query(context.contentResolver, DocumentsContract.buildDocumentUriUsingTree(treeUri(), id)) { valid = true }
        if (valid) return id
        var found: String? = null
        query(context.contentResolver, DocumentsContract.buildChildDocumentsUriUsingTree(treeUri(), parent.documentId)) { c ->
            if (found == null && file.getName() == c.getString(1) && c.getString(2) != Document.MIME_TYPE_DIR) found = c.getString(0)
        } ?: return id   // folder niedostępny: błąd z właściwym powodem zgłosi odczyt albo zapis
        file.documentId = found
        return found
    }

    /** Identyfikator dokumentu; dla pliku utworzonego w oknie zapisu – wyszukanie po nazwie w folderze. */
    private fun resolve(context: Context, file: SafFile): String? {
        file.documentId?.let { return it }
        val parent = file.parent ?: return null
        var found: String? = null
        query(context.contentResolver, DocumentsContract.buildChildDocumentsUriUsingTree(treeUri(), parent.documentId)) { c ->
            if (found == null && file.getName() == c.getString(1) && c.getString(2) != Document.MIME_TYPE_DIR) found = c.getString(0)
        }
        file.documentId = found
        return found
    }

    private fun create(context: Context, file: SafFile): String? {
        val parent = file.parent ?: return null
        val uri = DocumentsContract.createDocument(context.contentResolver,
            DocumentsContract.buildDocumentUriUsingTree(treeUri(), parent.documentId), mime(file.getName()), file.getName()) ?: return null
        val id = DocumentsContract.getDocumentId(uri)
        file.documentId = id
        return id
    }

    companion object {
        private const val serialVersionUID = 20261213L
        private const val MAX_DEPTH = 32
        private val COLUMNS = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE)

        /** Zapytanie o dokumenty; null, gdy dostawca odmówił (brak zgody, folder usunięty). */
        internal fun query(resolver: ContentResolver, uri: Uri, row: (Cursor) -> Unit): Unit? = try {
            resolver.query(uri, COLUMNS, null, null, null)?.use { c -> while (c.moveToNext()) row(c) }
        } catch (e: SecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}

/** Plik w folderze SAF; [documentId] == null – plik jeszcze nie istnieje (okno „Zapisz jako”). */
class SafFile(
    val tree: String,
    var documentId: String?,
    private val fileName: String,
    val parent: SafFolder?,
    modified: Long,
    private val size: Long,
) : FSFile(modified) {
    override fun getName(): String = fileName
    override fun getPath(): String = (parent?.getDisplayPath()?.trimEnd('/') ?: "") + "/" + fileName
    override fun getDisplayPath(): String = getPath()
    override fun getSize(): String = if (size < 0) "" else SafTrees.size(size)
    internal val sizeBytes: Long get() = size

    companion object { private const val serialVersionUID = 20261213L }
}

/** Folder SAF; [link] != null oznacza pozycję „..” wskazującą ten folder. */
class SafFolder(
    val tree: String,
    val documentId: String,
    private val title: String,
    val parent: SafFolder?,
    private val link: String?,
) : FSFolder(0L) {
    fun asParentLink(): SafFolder = SafFolder(tree, documentId, title, parent, "..")
    internal val folderTitle: String get() = title
    internal val parentLink: String? get() = link

    override fun getName(): String = link ?: title
    override fun getPath(): String = (parent?.getPath()?.trimEnd('/') ?: "") + "/" + title
    override fun getDisplayPath(): String = getPath()

    companion object { private const val serialVersionUID = 20261213L }
}
