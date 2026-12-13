package com.aor.droidedit

import android.app.AlertDialog
import android.widget.Toast
import com.aor.droidedit.document.Document
import com.aor.droidedit.lib.R
import com.code.ide.compat.AppUi
import com.code.ide.compat.CloseFileDialogUi
import java.io.File

/**
 * M5: akcje dokumentów (nowy, zamknij, stan kart) przeniesione z DroidEditActivity.smali. Metody smali
 * (executeNewDocumentAction, closeDocument, reallyCloseDocument, saveCurrentState, removeDocumentsWithPath,
 * compatCloseSaved) zostały jednolinijkowymi delegatami, więc reszta smali woła je bez zmian.
 * Zapis (GenericSaveAction) i otwieranie (GenericOpenAction) zostają na razie w smali.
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
}
