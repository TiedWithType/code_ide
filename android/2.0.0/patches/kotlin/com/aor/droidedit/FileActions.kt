package com.aor.droidedit

import android.app.AlertDialog
import android.util.Log
import android.widget.Toast
import com.aor.droidedit.document.Document
import com.aor.droidedit.document.Encoding
import com.aor.droidedit.filedialog.DroidEditFileDialog
import com.aor.droidedit.lib.R
import com.aor.droidedit.fs.adapter.FileSystemAdapter
import com.aor.droidedit.fs.exception.FSException
import com.aor.droidedit.fs.implementation.FSFile
import com.aor.droidedit.fs.implementation.FileSystem
import com.aor.droidedit.fs.implementation.recent.RecentFileSystem
import com.aor.droidedit.fs.tasks.DownloadFileTask
import com.aor.droidedit.fs.tasks.FileExistsTask
import com.aor.droidedit.fs.tasks.InitializationTask
import com.aor.droidedit.fs.tasks.ModifiedTask
import com.aor.droidedit.fs.tasks.UploadFileTask
import com.aor.droidedit.fs.tasks.listeners.DownloadListener
import com.aor.droidedit.fs.tasks.listeners.FileExistsListener
import com.aor.droidedit.fs.tasks.listeners.InitializationListener
import com.aor.droidedit.fs.tasks.listeners.ModifiedListener
import com.aor.droidedit.fs.tasks.listeners.UploadListener
import com.aor.droidedit.util.Alert
import com.code.ide.compat.AppUi
import com.code.ide.compat.CloseFileDialogUi
import com.code.ide.compat.FileSystemDialogUi
import com.code.ide.compat.LargeFileGuard
import com.code.ide.storage.SafFileSystem
import java.io.File

/**
 * M5: akcje dokumentów (nowy, zamknij, stan kart) przeniesione z DroidEditActivity.smali. Metody smali
 * (executeNewDocumentAction, closeDocument, reallyCloseDocument, saveCurrentState, removeDocumentsWithPath,
 * compatCloseSaved) zostały jednolinijkowymi delegatami, więc reszta smali woła je bez zmian.
 * Otwieranie ([Open]), zapis ([Save]) i sprawdzanie zmian na dysku ([verifyChanges]) zastąpiły klasy smali
 * GenericOpenAction, GenericSaveAction i GenericVerifyChanges (każdy krok: wybór systemu plików → inicjalizacja →
 * okno plików → pobranie/wysłanie; brak danych = kolejny krok, potem execute() od nowa).
 */
object FileActions {
    private fun docs(a: DroidEditActivity): ArrayList<Document> {
        @Suppress("UNCHECKED_CAST")
        return a.openDocuments as ArrayList<Document>
    }

    /** Nowy pusty dokument (UTF-8) jako ostatnia karta. */
    @JvmStatic
    fun newDocument(a: DroidEditActivity) {
        val list = docs(a)
        list.add(Document(a.applicationContext))
        a.changeDocument(list.size - 1, true)
        Toast.makeText(a.applicationContext, a.getString(R.string.file_management_new_file), Toast.LENGTH_SHORT).show()
        a.notifyDocumentListChanged()
    }

    /** Zamknięcie karty [i]; przy niezapisanych zmianach pytanie: zapisz i zamknij / zamknij bez zapisu / anuluj. */
    @JvmStatic
    fun close(a: DroidEditActivity, i: Int) {
        val d = docs(a).getOrNull(i) ?: return
        if (!d.changed()) return closeNow(a, i)
        val b = CloseFileDialogUi.setMessage(CloseFileDialogUi.setTitle(AlertDialog.Builder(a)), d)
            .setNeutralButton(R.string.close_without_saving) { _, _ -> closeNow(a, i) }
            .setPositiveButton(R.string.save_and_close) { _, _ -> a.compatSaveAndClose(i) }
            .setNegativeButton(R.string.generic_cancel, null)
        AppUi.show(b)
    }

