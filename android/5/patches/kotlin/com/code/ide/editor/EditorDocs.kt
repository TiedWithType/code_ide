package com.code.ide.editor

import com.code.ide.CodeActivity

import com.code.ide.document.Document
import com.code.ide.emmet.EmmetBridge
import com.code.ide.ui.Gutter

/**
 * Bieżący dokument i stan zależny od niego (liczba linii, cofnij/ponów, zapis). Zmiany stanu przycisków cofnij/ponów/zapisz odświeżają pasek narzędzi tylko przy zmianie wartości.
 */
object EditorDocs {
    /** Przełącza na kartę [index]; [keep]: zapamiętuje zaznaczenie i przewinięcie opuszczanego dokumentu. */
    @JvmStatic fun change(a: CodeActivity, index: Int, keep: Boolean) {
        EmmetBridge.cancel(a)
        synchronized(a) {
            if (index == -1 || index >= a.openDocuments.size) return
            if (keep) (a.compatDocument() as? Document)?.let { d ->
                remember(a, d)
            }
            a.currentDocument = index
            EditorLoad.update(a, true)
            EditorToolbar.update(a)
            FileActions.verifyChanges(a)
        }
    }

    /** Zaznaczenie i przewinięcie pola zapisane w karcie [d]. */
    fun remember(a: CodeActivity, d: Document) {
        d.setSelection(a.textEditor.selectionStart, a.textEditor.selectionEnd)
        val (x, y) = a.textEditor.scrollState()
        d.setScrollPosition(x, y)
    }

    /** Numery linii: w trybie rysowanym (pole updateLineCount) odświeża Gutter, inaczej przelicza szerokość przy zmianie liczby cyfr. */
    @JvmStatic fun lineCount(a: CodeActivity) {
        if (a.updateLineCount) { Gutter.refresh(a); return }
        val n = (a.textEditor as? ObservableEditText ?: return).lineCount
        if (a.previousLineCount.toString().length != n.toString().length) a.editorHorizontalLayout?.requestLayout()
        a.previousLineCount = n
    }

    @JvmStatic fun undoRedo(a: CodeActivity): Unit = synchronized(a) {
        val d = a.compatDocument() as? Document ?: return
        val u = d.canUndo()
        if (u != a.lastUndoState) { a.lastUndoState = u; EditorToolbar.update(a) }
        val r = d.canRedo()
        if (r != a.lastRedoState) { a.lastRedoState = r; EditorToolbar.update(a) }
        EditorToolbar.closable(a)
    }

    @JvmStatic fun save(a: CodeActivity): Unit = synchronized(a) {
        val d = a.compatDocument() as? Document ?: return
        val s = d.changed()
        if (s != a.lastSaveState) { a.lastSaveState = s; EditorToolbar.update(a) }
    }
}
