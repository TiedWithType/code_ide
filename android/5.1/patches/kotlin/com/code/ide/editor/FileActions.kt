package com.code.ide.editor

import com.code.ide.textops.LineActions
import com.code.ide.textops.SaveTidy
import com.code.ide.ui.Notice
import com.code.ide.util.AppLog
import com.code.ide.CodeActivity

import android.app.AlertDialog
import com.code.ide.document.Document
import com.code.ide.ui.AppText
import com.code.ide.syntax.Mode
import com.code.ide.syntax.ModeProvider
import com.code.ide.document.Encoding
import com.code.ide.extension.SyntaxOffer
import com.code.ide.files.FileDialog
import com.code.ide.fs.exception.FSException
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FileSystem
import com.code.ide.fs.implementation.local.LocalFileSystem
import com.code.ide.fs.implementation.recent.RecentFileSystem
import com.code.ide.fs.tasks.DownloadFileTask
import com.code.ide.fs.tasks.FileExistsTask
import com.code.ide.fs.tasks.InitializationTask
import com.code.ide.fs.tasks.ModifiedTask
import com.code.ide.fs.tasks.UploadFileTask
import com.code.ide.fs.tasks.listeners.DownloadListener
import com.code.ide.fs.tasks.listeners.FileExistsListener
import com.code.ide.fs.tasks.listeners.InitializationListener
import com.code.ide.fs.tasks.listeners.ModifiedListener
import com.code.ide.fs.tasks.listeners.UploadListener
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui
import com.code.ide.ui.CloseFileDialogUi
import com.code.ide.document.LargeFileGuard
import com.code.ide.document.StateIo
import com.code.ide.storage.FileSystemChooser
import com.code.ide.storage.SafFileSystem
import java.io.File

/**
 * Akcje dokumentów: nowy, zamknij, stan kart. Otwieranie ([Open]), zapis ([Save]) i sprawdzanie zmian na dysku
 * ([verifyChanges]) idą krokami (każdy krok: wybór systemu plików → inicjalizacja →
 * okno plików → pobranie/wysłanie; brak danych = kolejny krok, potem execute() od nowa).
 */
object FileActions {
    private fun docs(a: CodeActivity): ArrayList<Document> {
        @Suppress("UNCHECKED_CAST")
        return a.openDocuments as ArrayList<Document>
    }

    /** Nowy pusty dokument (UTF-8) jako ostatnia karta. */
    @JvmStatic
    fun newDocument(a: CodeActivity) {
        val list = docs(a)
        list.add(Document(a.applicationContext))
        EditorDocs.change(a, list.size - 1, true)
        Notice.show(a.applicationContext, AppUi.text(a, "file_management_new_file"), ms = Notice.SHORT, group = "file_new", many = { AppUi.text(a, "file_new_many", it) })
        EditorToolbar.tabs(a)
    }

    /** Zamknięcie karty [i]; przy niezapisanych zmianach pytanie: zapisz i zamknij / zamknij bez zapisu / anuluj. */
    @JvmStatic
    fun close(a: CodeActivity, i: Int) {
        val d = docs(a).getOrNull(i) ?: return
        if (empty(a)) return
        if (!d.changed()) return closeNow(a, i)
        val b = CloseFileDialogUi.setMessage(CloseFileDialogUi.setTitle(AlertDialog.Builder(a)), d)
            .setNeutralButton(AppUi.text(a, "close_without_saving")) { _, _ -> closeNow(a, i) }
            .setPositiveButton(AppUi.text(a, "save_and_close")) { _, _ -> saveAndClose(a, i) }
            .setNegativeButton(AppUi.text(a, "generic_cancel"), null)
        AppUi.show(b)
    }

    /** Tylko pusta karta bez pliku: nie ma czego zamykać. */
    fun empty(a: CodeActivity): Boolean = docs(a).singleOrNull()?.let { it.getPath() == null && it.textLength() == 0 } == true

