package com.code.ide.editor

import android.app.AlertDialog
import com.code.ide.CodeActivity
import com.code.ide.browser.FileDialog
import com.code.ide.document.Document
import com.code.ide.document.LargeFileGuard
import com.code.ide.document.TabsFile
import com.code.ide.extension.SyntaxOffer
import com.code.ide.files.FSException
import com.code.ide.files.FSFile
import com.code.ide.files.FileSystem
import com.code.ide.files.FileSystemChooser
import com.code.ide.files.FilesEngine
import com.code.ide.files.LocalFileSystem
import com.code.ide.files.RecentFileSystem
import com.code.ide.files.SafFileSystem
import com.code.ide.files.StorageAccess
import com.code.ide.syntax.Mode
import com.code.ide.syntax.ModeProvider
import com.code.ide.text.Encoding
import com.code.ide.ui.AppText
import com.code.ide.ui.AppUi
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import java.io.File

/**
 * Akcje dokumentów: nowy, zamknij, stan kart. Otwieranie ([Open]), zapis ([Save]) i sprawdzanie zmian na dysku
 * ([verifyChanges]) idą krokami (każdy krok: wybór systemu plików → inicjalizacja →
 * okno plików → pobranie/wysłanie; brak danych = kolejny krok, potem execute() od nowa).
 */
object FileActions {
    private fun docs(a: CodeActivity): ArrayList<Document> {
        @Suppress("UNCHECKED_CAST")
        return a.openDocuments
    }

    /** Nowy pusty dokument (UTF-8) jako ostatnia karta. */
    fun newDocument(a: CodeActivity) {
        val list = docs(a)
        list.add(Document(a.applicationContext))
        EditorDocs.change(a, list.size - 1, true)
        Notice.show(a.applicationContext, AppUi.text(a, "file_management_new_file"), ms = Notice.SHORT, group = "file_new", many = { AppUi.text(a, "file_new_many", it) })
        EditorToolbar.tabs(a)
    }

    /** Zamknięcie karty [i]; przy niezapisanych zmianach pytanie: zapisz i zamknij / zamknij bez zapisu / anuluj. */
    fun close(a: CodeActivity, i: Int) {
        val d = docs(a).getOrNull(i) ?: return
        if (empty(a)) return
        if (!d.changed()) return closeNow(a, i)
        val b = CloseFileDialogUi.setMessage(CloseFileDialogUi.setTitle(AlertDialog.Builder(a)), d)
            .setNeutralButton(AppUi.text(a, "close_without_saving")) { _, _ -> closeNow(a, docs(a).indexOf(d)) }   // karta mogła w tym czasie zmienić miejsce
            .setPositiveButton(AppUi.text(a, "save_and_close")) { _, _ -> saveAndClose(a, d) }
            .setNegativeButton(AppUi.text(a, "generic_cancel"), null)
        Dialogs.show(b)
    }

    /** Tylko pusta karta bez pliku: nie ma czego zamykać. */
    fun empty(a: CodeActivity): Boolean = docs(a).singleOrNull()?.let { it.getPath() == null && it.textLength() == 0 } == true

    /** Zamyka kartę bez pytania; ostatnia zamknięta zostawia pusty dokument. */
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
    fun closeSaved(a: CodeActivity, d: Document) {
        if (d.changed()) return
        val i = docs(a).indexOf(d)
        if (i < 0) return
        closeNow(a, i, "file_saved_closed")
        saveState(a)
    }

    /** Karty i bieżąca karta → tabs.dat ([TabsFile]); zaznaczenie i przewinięcie bieżącej karty z pola. */
    fun saveState(a: CodeActivity) {
        try {
            a.compatDocument()?.takeIf(a.textEditor::shows)?.let { EditorDocs.remember(a, it) }
            TabsFile.write(a.applicationContext, a.openDocuments, a.currentDocument)
            // AUD-B: pliki wymiany zamkniętych kart (po zapisie stanu żadna karta ich nie wskazuje)
            com.code.ide.text.PieceTable.pruneSpills(a.openDocuments.mapNotNull { it.spillFile() })
        } catch (e: Exception) {
        } catch (e: OutOfMemoryError) {   // BUF3: brak pamięci przy zapisie stanu nie zamyka aplikacji
            AppLog.e("CodeIDE", "saveState: OOM", e)
        }
    }

