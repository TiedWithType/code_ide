package com.aor.droidedit

import android.text.Editable
import android.text.TextWatcher
import com.aor.droidedit.document.Document

/** M5q: cofnij/ponów i obserwator zmian tekstu edytora (dawniej executeUndo/RedoAction i DroidEditActivity$7). */
object EditorChanges {

    @JvmStatic fun undo(a: DroidEditActivity) {
        val d = a.compatDocument() as? Document ?: return
        if (!d.canUndo()) return
        apply(a, d) { d.undo()?.let { Triple(it.getStart(), it.getStart() + it.getNewText().length, it.getOldText()) } }
    }

    @JvmStatic fun redo(a: DroidEditActivity) {
        val d = a.compatDocument() as? Document ?: return
        if (!d.canRedo()) return
        apply(a, d) { d.redo()?.let { Triple(it.getStart(), it.getStart() + it.getOldText().length, it.getNewText()) } }
    }

    /** Podmienia zakres w edytorze bez zapisu do historii; przy niespójności wczytuje cały tekst dokumentu. */
    private inline fun apply(a: DroidEditActivity, d: Document, step: () -> Triple<Int, Int, String>?) {
        val e = a.textEditor
        try {
            val (start, end, text) = step() ?: return a.updateSaveState()
            a.autoTextChange = true
            try { e.text.replace(start, end, text) } finally { a.autoTextChange = false }
            e.setSelection(d.getSelectionStart())
        } catch (x: Exception) {
            a.autoTextChange = true
            try { e.setText(d.getText()) } finally { a.autoTextChange = false }
            try { e.setSelection(d.getSelectionStart()) } catch (_: Exception) {}
        }
        a.updateSaveState()
    }

    @JvmStatic fun watcher(a: DroidEditActivity): TextWatcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun afterTextChanged(s: Editable?) {}
        override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
            val d = a.compatDocument() as? Document ?: return
            val was = d.changed()
            if (!a.autoTextChange) d.textChanged(s, start, before, count)
            a.syntaxHighlight(minOf(EditorHighlight.of(a).start, start), start + maxOf(before, count), true)
            a.updateUndoRedoState()
            a.updateLineCount(true)
            if (!was && d.changed()) {
                a.updateSaveState()
                a.notifyDocumentListChanged()
            }
        }
    }
}