    /** Zamyka kartę bez pytania; ostatnia zamknięta zostawia pusty dokument. */
    @JvmStatic
    fun closeNow(a: CodeActivity, i: Int, message: String? = "file_closed") {
        val list = docs(a)
        val name = list.getOrNull(i)?.getName() ?: return
        list.removeAt(i)
        if (list.isEmpty()) {
            list.add(Document(a.applicationContext))
            a.currentDocument = 0
        } else if (i <= a.currentDocument) {
            a.currentDocument--
        }
        a.currentDocument = a.currentDocument.coerceIn(0, list.size - 1)
        EditorDocs.change(a, a.currentDocument, false)
        if (message != null) Notice.show(a.applicationContext, AppUi.text(a, message, name), ms = Notice.SHORT, group = "file_closed", many = { AppUi.text(a, "file_closed_many", it) })
        EditorToolbar.tabs(a)
    }

    /** Po zapisie z „zapisz i zamknij”: zamyka dokument, jeśli zapis się udał (brak zmian). */
    @JvmStatic
    fun closeSaved(a: CodeActivity, d: Document) {
        if (d.changed()) return
        val i = docs(a).indexOf(d)
        if (i < 0) return
        closeNow(a, i, "file_saved_closed")
        saveState(a)
    }

    /** Karty i bieżąca karta → tabs.dat (serializacja Javy, zgodność między wydaniami 2.x sprawdza serial_compat.sh). */
    @JvmStatic
    fun saveState(a: CodeActivity) {
        try {
            val state = HashMap<String, Any?>()
            state["openDocuments"] = a.openDocuments
            state["currentDocument"] = a.currentDocument
            state["stateVersion"] = 1
            StateIo.write(a.applicationContext, state, "tabs.dat")
            // AUD-B: pliki wymiany zamkniętych kart (po zapisie stanu żadna karta ich nie wskazuje)
            com.code.ide.compat.PieceTable.pruneSpills(a.openDocuments.mapNotNull { it.spillFile() })
        } catch (e: Exception) {
        } catch (e: OutOfMemoryError) {   // BUF3: brak pamięci przy zapisie stanu nie zamyka aplikacji
            AppLog.e("CodeIDE", "saveState: OOM", e)
        }
    }

    /** Zamyka inne karty z tym samym plikiem co [d] (po „zapisz jako” na istniejącą ścieżkę); niezapisana zostaje jako karta bez pliku. */
    @JvmStatic
    fun removeOtherCopies(a: CodeActivity, d: Document) {
        val path = d.getPath() ?: return
        val target = try { File(path).canonicalFile } catch (e: Exception) { return }
        docs(a).removeAll { o ->
            val same = o !== d && o.getPath()?.let { p -> try { File(p).canonicalFile == target } catch (e: Exception) { false } } == true
            if (same && o.changed()) { o.setFile(null); false } else same
        }
    }

    /** Karty plików usuniętych z listy: bez zmian – zamknięte; ze zmianami (albo [keep]) – zostają jako niezapisane, bez pliku. */
    fun deleted(a: CodeActivity, keep: Boolean, gone: (FSFile) -> Boolean) {
        val hit = docs(a).filter { it.getFile()?.let(gone) == true }
        if (hit.isEmpty()) return
        val (left, closed) = hit.partition { keep || it.changed() }
        for (d in left) { d.setFile(null); d.setChanged(true) }
        for (d in closed) closeNow(a, docs(a).indexOf(d), null)
        if (left.isNotEmpty()) { EditorDocs.change(a, a.currentDocument, true); EditorToolbar.tabs(a) }
        saveState(a)
    }

    /** Pliki kart, które [covers] (przed zmianą nazwy albo przeniesieniem). */
    fun openFiles(a: CodeActivity, covers: (FSFile) -> Boolean): List<FSFile> = docs(a).mapNotNull { it.getFile() }.filter(covers)