    /** Zamyka inne karty z tym samym plikiem co [d] (po „zapisz jako” na istniejącą ścieżkę); niezapisana zostaje jako karta bez pliku. */
    fun removeOtherCopies(a: CodeActivity, d: Document) {
        val path = d.getPath() ?: return
        val target = try { File(path).canonicalFile } catch (e: Exception) { return }
        docs(a).removeAll { o ->
            val same = o !== d && o.getPath()?.let { p -> try { File(p).canonicalFile == target } catch (e: Exception) { false } } == true
            if (same && o.changed()) { o.detach(); false } else same
        }
    }

    /** Karty plików usuniętych z listy: bez zmian – zamknięte; ze zmianami (albo [keep]) – zostają jako niezapisane, bez pliku. */
    fun deleted(a: CodeActivity, keep: Boolean, gone: (FSFile) -> Boolean) {
        val hit = docs(a).filter { it.getFile()?.let(gone) == true }
        if (hit.isEmpty()) return
        val (left, closed) = hit.partition { keep || it.changed() }
        for (d in left) d.detach()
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
            to?.second?.let(d::setFile) ?: d.detach()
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
            try { d.load(a) } catch (e: Exception) { AppLog.e("CodeIDE", "", e); continue }   // zostaje pytanie „zmieniony na dysku”
            file.lastModified = time
            if (d === cur) again = true
        }
        if (again) EditorDocs.change(a, a.currentDocument, true)
        saveState(a)
    }

    // ---- otwieranie i zapis ----

    /** Otwórz: wybór systemu plików i pliku. */
    fun open(a: CodeActivity) = Open(a, null, null).execute()

    /** Otwórz wskazany plik (intencja, ostatnie, okno plików). */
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

    /** „Zapisz i zamknij” z okna zamknięcia karty [d]. */
    private fun saveAndClose(a: CodeActivity, d: Document) {
        if (d !in docs(a)) return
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
        val trim = SaveTidy.trims(d.getSyntaxName(), d.getExtension())
        if (current(a) === d) SaveTidy.edit(e.text, e.selectionStart, e.selectionEnd, trim)?.let { LineActions.apply(e, it) }
        else SaveTidy.edit(d.getTextSequence(), d.getSelectionStart(), d.getSelectionEnd(), trim)?.let {
            d.replace(it.start, it.end, it.text)
            d.setSelection(it.selStart, it.selEnd)
        }
    }

    /** Indeks karty z tym samym plikiem lokalnym albo -1. */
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

    private fun initialize(a: CodeActivity, fs: FileSystem, action: StorageAccess.Waiting) {
        FilesEngine.initialize(a, fs) {
            when (it) {
                FileSystem.INIT.FAILED -> Notice.show(a, AppUi.text(a, "error_connecting"))
                FileSystem.INIT.SUCCESS -> action.execute()
                FileSystem.INIT.WAIT -> a.setCompatAction(action)
            }
        }
    }

    private fun failed(a: CodeActivity, title: String, e: Throwable?, message: String) =
        Notice.show(a, if ((e as? FSException)?.reason == FSException.REASON.PERMISSION) AppUi.text(a, "error_permission_denied_msg") else message, title)

    class Open(private val a: CodeActivity, private var fs: FileSystem?, private var file: FSFile?, private val reload: Boolean = false, private val then: () -> Unit = {}) : StorageAccess.Waiting {
        override fun execute() {
            val fs = fs ?: return chooseFileSystem(a) { this.fs = it; execute() }
            if (!fs.isInitialized(a)) return initialize(a, fs, this)
            val file = file ?: return FileDialog(a, FileDialog.DialogType.OPEN, fs, null)
                .apply { setOnFileSelectedListener { this@Open.file = it; execute() } }.show()
            if (!file.isDownloaded) return FilesEngine.run("download", { fs.download(a, file) }) {
                val e = it.exceptionOrNull()
                if (e != null) return@run failed(a, AppUi.text(a, "error_open_failed"), e, AppUi.text(a, "error_open_failed_msg"))
                file.isDownloaded = true
                execute()
            }
            if (com.code.ide.files.FileKinds.refusesOpen(file.getName(), file.localPath)) {   // FILE1: jak wyszarzony na liście
                Notice.show(a, AppUi.text(a, "file_binary_refused", file.getName()))
                return
            }
            if (file.fileSystem == null && fs !is RecentFileSystem) file.fileSystem = fs   // późniejszy zapis bez pytania
            if (ready == null && indexOfFile(a, file) == -1 && File(file.localPath.orEmpty()).length() > BIG) {   // duży plik czyta wątek w tle
                EditorDrawer.progress(a, true)
                Thread({
                    val d = Document(file, Encoding.utf8())
                    val e = try { d.load(a); null } catch (e: Exception) { e }
                    Ui.main.post {
                        EditorDrawer.progress(a, false)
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
            a.terminal.hide()
            val list = docs(a)
            val open = indexOfFile(a, file)
            if (open != -1) {   // już otwarty: treść i historia cofania zostają, chyba że plik na dysku jest nowszy; niezapisane zmiany porzuca tylko „przeładuj”
                val d = list[open]; val own = d.getFile()
                if (reload || !d.changed() && own != null && file.lastModified > own.lastModified) { d.load(a); own?.lastModified = file.lastModified }
                EditorDocs.change(a, open, true)
                if (reload) FormatAction.expand(a, d)
                return
            }
            val cur = current(a)
            val reuse = cur?.takeIf { it.getFile() == null && !it.changed() && it.textLength() == 0 }
            ready?.let { d ->
                if (reuse != null) { list[list.indexOf(reuse)] = d; EditorEngine.update(a, false) } else { list.add(d); EditorDocs.change(a, list.size - 1, true) }
                return shown(d)
            }
            val d = reuse?.also { it.setFile(file); it.resetSyntax(true) } ?: Document(file, Encoding.utf8())
            try {
                d.load(a)
            } catch (e: Exception) {
                if (reuse != null) d.setFile(null)
                throw e
            }
            if (reuse != null) EditorEngine.update(a, false)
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
        return ModeProvider.instance.getMode(d.getSyntaxName())?.suggestedName(base) ?: Mode.suggestedName(null, base)
    }

    class Save(
        private val a: CodeActivity, private val d: Document,
        private var fs: FileSystem?, private var file: FSFile?, private val closeAfter: Boolean,
        private val then: (() -> Unit)? = null,
    ) : StorageAccess.Waiting {
        private var overwrite = false
        private var formatted = false

        override fun execute() {
            val fs = fs ?: return chooseFileSystem(a) { this.fs = it; execute() }
            if (!fs.isInitialized(a)) return initialize(a, fs, this)
            val file = file ?: return FileDialog(a, FileDialog.DialogType.SAVE, fs, null).apply {
                setSuggestedName(if (d.getFile() != null) d.getName() else newFileName(d))
                setOnFileSelectedListener { this@Save.file = it; execute() }
            }.show()
            val before = d.getFile()
            val changedPath = before?.getPath() != file.getPath()
            val go = { overwrite = true; execute() }
            fun ask(title: String, message: String) { if (!a.isDestroyed) Dialogs.confirm(a, AppUi.text(a, title), message, AppUi.text(a, "file_management_overwrite")) { go() } }
            if (!overwrite && changedPath) return FilesEngine.run("fileExists", { fs.fileExists(a, file) }) {
                if (it.getOrDefault(false)) ask("file_management_file_exists", AppUi.text(a, "file_management_file_exists_msg")) else go()
            }
            // plik zmieniony poza aplikacją od wczytania: zapis tylko po zgodzie
            if (!overwrite && before != null && before.lastModified > 0 && !before.saving) return FilesEngine.run("lastModified", { fs.lastModified(a, file) }) {
                if (it.getOrDefault(-1L) > before.lastModified) ask("file_management_file_changed", AppUi.text(a, "file_changed_overwrite", file.getName()))
                else go()
            }
            if (!formatted) {
                formatted = true
                // cel zapisu, nie dotychczasowy plik: liczą się ustawienia projektu z nowego folderu
                if (FormatAction.onSave(a, d, file.getName(), if (fs is LocalFileSystem) file.getPath() else null) { go() }) return
            }
            // nieudane „Zapisz jako”: karta wraca do poprzedniego pliku
            fun back() { file.saving = false; if (changedPath && d.getFile() === file) d.setFile(before) }
            try {
                file.fileSystem = fs
                remember(a, fs)
                d.setFile(file)
                tidy(a, d)
                val saved = d.savePoint()
                file.saving = true
                val write = d.saving()
                fun upload() = FilesEngine.run("upload", { fs.upload(a, file) }) {
                    val e = it.exceptionOrNull()
                    if (e != null) { back(); return@run failed(a, AppUi.text(a, "error_save_failed"), e, AppUi.text(a, "error_save_failed_msg")) }
                    file.saving = false
                    d.saved(saved)   // zmiany wpisane w trakcie wysyłania zostają niezapisane
                    EditorDocs.save(a)
                    EditorToolbar.tabs(a)
                    if (changedPath) {
                        EditorLook.spellAndFont(a)
                        a.syntaxHighlight()
                        removeOtherCopies(a, d)
                        EditorDocs.change(a, docs(a).indexOf(d), true)
                    }
                    if (then != null) { then(); return@run }
                    Notice.show(a, file.getDisplayPath(), AppUi.text(a, "generic_saved"), ms = Notice.SHORT)
                    if (closeAfter) closeSaved(a, d)
                }
                if (d.textLength() < BIG) { if (write()) upload(); return }
                EditorDrawer.progress(a, true)
                Thread({
                    var mine = false
                    val e = try { mine = write(); null } catch (e: Exception) { e }
                    Ui.main.post { EditorDrawer.progress(a, false); if (e != null) { back(); unwritten(e) } else if (mine) upload() }
                }, "save").start()
            } catch (e: Exception) { back(); unwritten(e) }
        }

        private fun unwritten(e: Exception) {
            AppLog.e("CodeIDE", "", e)
            Notice.show(a, AppUi.text(a, "error_save_failed_msg"), AppUi.text(a, "error_save_failed"))
        }
    }

    /** Plik, o który już pyta okno [verifyChanges]. */
    private var asked: FSFile? = null

    /** Po zmianie karty i powrocie do aplikacji: plik zmieniony na dysku → „przeładuj / ignoruj”. */
    fun verifyChanges(a: CodeActivity) {
        if (a.terminal.shown) return   // pytanie po powrocie do dokumentu
        val d = current(a) ?: return
        val file = d.getFile() ?: return
        val fs = file.fileSystem ?: return
        FilesEngine.run("lastModified", { if (!fs.isInitialized(a)) fs.initialize(a, false); fs.lastModified(a, file) }) {
            val time = it.getOrDefault(-1L)
            if (time == -1L || time <= maxOf(file.lastModified, file.ignored) || file.saving || a.isFinishing || a.isDestroyed || asked === file) return@run
            asked = file
            val message = AppUi.text(a, "file_management_file_changed_on_disk")
                .replace("\$file\$", file.getPath()) + if (d.changed()) " " + AppUi.text(a, "file_management_file_changed_too") else ""
            Dialogs.show(Dialogs.title(AlertDialog.Builder(a), AppUi.text(a, "file_management_file_changed"))
                .setMessage(message)
                .setPositiveButton(AppUi.text(a, "compare_button")) { _, _ -> DiskCompare.show(a) { differs -> if (differs) verifyChanges(a) else if (!d.changed()) file.lastModified = time else file.ignored = time } }
                .setNeutralButton(AppUi.text(a, "generic_reload")) { _, _ -> file.isDownloaded = false; Open(a, fs, file, true).execute() }
                .setNegativeButton(AppUi.text(a, "generic_ignore")) { _, _ -> file.ignored = time }   // data wczytania zostaje: zapis zapyta przed nadpisaniem
                .setOnDismissListener { asked = null })
        }
    }
}