    /** Zamyka kartę bez pytania; ostatnia zamknięta zostawia pusty dokument. */
    @JvmStatic
    fun closeNow(a: DroidEditActivity, i: Int) {
        val list = docs(a)
        if (i in list.indices) list.removeAt(i)
        if (list.isEmpty()) {
            list.add(Document(a.applicationContext))
            a.currentDocument = 0
        } else if (i <= a.currentDocument) {
            a.currentDocument--
        }
        a.currentDocument = a.currentDocument.coerceIn(0, list.size - 1)
        a.changeDocument(a.currentDocument, false)
        Toast.makeText(a.applicationContext, list[a.currentDocument].getName(), Toast.LENGTH_SHORT).show()
        a.notifyDocumentListChanged()
    }

    /** Po zapisie z „zapisz i zamknij”: zamyka dokument, jeśli zapis się udał (brak zmian). */
    @JvmStatic
    fun closeSaved(a: DroidEditActivity, d: Document) {
        if (d.changed()) return
        val i = docs(a).indexOf(d)
        if (i < 0) return
        closeNow(a, i)
        saveState(a)
    }

    /** Karty i bieżąca karta → droidedit.tmp (format zgodny z 1.0.0, sprawdza serial_compat.sh). */
    @JvmStatic
    fun saveState(a: DroidEditActivity) {
        try {
            val state = HashMap<String, Any?>()
            state["openDocuments"] = a.openDocuments
            state["currentDocument"] = a.currentDocument
            state["stateVersion"] = 1
            DroidEditActivity.writeObjectToFile(a.applicationContext, state, "droidedit.tmp")
        } catch (e: Exception) {
        }
    }

    /** Usuwa inne karty z tym samym plikiem co [d] (po „zapisz jako” na istniejącą ścieżkę). */
    @JvmStatic
    fun removeOtherCopies(a: DroidEditActivity, d: Document) {
        val path = d.getPath() ?: return
        val target = try { File(path).canonicalFile } catch (e: Exception) { return }
        docs(a).removeAll { o ->
            o !== d && o.getPath()?.let { p -> try { File(p).canonicalFile == target } catch (e: Exception) { false } } == true
        }
    }

    // ---- otwieranie i zapis ----

    /** Otwórz: wybór systemu plików i pliku. */
    @JvmStatic
    fun open(a: DroidEditActivity) = Open(a, null, null).execute()

    /** Otwórz wskazany plik (intencja, ostatnie, okno plików). */
    @JvmStatic
    fun open(a: DroidEditActivity, file: FSFile?) = Open(a, file?.fileSystem, file).execute()

    /**
     * Zapisz: plik dokumentu bez pytań; nowy dokument – okno pliku w zapamiętanym systemie plików (wybór tylko
     * za pierwszym razem). Zapisz jako ([saveAs]): zawsze wybór systemu plików i pliku.
     */
    @JvmStatic
    fun save(a: DroidEditActivity, saveAs: Boolean) {
        val d = current(a) ?: return
        if (saveAs) return Save(a, d, null, null, false).execute()
        if (!d.changed()) return
        Save(a, d, d.getFile()?.fileSystem ?: lastFileSystem(a), d.getFile(), false).execute()
    }

    /** „Zapisz i zamknij” z okna zamknięcia karty [i]. */
    @JvmStatic
    fun saveAndClose(a: DroidEditActivity, i: Int) {
        val d = docs(a).getOrNull(i) ?: return
        Save(a, d, d.getFile()?.fileSystem ?: lastFileSystem(a), d.getFile(), true).execute()
    }

    private fun current(a: DroidEditActivity): Document? {
        val list = docs(a)
        if (list.isEmpty()) return null
        a.currentDocument = a.currentDocument.coerceIn(0, list.size - 1)
        return list[a.currentDocument]
    }

    /** Indeks karty z tym samym plikiem lokalnym albo -1. */
    @JvmStatic
    fun indexOfFile(a: DroidEditActivity, file: FSFile): Int =
        docs(a).indexOfFirst { d -> d.getFile()?.let { f -> f.localPath != null && f.localPath == file.localPath } == true }

    private const val PREFS = "file_actions"
    private const val LAST_FS = "last_file_system"

