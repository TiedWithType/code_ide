package com.code.ide.editor

import com.code.ide.CodeActivity

import android.graphics.Rect
import android.inputmethodservice.KeyboardView
import android.view.View
import android.view.ViewTreeObserver
import com.code.ide.editor.EditorAssist
import com.code.ide.emmet.EmmetFields

/**
 * Wiersz dodatkowych klawiszy nad klawiaturą ekranową:
 * tekst klawisza trafia do edytora („X” = miejsce kursora, „\t” = wcięcie), kody -108…-101 to akcje edycji
 * (rejestr [EditorActions]); wiersz jest widoczny tylko przy otwartej klawiaturze ekranowej.
 */
class ExtraKeys(private val a: CodeActivity) : KeyboardView.OnKeyboardActionListener, ViewTreeObserver.OnGlobalLayoutListener {

    override fun onKey(primaryCode: Int, keyCodes: IntArray?) {
        if (primaryCode == SHIFT_TAB) { EditorKeys.tabText(a.textEditor, shift = true); return }
        ACTIONS[primaryCode]?.let { EditorActions.run(a, it) }
    }

    override fun onText(text: CharSequence) {
        val e = a.textEditor
        if (text == "\t" && EditorKeys.tabText(e)) return   // z Ctrl/Shift: skrót zamiast wcięcia
        if (EditorAssist.type(e, text) || EmmetFields.text(e, text)) return
        if (text == "\t") {
            EditCommands.indent(a, a.tabCharacter, false)
            return
        }
        val start = maxOf(e.selectionStart, 0)
        val end = maxOf(e.selectionEnd, 0)
        val cursor = text.indexOf('X')
        val s: CharSequence = if (cursor >= 0) text.toString().replace("X", "") else text
        val lo = minOf(start, end)
        e.text.replace(lo, maxOf(start, end), s, 0, s.length)
        if (cursor >= 0) runCatching { e.setSelection(lo + cursor) }
    }

    /** Pokaż/ukryj wiersz zależnie od klawiatury ekranowej. */
    override fun onGlobalLayout() = update(a)

    override fun onPress(primaryCode: Int) {}
    override fun onRelease(primaryCode: Int) {}
    override fun swipeLeft() {}
    override fun swipeRight() {}
    override fun swipeDown() {}
    override fun swipeUp() {}

    companion object {
        /** Wariant klawisza tab (długie naciśnięcie, res/xml/keyboard_tab.xml). */
        private const val SHIFT_TAB = -109

        /** Kody klawiszy akcji z res/xml/keyboard_actions.xml → identyfikatory w [EditorActions]. */
        private val ACTIONS = mapOf(
            -101 to "action_move_up",
            -102 to "action_move_down",
            -103 to "action_change_case",
            -104 to "action_sort_lines",
            -105 to "action_remove_duplicates",
            -106 to "action_toggle_comment",
            -107 to "action_expand",
            -108 to "action_wrap_abbreviation",
        )

        @JvmStatic
        fun show(a: CodeActivity) {
            a.keyboard.visibility = if (a.extraKeys) View.VISIBLE else View.GONE
            a.keyboard.isEnabled = a.extraKeys
        }

        @JvmStatic
        fun hide(a: CodeActivity) {
            a.keyboard.visibility = View.GONE
            a.keyboard.isEnabled = false
        }

        @JvmStatic
        fun update(a: CodeActivity) = if (softKeyboardVisible(a)) show(a) else hide(a)

        /** Klawiatura ekranowa otwarta: widoczna część okna mniejsza od wysokości o ponad 1/3. */
        @JvmStatic
        fun softKeyboardVisible(a: CodeActivity): Boolean {
            val r = Rect()
            a.editorOuterLayout.getWindowVisibleDisplayFrame(r)
            val height = a.editorOuterLayout.rootView.height
            return height - (r.bottom - r.top) > height / 3
        }
    }
}
