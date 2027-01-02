package com.code.ide.editor

import com.code.ide.CodeActivity
import com.code.ide.document.Document

/**
 * Bieżący dokument i stan zależny od niego (cofnij/ponów, zapis). Zmiany stanu przycisków cofnij/ponów/zapisz odświeżają pasek narzędzi tylko przy zmianie wartości.
 */
object EditorDocs {
    /** Przełącza na kartę [index]; [keep]: zapamiętuje zaznaczenie i przewinięcie opuszczanego dokumentu. */
    fun change(a: CodeActivity, index: Int, keep: Boolean) {
        EmmetBridge.cancel(a)
        synchronized(a) {
            if (index == -1 || index >= a.openDocuments.size) return
            if (keep) a.compatDocument()?.let { d ->
                remember(a, d)
            }
            if (index != a.currentDocument) a.terminal.hide()
            a.currentDocument = index
            EditorEngine.update(a, true)
            EditorToolbar.update(a)
            FileActions.verifyChanges(a)
        }
    }

    /** Karta [i] z paska; za ostatnim dokumentem jest terminal. */
    fun tab(a: CodeActivity, i: Int) {
        if (i == a.openDocuments.size) a.terminal.show()
        else if (i != a.currentDocument) change(a, i, true)
        else a.terminal.hide()
    }

    /** Zaznaczenie i przewinięcie pola zapisane w karcie [d]. */
    fun remember(a: CodeActivity, d: Document) {
        d.setSelection(a.textEditor.selectionStart, a.textEditor.selectionEnd)
        val (x, y) = a.textEditor.scrollState()
        d.setScrollPosition(x, y)
        d.folds = a.textEditor.folds.starts()
    }

    fun undoRedo(a: CodeActivity): Unit = synchronized(a) {
        val d = a.compatDocument() ?: return
        val u = d.canUndo()
        if (u != a.lastUndoState) { a.lastUndoState = u; EditorToolbar.update(a) }
        val r = d.canRedo()
        if (r != a.lastRedoState) { a.lastRedoState = r; EditorToolbar.update(a) }
        EditorToolbar.closable(a)
    }

    fun save(a: CodeActivity): Unit = synchronized(a) {
        val d = a.compatDocument() ?: return
        val s = d.changed()
        if (s != a.lastSaveState) { a.lastSaveState = s; EditorToolbar.update(a) }
    }
}
