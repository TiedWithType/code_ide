package com.aor.droidedit

import android.app.AlertDialog
import android.os.Bundle
import com.aor.droidedit.document.Document
import com.code.ide.compat.AppUi
import com.code.ide.compat.EditorAssist
import com.code.ide.compat.EmmetBridge
import com.code.ide.compat.RecoveryTicker
import com.code.ide.compat.StateIo

/**
 * Stan aktywności (M5w; dawniej loadCurrentState, onSaveInstanceState, removeTempFiles, exit z $46, onResume,
 * onPause/onDestroy, compatCheckpoint i RecoverySaveTask): karty między uruchomieniami, punkt odzyskiwania, wyjście.
 */
object EditorState {

    /** Karty zapisane przy ostatnim zamknięciu („droidedit.tmp”); brak lub błąd → jedna pusta karta. */
    @Suppress("UNCHECKED_CAST")
    @JvmStatic fun load(a: DroidEditActivity) {
        var docs: ArrayList<Document>? = null
        try {
            val m = StateIo.read(a.applicationContext, "droidedit.tmp") as? Map<*, *>
            if (m != null) {
                docs = m["openDocuments"] as ArrayList<Document>?
                a.currentDocument = m["currentDocument"] as? Int ?: 0
            }
        } catch (_: Exception) {}
        a.openDocuments = docs ?: arrayListOf(Document(a.applicationContext))
    }

    /** Obrót/zabicie procesu: zaznaczenie i przewinięcie bieżącej karty, potem lista kart do Bundle. */
    @JvmStatic fun saveInstance(a: DroidEditActivity, out: Bundle) {
        (a.compatDocument() as? Document)?.let {
            it.setSelection(a.textEditor.selectionStart, a.textEditor.selectionEnd)
            it.setScrollPosition(a.scrollView.scrollX, a.scrollView.scrollY)
        }
        out.putInt("currentDocument", a.currentDocument)
        out.putSerializable("openDocuments", a.openDocuments)
    }

    /** Pliki tymczasowe zdalnych dokumentów (*.remote, *.tmp) w katalogu aplikacji. */
    @JvmStatic fun removeTempFiles(a: DroidEditActivity) {
        a.filesDir?.listFiles()?.forEach { f ->
            if (f.absolutePath.endsWith(".remote") || f.absolutePath.endsWith(".tmp")) f.delete()
        }
    }

    /** Wyjście: przy niezapisanych zmianach pytanie, inaczej zapis stanu i zamknięcie. */
    @JvmStatic fun exit(a: DroidEditActivity) {
        val changed = a.openDocuments.any { (it as Document).changed() }
        if (!changed) return close(a)
        AppUi.show(AppUi.destructiveTitle(AlertDialog.Builder(a), AppUi.id(a, "exit_really", "string"))
            .setMessage(AppUi.id(a, "exit_really_msg", "string"))
            .setPositiveButton(AppUi.id(a, "exit", "string")) { _, _ -> close(a) }
            .setNegativeButton(AppUi.id(a, "generic_cancel", "string"), null))
    }

    private fun close(a: DroidEditActivity) {
        FileActions.saveState(a)
        a.finish()
    }

    /** onResume: nowa intencja (inna niż startowa) i cykliczny punkt odzyskiwania oraz podpowiedzi edytora. */
    @JvmStatic fun resume(a: DroidEditActivity) {
        a.mWaitingAction = null
        val i = a.intent
        if (i != null && i != a.initialIntent) IntentOpen.open(a, i)
        RecoveryTicker.start(a, a.textEditor) { checkpoint(a) }
        EditorAssist.start(a, a.textEditor)
    }

    /** onPause/onDestroy: zatrzymanie zadań w tle i zapis stanu. */
    @JvmStatic fun pause(a: DroidEditActivity) {
        EditorAssist.stop(a)
        RecoveryTicker.stop(a)
        EmmetBridge.cancel(a)
        FileActions.saveState(a)
    }

    private fun checkpoint(a: DroidEditActivity) {
        val d = a.compatDocument() as? Document ?: return
        d.setSelection(a.textEditor.selectionStart, a.textEditor.selectionEnd)
        FileActions.saveState(a)
    }
}
