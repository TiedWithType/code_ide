package com.code.ide.editor

import android.text.Editable
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection

/** CODEVIEW: połączenie z klawiaturą ekranową. Edycja, kompozycja i okna tekstu są z [BaseInputConnection]; zmiany widzi [CodeText]. */
class CodeInput(private val v: CodeView) : BaseInputConnection(v, true) {
    private var depth = 0

    override fun getEditable(): Editable = v.text

    override fun beginBatchEdit(): Boolean { if (depth < 0) return false; depth++; v.begin(); return true }
    override fun endBatchEdit(): Boolean { if (depth <= 0) return false; depth--; v.end(); return depth > 0 }
    override fun closeConnection() { super.closeConnection(); while (depth > 0) { depth--; v.end() }; depth = -1 }

    override fun commitText(text: CharSequence?, cursor: Int): Boolean = v.writable && super.commitText(text?.toString(), cursor)
    override fun setComposingText(text: CharSequence?, cursor: Int): Boolean = v.writable && super.setComposingText(text?.toString(), cursor)
    override fun deleteSurroundingText(before: Int, after: Int): Boolean = v.writable && super.deleteSurroundingText(before, after)
    override fun deleteSurroundingTextInCodePoints(before: Int, after: Int): Boolean = v.writable && super.deleteSurroundingTextInCodePoints(before, after)

    override fun performContextMenuAction(id: Int): Boolean = v.command(id)

    override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText {
        if (flags and InputConnection.GET_EXTRACTED_TEXT_MONITOR != 0) v.monitor = request
        return extract(v)
    }

    companion object {
        private const val WINDOW = 16_384

        /** Okno tekstu wokół kursora: cały duży plik nie przejdzie do procesu klawiatury. */
        fun extract(v: CodeView) = ExtractedText().apply {
            val t = v.text; val s = v.selectionStart; val e = v.selectionEnd
            val from = maxOf(0, minOf(s, e) - WINDOW); val to = minOf(t.length, from + 2 * WINDOW)
            text = t.substring(from, to)
            startOffset = from; partialStartOffset = -1; partialEndOffset = -1
            selectionStart = minOf(s - from, to - from); selectionEnd = minOf(e - from, to - from)
            if (s != e) flags = ExtractedText.FLAG_SELECTING
        }
    }
}