    /** Karty przeniesionych plików wskazują nowe miejsce; nieodnaleziony plik – karta zostaje jako niezapisana. */
    fun moved(a: CodeActivity, files: List<Pair<FSFile, FSFile?>>) {
        if (files.isEmpty()) return
        for (d in docs(a)) {
            val to = files.firstOrNull { it.first === d.getFile() }
            // inna karta z tym miejscem (jej plik zniknął wcześniej): bez pliku, żeby nie zapisała się na przeniesionym
            val replaced = to == null && d.getFile()?.localPath.let { p -> p != null && files.any { it.second?.localPath == p } }
            if (to == null && !replaced) continue
            d.setFile(to?.second)
            if (to?.second == null) d.setChanged(true)
        }
        EditorDocs.change(a, a.currentDocument, true)
        EditorToolbar.tabs(a)
        saveState(a)
    }

    /** Karty bez własnych zmian wczytują treść zapisaną poza edytorem ([files]: kopia robocza → czas zapisu). */
    fun reread(a: CodeActivity, files: Map<String, Long>) {
        val cur = current(a); var again = false
        for (d in docs(a)) {
            val file = d.getFile() ?: continue
            val time = files[file.localPath] ?: continue
            if (d.changed()) continue
            try { d.load(a, false) } catch (e: Exception) { AppLog.e("CodeIDE", "", e); continue }   // zostaje pytanie „zmieniony na dysku”
            file.lastModified = time
            if (d === cur) again = true
        }
        if (again) EditorDocs.change(a, a.currentDocument, true)
        saveState(a)
    }

    // ---- otwieranie i zapis ----

    /** Otwórz: wybór systemu plików i pliku. */
    @JvmStatic
    fun open(a: CodeActivity) = Open(a, null, null).execute()

    /** Otwórz wskazany plik (intencja, ostatnie, okno plików). */
    @JvmStatic
    fun open(a: CodeActivity, file: FSFile?) = Open(a, file?.fileSystem, file).execute()

    /** Otwiera plik znaleziony w folderze ([fs]); [then] po pokazaniu jego karty. */
    fun open(a: CodeActivity, fs: FileSystem, file: FSFile, then: () -> Unit = {}) {
        file.fileSystem = fs
        file.isDownloaded = false   // ten sam wynik dotknięty drugi raz: kopia robocza mogła zniknąć albo być stara
        fs.updateLocalPath(a, file)
        Open(a, fs, file, then = then).execute()
    }

    /**
     * Zapisz: plik dokumentu bez pytań; nowy dokument – okno pliku w zapamiętanym systemie plików (wybór tylko
     * za pierwszym razem). Zapisz jako ([saveAs]): zawsze wybór systemu plików i pliku.
     */
    @JvmStatic
    fun save(a: CodeActivity, saveAs: Boolean) {
        val d = current(a) ?: return
        if (saveAs) return Save(a, d, null, null, false).execute()
        if (!d.changed()) return
        Save(a, d, d.getFile()?.fileSystem ?: lastFileSystem(a), d.getFile(), false).execute()
    }

    /** Zapisuje zmieniony plik bieżącej karty; [then] tylko po udanym zapisie, zamiast komunikatu. */
    fun save(a: CodeActivity, then: () -> Unit) {
        val d = current(a) ?: return
        Save(a, d, d.getFile()?.fileSystem ?: return, d.getFile(), false, then).execute()
    }

    /** „Zapisz i zamknij” z okna zamknięcia karty [i]. */
    @JvmStatic
    fun saveAndClose(a: CodeActivity, i: Int) {
        val d = docs(a).getOrNull(i) ?: return
        Save(a, d, d.getFile()?.fileSystem ?: lastFileSystem(a), d.getFile(), true).execute()
    }

    private fun current(a: CodeActivity): Document? {
        val list = docs(a)
        if (list.isEmpty()) return null
        a.currentDocument = a.currentDocument.coerceIn(0, list.size - 1)
        return list[a.currentDocument]
    }

