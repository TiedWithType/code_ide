package com.code.ide.editor

import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.theme.Theme
import com.code.ide.ui.Ui

/** Po krótkiej przerwie w zmianach: składnia karty dla [CodeView] (koloruje sam, w tle), liczba słów i przycisk podglądu. Jedna instancja na aktywność. */
class EditorHighlight(private val a: CodeActivity) : Runnable {
    fun request() {
        Ui.main.removeCallbacks(this)
        Ui.main.postDelayed(this, if (a.autoTextChange) AUTO_DELAY else TYPE_DELAY)
    }

    override fun run() {
        val d = a.compatDocument() ?: return
        if (a.mTextInfo) {
            if (d.textLength() < EditorController.LARGE) a.textInfo.text = d.getNumberWords()
            else {   // liczenie słów w całym dużym pliku
                val at = d.textVersion()
                Thread({
                    val words = try { d.getNumberWords() } catch (_: RuntimeException) { return@Thread }   // tekst zmienił się w trakcie
                    Ui.main.post { if (a.compatDocument() === d && d.textVersion() == at) a.textInfo.text = words }
                }, "words").start()
            }
        }
        paint(d)
        EditorToolbar.preview(a, d)
    }

    fun paint(d: Document) = a.textEditor.colorize(if (a.syntaxHighlighting) d.tokenMarker(a.applicationContext) else null, a.currentTheme as? Theme)

    private companion object {
        const val TYPE_DELAY = 400L
        const val AUTO_DELAY = 300L
    }
}
