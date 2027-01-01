package com.code.ide.editor

import android.text.Editable
import android.text.TextWatcher
import com.code.ide.CodeActivity
import com.code.ide.document.Document

/** Cofnij/ponów i obserwator zmian tekstu edytora. */
object EditorChanges {

    fun undo(a: CodeActivity) {
        val d = a.compatDocument() ?: return
        if (!d.canUndo()) return
        apply(a, d) { d.undo().map { Triple(it.getStart(), it.getStart() + it.getNewText().length, it.getOldText()) } }
    }

    fun redo(a: CodeActivity) {
        val d = a.compatDocument() ?: return
        if (!d.canRedo()) return
        apply(a, d) { d.redo().map { Triple(it.getStart(), it.getStart() + it.getOldText().length, it.getNewText()) } }
    }

    /** Podmienia zakres w edytorze bez zapisu do historii; przy niespójności wczytuje cały tekst dokumentu. */
    private inline fun apply(a: CodeActivity, d: Document, step: () -> List<Triple<Int, Int, String>>) {
        val e = a.textEditor
        val was = d.changed()
        try {
            val edits = step()
            if (edits.isEmpty()) return EditorDocs.save(a)
            a.autoTextChange = true
            try { e.replay(edits, d.getSelectionStart()) } finally { a.autoTextChange = false }
            e.synced(d)
        } catch (x: Exception) {
            a.autoTextChange = true
            try { e.setText(d.getTextSequence()) } finally { a.autoTextChange = false }
            e.synced(d)
            try { e.setSelection(d.getSelectionStart()) } catch (_: Exception) {}
        }
        EditorDocs.save(a)
        if (was != d.changed()) EditorToolbar.tabs(a)
    }

    fun watcher(a: CodeActivity): TextWatcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun afterTextChanged(s: Editable?) {}
        override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
            val d = a.compatDocument() ?: return
            val was = d.changed()
            a.problems.changed(start, before, count)
            val view = a.textEditor
            if (!a.autoTextChange) d.textChanged(start, view.removed, view.added)
            view.synced(d)
            a.syntaxHighlight()
            EditorDocs.undoRedo(a)
            if (!was && d.changed()) {
                EditorDocs.save(a)
                EditorToolbar.tabs(a)
            }
        }
    }
}