    /** „Porządkuj przy zapisie”: bieżąca karta przez edytor (cofanie jak każda edycja), inna (zapis przy zamykaniu) w dokumencie. */
    private fun tidy(a: CodeActivity, d: Document) {
        val e = a.textEditor
        if (!SaveTidy.enabled(a) || d.isLocked() || !LineActions.writable(e)) return
        val trim = SaveTidy.trims(d.getSyntaxName(a), d.getExtension())
        if (current(a) === d) SaveTidy.edit(e.text, e.selectionStart, e.selectionEnd, trim)?.let { LineActions.apply(e, it) }
        else SaveTidy.edit(d.getTextSequence(), d.getSelectionStart(), d.getSelectionEnd(), trim)?.let {
            d.replace(it.start, it.end, it.text)
            d.setSelection(it.selStart, it.selEnd)
        }
    }

    /** Indeks karty z tym samym plikiem lokalnym albo -1. */
    @JvmStatic
    fun indexOfFile(a: CodeActivity, file: FSFile): Int =
        docs(a).indexOfFirst { d -> d.getFile()?.let { f -> f.localPath != null && f.localPath == file.localPath } == true }

    /** Od tylu bajtów albo znaków plik czyta i zapisuje wątek w tle. */
    private const val BIG = 1_000_000
    private const val PREFS = "file_actions"
    private const val LAST_FS = "last_file_system"

    /** Ostatnio wybrany system plików (UID w ustawieniach), o ile nadal jest na liście. */
    private fun lastFileSystem(a: CodeActivity): FileSystem? {
        val uid = a.getSharedPreferences(PREFS, 0).getString(LAST_FS, null) ?: return null
        return FileSystem.getFileSystems(a).firstOrNull { it !is RecentFileSystem && it.getUID() == uid }
    }

    private fun remember(a: CodeActivity, fs: FileSystem) {
        if (fs is RecentFileSystem || (fs is SafFileSystem && fs.tree == null)) return   // „Ostatnie”, „Dodaj folder…”
        a.getSharedPreferences(PREFS, 0).edit().putString(LAST_FS, fs.getUID()).apply()
    }

    private fun chooseFileSystem(a: CodeActivity, then: (FileSystem) -> Unit) {
        val list = FileSystem.getFileSystems(a)
        if (list.size == 1) return then(list[0])
        FileSystemChooser.show(a) { fs -> remember(a, fs); then(fs) }
    }

    private fun initialize(a: CodeActivity, fs: FileSystem, action: CodeActivity.Action) {
        InitializationTask(a, fs, true, object : InitializationListener {
            override fun initializationResult(result: FileSystem.INIT) {
                when (result) {
                    FileSystem.INIT.FAILED -> Notice.show(a, AppUi.text(a, "error_connecting"))
                    FileSystem.INIT.SUCCESS -> action.execute()
                    FileSystem.INIT.WAIT -> a.setCompatAction(action)
                    else -> {}
                }
            }
        }).execute()
    }

    private fun failed(a: CodeActivity, title: String, e: FSException?, message: String) =
        Notice.show(a, if (e?.reason == FSException.REASON.PERMISSION) AppUi.text(a, "error_permission_denied_msg") else message, title)

