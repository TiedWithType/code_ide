package com.aor.droidedit

import com.aor.droidedit.document.Document
import com.code.ide.compat.EmmetBridge
import com.code.ide.ui.Gutter

/**
 * Bieżący dokument i stan zależny od niego (M5aa; dawniej changeDocument, updateLineCount, updateUndoRedoState,
 * updateSaveState). Zmiany stanu przycisków cofnij/ponów/zapisz odświeżają pasek narzędzi tylko przy zmianie wartości.
 */
object EditorDocs {
    /** Przełącza na kartę [index]; [keep]: zapamiętuje zaznaczenie i przewinięcie opuszczanego dokumentu. */
    @JvmStatic fun change(a: DroidEditActivity, index: Int, keep: Boolean) {
        EmmetBridge.cancel(a)
        synchronized(a) {
            if (index == -1 || index >= a.openDocuments.size) return
            if (keep) (a.compatDocument() as? Document)?.let { d ->
                d.setSelection(a.textEditor.selectionStart, a.textEditor.selectionEnd)
                d.setScrollPosition(a.scrollView.scrollX, a.scrollView.scrollY)
            }
            a.currentDocument = index
            EditorLoad.update(a, true)
            EditorToolbar.update(a)
            FileActions.verifyChanges(a)
        }
    }

    /** Numery linii: w trybie rysowanym (pole updateLineCount) odświeża Gutter, inaczej przelicza szerokość przy zmianie liczby cyfr. */
    @JvmStatic fun lineCount(a: DroidEditActivity) {
        if (a.updateLineCount) { Gutter.refresh(a); return }
        val n = a.textEditor.lineCount
        if (a.editorHorizontalLayout != null && a.previousLineCount.toString().length != n.toString().length)
            a.editorHorizontalLayout.requestLayout()
        a.previousLineCount = n
    }

    @JvmStatic fun undoRedo(a: DroidEditActivity) = synchronized(a) {
        val d = a.compatDocument() as? Document ?: return
        val u = d.canUndo()
        if (u != a.lastUndoState) { a.lastUndoState = u; EditorToolbar.update(a) }
        val r = d.canRedo()
        if (r != a.lastRedoState) { a.lastRedoState = r; EditorToolbar.update(a) }
    }

    @JvmStatic fun save(a: DroidEditActivity) = synchronized(a) {
        val d = a.compatDocument() as? Document ?: return
        val s = d.changed()
        if (s != a.lastSaveState) { a.lastSaveState = s; EditorToolbar.update(a) }
    }
}