    /** Ostatnio wybrany system plików (UID w ustawieniach), o ile nadal jest na liście. */
    private fun lastFileSystem(a: DroidEditActivity): FileSystem? {
        val uid = a.getSharedPreferences(PREFS, 0).getString(LAST_FS, null) ?: return null
        return FileSystem.getFileSystems(a).firstOrNull { it !is RecentFileSystem && it.getUID() == uid }
    }

    private fun remember(a: DroidEditActivity, fs: FileSystem) {
        if (fs is RecentFileSystem || (fs is SafFileSystem && fs.tree == null)) return   // „Ostatnie”, „Dodaj folder…”
        a.getSharedPreferences(PREFS, 0).edit().putString(LAST_FS, fs.getUID()).apply()
    }

    private fun chooseFileSystem(a: DroidEditActivity, then: (FileSystem) -> Unit) {
        val list = FileSystem.getFileSystems(a)
        if (list.size == 1) return then(list[0])
        AppUi.show(FileSystemDialogUi.setTitle(AlertDialog.Builder(a))
            .setAdapter(FileSystemAdapter(a, R.layout.item_row, R.id.text1, list.toTypedArray())) { _, which ->
                remember(a, list[which]); then(list[which])
            })
    }

    private fun initialize(a: DroidEditActivity, fs: FileSystem, action: DroidEditActivity.Action) {
        InitializationTask(a, fs, true, object : InitializationListener {
            override fun initializationResult(result: FileSystem.INIT) {
                when (result) {
                    FileSystem.INIT.FAILED -> Toast.makeText(a, a.getString(R.string.error_connecting), Toast.LENGTH_SHORT).show()
                    FileSystem.INIT.SUCCESS -> action.execute()
                    FileSystem.INIT.WAIT -> a.setCompatAction(action)
                    else -> {}
                }
            }
        }).execute()
    }

    private fun failed(a: DroidEditActivity, title: Int, e: FSException?, message: Int) =
        Alert.show(a, title, if (e?.reason == FSException.REASON.PERMISSION) R.string.error_permission_denied_msg else message)

    class Open(private val a: DroidEditActivity, private var fs: FileSystem?, private var file: FSFile?) : DroidEditActivity.Action {
        override fun execute() {
            val fs = fs ?: return chooseFileSystem(a) { this.fs = it; execute() }
            if (!fs.isInitialized(a)) return initialize(a, fs, this)
            val file = file ?: return DroidEditFileDialog(a, DroidEditFileDialog.DialogType.OPEN, fs, null)
                .apply { setOnFileSelectedListener { this@Open.file = it; execute() } }.show()
            if (!file.isDownloaded) return DownloadFileTask(a, fs, file, object : DownloadListener {
                override fun downloadFailed(e: FSException?) {
                    a.updateProgress(false, 0, 0); failed(a, R.string.error_open_failed, e, R.string.error_open_failed_msg)
                }
                override fun downloadSuccessful() { a.updateProgress(false, 0, 0); execute() }
                override fun progress(done: Long, total: Long) = a.updateProgress(true, done.toInt(), total.toInt())
            }).execute()
            if (file.fileSystem == null && fs !is RecentFileSystem) file.fileSystem = fs   // późniejszy zapis bez pytania
            try {
                load(file)
            } catch (e: Exception) {
                Log.e("DroidEdit", "", e)
                LargeFileGuard.report(a.applicationContext, e, R.string.error_opening)
            }
        }

        private fun load(file: FSFile) {
            RecentFileSystem.addToRecentFiles(file, a)
            val list = docs(a)
            val open = indexOfFile(a, file)
            if (open != -1) {   // już otwarty: wczytaj ponownie (np. „przeładuj” po zmianie na dysku)
                list[open].load(a, false)
                a.changeDocument(open, true)
                return
            }
            val cur = current(a)
            val reuse = cur != null && cur.getFile() == null && !cur.changed() && cur.getText().isEmpty()
            val d = if (reuse) cur!!.also { it.setFile(file) } else Document(file, Encoding.getDefaultEncoding(a))
            try {
                d.load(a, false)
            } catch (e: Exception) {
                if (reuse) d.setFile(null)
                throw e
            }
            if (reuse) a.updateEditor(false)
            else { list.add(d); a.changeDocument(list.size - 1, true) }
            a.notifyDocumentListChanged()
            saveState(a)
            EditorToolbar.update(a)
        }
    }