    class Open(private val a: CodeActivity, private var fs: FileSystem?, private var file: FSFile?, private val reload: Boolean = false, private val then: () -> Unit = {}) : CodeActivity.Action {
        override fun execute() {
            val fs = fs ?: return chooseFileSystem(a) { this.fs = it; execute() }
            if (!fs.isInitialized(a)) return initialize(a, fs, this)
            val file = file ?: return FileDialog(a, FileDialog.DialogType.OPEN, fs, null)
                .apply { setOnFileSelectedListener { this@Open.file = it; execute() } }.show()
            if (!file.isDownloaded) return DownloadFileTask(a, fs, file, object : DownloadListener {
                override fun downloadFailed(e: FSException?) {
                    EditorDrawer.progress(a, false, 0, 0); failed(a, AppUi.text(a, "error_open_failed"), e, AppUi.text(a, "error_open_failed_msg"))
                }
                override fun downloadSuccessful() { EditorDrawer.progress(a, false, 0, 0); execute() }
                override fun progress(done: Long, total: Long) = EditorDrawer.progress(a, true, done.toInt(), total.toInt())
            }).execute()
            if (com.code.ide.files.FileKinds.refusesOpen(file.getName(), file.localPath)) {   // FILE1: jak wyszarzony na liście
                Notice.show(a, AppUi.text(a, "file_binary_refused", file.getName()))
                return
            }
            if (file.fileSystem == null && fs !is RecentFileSystem) file.fileSystem = fs   // późniejszy zapis bez pytania
            if (ready == null && indexOfFile(a, file) == -1 && File(file.localPath.orEmpty()).length() > BIG) {   // duży plik czyta wątek w tle
                EditorDrawer.progress(a, true, 0, 0)
                Thread({
                    val d = Document(file, Encoding.utf8())
                    val e = try { d.load(a, false); null } catch (e: Exception) { e }
                    Ui.main.post {
                        EditorDrawer.progress(a, false, 0, 0)
                        if (a.isFinishing || a.isDestroyed) return@post
                        if (e == null) { ready = d; execute() } else { AppLog.e("CodeIDE", "", e); LargeFileGuard.report(a.applicationContext, e, AppUi.text(a, "error_opening")) }
                    }
                }, "open").start()
                return
            }
            try {
                load(file)
                then()
            } catch (e: Exception) {
                AppLog.e("CodeIDE", "", e)
                LargeFileGuard.report(a.applicationContext, e, AppUi.text(a, "error_opening"))
            }
        }

        /** Karta z treścią wczytaną w tle. */
        private var ready: Document? = null

        private fun load(file: FSFile) {
            RecentFileSystem.addToRecentFiles(file, a)
            val list = docs(a)
            val open = indexOfFile(a, file)
            if (open != -1) {   // już otwarty: niezapisane zmiany porzuca tylko „przeładuj” po zmianie na dysku
                if (reload || !list[open].changed()) list[open].load(a, false)
                EditorDocs.change(a, open, true)
                if (reload) FormatAction.expand(a, list[open])
                return
            }
            val cur = current(a)
            val reuse = cur != null && cur.getFile() == null && !cur.changed() && cur.textLength() == 0
            ready?.let { d ->
                if (reuse) { list[list.indexOf(cur!!)] = d; EditorController.update(a, false) } else { list.add(d); EditorDocs.change(a, list.size - 1, true) }
                return shown(d)
            }
            val d = if (reuse) cur!!.also { it.setFile(file); it.resetSyntax(true) } else Document(file, Encoding.utf8())
            try {
                d.load(a, false)
            } catch (e: Exception) {
                if (reuse) d.setFile(null)
                throw e
            }
            if (reuse) EditorController.update(a, false)
            else { list.add(d); EditorDocs.change(a, list.size - 1, true) }
            shown(d)
        }

        private fun shown(d: Document) {
            EditorToolbar.tabs(a)
            saveState(a)
            EditorToolbar.update(a)
            if (a.syntaxHighlighting) SyntaxOffer.check(a, d)
            FormatAction.expand(a, d)
        }
    }

    /** New file: "untitled.<extension of the current syntax>", e.g. syntax forced to HTML → bez_nazwy.html. */
    fun newFileName(d: Document): String {
        val base = AppText.untitled().trim().lowercase().replace(Regex("\\s+"), "_")
        return ModeProvider.instance.getMode(d.getSyntaxName(null))?.suggestedName(base) ?: Mode.suggestedName(null, base)
    }

