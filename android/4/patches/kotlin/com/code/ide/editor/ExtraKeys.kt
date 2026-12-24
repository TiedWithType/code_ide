package com.code.ide.editor

import com.code.ide.CodeActivity

import android.graphics.Rect
import android.view.View
import com.code.ide.emmet.EmmetFields
import com.code.ide.ui.KeyRow
import com.code.ide.ui.KeyRow.Key
import com.code.ide.util.Prefs

/**
 * Wiersz dodatkowych klawiszy nad klawiaturą ekranową ([KeyRow]): tekst klawisza trafia do edytora („X” = miejsce kursora, „\t” = wcięcie),
 * akcje edycji są z rejestru [EditorActions]; wiersz jest widoczny tylko przy otwartej klawiaturze ekranowej.
 */
object ExtraKeys {
    /** Ustawienie „akcje w wierszu”, domyślnie włączone: za symbolami klawisze [ACTIONS], cały wiersz przewijany w bok. */
    const val PREF = "actionKeys"

    private const val SHIFT_TAB = "shift_tab"

    /** Odstęp w napisie to miejsce kursora: „{ }” wstawia klamry i stawia kursor między nimi. */
    private fun symbol(label: String, vararg variants: String): Key = Key(label, label.replace(' ', 'X'), variants = variants.map { symbol(it) })

    val SYMBOLS = listOf(
        Key("tab", "\t", variants = listOf(Key("Shift+Tab", action = SHIFT_TAB))),
        symbol("{ }"), symbol("( )"), symbol("[ ]"),
        symbol("' '", "\" \"", "' '", "\"", "'"),
        symbol("#", "#", "$", "%", "@", "&"),
        symbol(";", ";", ":", "!", "?", ".", ","),
        symbol("< >", "< >", "</ >", "< />", "<", ">"),
        symbol("=", "=", "<", "<=", "==", ">=", ">", "!="),
        symbol("|", "/", "|", "\\"),
    )

    val ACTIONS = listOf(
        Key("≡↑", action = "action_move_up", title = "action_bar_move_up"),
        Key("≡↓", action = "action_move_down", title = "action_bar_move_down"),
        Key("Aa", action = "action_change_case", title = "action_bar_change_case"),
        Key("A–Z", action = "action_sort_lines", title = "action_bar_sort_lines"),
        Key("1×", action = "action_remove_duplicates", title = "action_bar_remove_duplicates"),
        Key("//", action = "action_toggle_comment", title = "action_bar_toggle_comment"),
        Key("Em", action = "action_expand", title = "action_bar_expand"),
        Key("</>", action = "action_wrap_abbreviation", title = "action_bar_wrap"),
    )

    private val ALL = SYMBOLS + ACTIONS

    /** Wołane w onStart: klawisze według ustawienia (bez zmiany, gdy już są). */
    fun apply(a: CodeActivity) {
        val actions = Prefs.of(a).getBoolean(PREF, true)
        a.keyboard.onKey = { key -> press(a, key) }
        a.keyboard.show(if (actions) ALL else SYMBOLS, actions)
    }

    private fun press(a: CodeActivity, key: Key) {
        if (key.text != null) insert(a, key.text)
        else if (key.action == SHIFT_TAB) EditorKeys.tabText(a.textEditor, shift = true)
        else key.action?.let { EditorActions.run(a, it) }
    }

    private fun insert(a: CodeActivity, text: String) {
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
        val s = if (cursor >= 0) text.replace("X", "") else text
        val lo = minOf(start, end)
        e.text.replace(lo, maxOf(start, end), s, 0, s.length)
        if (cursor >= 0) runCatching { e.setSelection(lo + cursor) }
    }

    /** Pokaż/ukryj wiersz zależnie od klawiatury ekranowej (po każdym układzie okna). */
    fun update(a: CodeActivity) {
        a.keyboard.visibility = if (a.extraKeys && softKeyboardVisible(a)) View.VISIBLE else View.GONE
    }

    /** Klawiatura ekranowa otwarta: widoczna część okna mniejsza od wysokości o ponad 1/3. */
    fun softKeyboardVisible(a: CodeActivity): Boolean {
        val r = Rect()
        a.editorOuterLayout.getWindowVisibleDisplayFrame(r)
        val height = a.editorOuterLayout.rootView.height
        return height - (r.bottom - r.top) > height / 3
    }
}