    class Save(
        private val a: DroidEditActivity, private val d: Document,
        private var fs: FileSystem?, private var file: FSFile?, private val closeAfter: Boolean,
    ) : DroidEditActivity.Action {
        private var overwrite = false

        override fun execute() {
            val fs = fs ?: return chooseFileSystem(a) { this.fs = it; execute() }
            if (!fs.isInitialized(a)) return initialize(a, fs, this)
            val file = file ?: return DroidEditFileDialog(a, DroidEditFileDialog.DialogType.SAVE, fs, null).apply {
                setSuggestedName(d.getName())
                setOnFileSelectedListener { this@Save.file = it; execute() }
            }.show()
            val changedPath = d.getFile()?.getPath() != file.getPath()
            if (!overwrite && changedPath) return FileExistsTask(a, fs, file, object : FileExistsListener {
                override fun fileExists() {
                    AppUi.show(AppUi.destructiveTitle(AlertDialog.Builder(a), a.getString(R.string.file_management_file_exists))
                        .setMessage(a.getString(R.string.file_management_file_exists_msg))
                        .setPositiveButton(R.string.file_management_overwrite) { _, _ -> overwrite = true; execute() }
                        .setNegativeButton(R.string.generic_cancel, null))
                }
                override fun noSuchFile() { overwrite = true; execute() }
            }).execute()
            try {
                file.fileSystem = fs
                remember(a, fs)
                d.setFile(file)
                val saved = d.getText()
                d.save(a, false)
                UploadFileTask(a, fs, file, object : UploadListener {
                    override fun progress(done: Long, total: Long) = a.updateProgress(true, done.toInt(), total.toInt())
                    override fun uploadFailed(e: FSException?) {
                        a.updateProgress(false, 0, 0); failed(a, R.string.error_save_failed, e, R.string.error_save_failed_msg)
                    }
                    override fun uploadSuccessful() {
                        d.setChanged(d.getText() != saved)   // zmiany wpisane w trakcie wysyłania zostają niezapisane
                        a.updateProgress(false, 0, 0)
                        a.updateSaveState()
                        a.updateFooter()
                        a.notifyDocumentListChanged()
                        if (changedPath) {
                            a.updateSpellCheckerState()
                            a.syntaxHighlight(0, a.textEditor.length(), true)
                            removeOtherCopies(a, d)
                            a.changeDocument(docs(a).indexOf(d), true)
                        }
                        Alert.show(a, R.string.generic_saved, file.getDisplayPath())
                        if (closeAfter) closeSaved(a, d)
                    }
                }).execute()
            } catch (e: Exception) {
                Log.e("DroidEdit", "", e)
                Alert.show(a, R.string.error_save_failed, R.string.error_save_failed_msg)
            }
        }
    }

    /** Po powrocie do aplikacji: plik zmieniony na dysku → „przeładuj / ignoruj”. */
    @JvmStatic
    fun verifyChanges(a: DroidEditActivity) {
        val d = current(a) ?: return
        val file = d.getFile() ?: return
        val fs = file.fileSystem ?: return
        ModifiedTask(a, fs, file, object : ModifiedListener {
            override fun fileModified(time: Long) {
                if (time == -1L || time <= file.lastModified || a.isFinishing) return
                val message = a.getText(R.string.file_management_file_changed_on_disk).toString()
                    .replace("\$file\$", file.getPath())
                AppUi.show(AppUi.title(AlertDialog.Builder(a).setIcon(android.R.drawable.ic_dialog_alert), R.string.file_management_file_changed)
                    .setMessage(message)
                    .setPositiveButton(R.string.generic_reload) { _, _ -> file.isDownloaded = false; open(a, file) }
                    .setNegativeButton(a.getString(R.string.generic_ignore)) { _, _ -> file.lastModified = time })
            }
        }).execute()
    }
}