    class Save(
        private val a: CodeActivity, private val d: Document,
        private var fs: FileSystem?, private var file: FSFile?, private val closeAfter: Boolean,
        private val then: (() -> Unit)? = null,
    ) : CodeActivity.Action {
        private var overwrite = false
        private var formatted = false

        override fun execute() {
            val fs = fs ?: return chooseFileSystem(a) { this.fs = it; execute() }
            if (!fs.isInitialized(a)) return initialize(a, fs, this)
            val file = file ?: return FileDialog(a, FileDialog.DialogType.SAVE, fs, null).apply {
                setSuggestedName(if (d.getFile() != null) d.getName() else newFileName(d))
                setOnFileSelectedListener { this@Save.file = it; execute() }
            }.show()
            val changedPath = d.getFile()?.getPath() != file.getPath()
            if (!overwrite && changedPath) return FileExistsTask(a, fs, file, object : FileExistsListener {
                override fun fileExists() {
                    AppUi.confirm(a, AppUi.text(a, "file_management_file_exists"), AppUi.text(a, "file_management_file_exists_msg"), AppUi.text(a, "file_management_overwrite")) { overwrite = true; execute() }
                }
                override fun noSuchFile() { overwrite = true; execute() }
            }).execute()
            if (!formatted) {
                formatted = true
                // cel zapisu, nie dotychczasowy plik: liczą się ustawienia projektu z nowego folderu
                if (FormatAction.onSave(a, d, file.getName().orEmpty(), if (fs is LocalFileSystem) file.getPath() else null) { overwrite = true; execute() }) return
            }
            try {
                file.fileSystem = fs
                remember(a, fs)
                d.setFile(file)
                tidy(a, d)
                val saved = d.textVersion()
                val write = d.saving()
                fun upload() = UploadFileTask(a, fs, file, object : UploadListener {
                    override fun progress(done: Long, total: Long) = EditorDrawer.progress(a, true, done.toInt(), total.toInt())
                    override fun uploadFailed(e: FSException?) {
                        EditorDrawer.progress(a, false, 0, 0); failed(a, AppUi.text(a, "error_save_failed"), e, AppUi.text(a, "error_save_failed_msg"))
                    }
                    override fun uploadSuccessful() {
                        d.setChanged(d.textVersion() != saved)   // zmiany wpisane w trakcie wysyłania zostają niezapisane
                        EditorDrawer.progress(a, false, 0, 0)
                        EditorDocs.save(a)
                        EditorToolbar.tabs(a)
                        if (changedPath) {
                            EditorLook.spellAndFont(a)
                            a.syntaxHighlight()
                            removeOtherCopies(a, d)
                            EditorDocs.change(a, docs(a).indexOf(d), true)
                        }
                        if (then != null) return then.invoke()
                        Notice.show(a, file.getDisplayPath(), AppUi.text(a, "generic_saved"), ms = Notice.SHORT)
                        if (closeAfter) closeSaved(a, d)
                    }
                }).execute()
                if (d.textLength() < BIG) { write(); upload(); return }
                EditorDrawer.progress(a, true, 0, 0)
                Thread({
                    var mine = false
                    val e = try { mine = write(); null } catch (e: Exception) { e }
                    Ui.main.post { EditorDrawer.progress(a, false, 0, 0); if (e != null) unwritten(e) else if (mine) upload() }
                }, "save").start()
            } catch (e: Exception) { unwritten(e) }
        }

        private fun unwritten(e: Exception) {
            AppLog.e("CodeIDE", "", e)
            Notice.show(a, AppUi.text(a, "error_save_failed_msg"), AppUi.text(a, "error_save_failed"))
        }
    }

    /** Po powrocie do aplikacji: plik zmieniony na dysku → „przeładuj / ignoruj”. */
    @JvmStatic
    fun verifyChanges(a: CodeActivity) {
        val d = current(a) ?: return
        val file = d.getFile() ?: return
        val fs = file.fileSystem ?: return
        ModifiedTask(a, fs, file, object : ModifiedListener {
            override fun fileModified(time: Long) {
                if (time == -1L || time <= file.lastModified || a.isFinishing) return
                val message = AppUi.text(a, "file_management_file_changed_on_disk")
                    .replace("\$file\$", file.getPath())
                AppUi.show(AppUi.title(AlertDialog.Builder(a), AppUi.text(a, "file_management_file_changed"))
                    .setMessage(message)
                    .setPositiveButton(AppUi.text(a, "generic_reload")) { _, _ -> file.isDownloaded = false; Open(a, fs, file, true).execute() }
                    .setNegativeButton(AppUi.text(a, "generic_ignore")) { _, _ -> file.lastModified = time })
            }
        }).execute()
    }
}
