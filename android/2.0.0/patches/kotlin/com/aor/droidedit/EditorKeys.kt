package com.aor.droidedit

import android.content.SharedPreferences
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import android.widget.Toast
import com.aor.droidedit.document.Document
import com.aor.droidedit.preferences.Shortcut
import com.code.ide.compat.AppUi
import com.code.ide.compat.EditorAssist
import com.code.ide.compat.EmmetFields

/**
 * Klawiatura sprzętowa w edytorze (M5b; dawniej DroidEditActivity$9, 2,4 tys. linii smali).
 * Skróty konfigurowalne są w jednym rejestrze [ACTIONS]: z niego czyta ta klasa i ekran Ustawienia → Skróty.
 * Kolejność rejestru = kolejność sprawdzania z 1.0.0 (przy dwóch akcjach z tym samym skrótem wygrywa wcześniejsza).
 */
class EditorKeys(private val a: DroidEditActivity, private val prefs: SharedPreferences) : View.OnKeyListener {

    /** Akcja ze skrótem: [key] – klucz preferencji (CSV ctrl,shift,alt,kod), [group]/[title] – nazwy napisów. */
    class KeyAction(val key: String, val group: String, val title: String, val default: String,
                    val run: (EditorKeys, KeyEvent) -> Boolean)

    private var volumeCtrl = false

    private val editor get() = a.textEditor
    private val document get() = a.compatDocument() as? Document

    private fun ctrl(e: KeyEvent) = volumeCtrl || e.isCtrlPressed

    override fun onKey(v: View, keyCode: Int, e: KeyEvent): Boolean {
        if (EditorAssist.key(v as EditText, e)) return true
        if (EmmetFields.key(v, keyCode, e)) return true
        if (prefs.getBoolean("volumeUpAsCtrl", false) && keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            if (e.action == KeyEvent.ACTION_DOWN) volumeCtrl = true
            if (e.action == KeyEvent.ACTION_UP) volumeCtrl = false
            return true
        }
        var code = keyCode
        if (prefs.getBoolean("volumeDownAsTab", false) && code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (e.action != KeyEvent.ACTION_UP) return true
            code = KeyEvent.KEYCODE_TAB
        }
        editor.setArrowKeyPressed(code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN)
        if (e.isAltPressed && !ctrl(e)) return false
        val up = e.action == KeyEvent.ACTION_UP
        if (!up && (code == KeyEvent.KEYCODE_TAB || code == KeyEvent.KEYCODE_ENTER)) return true
        // Ctrl+1…9: karta o tym numerze
        if (code in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 && !e.isAltPressed && !e.isShiftPressed && ctrl(e)) {
            val index = code - KeyEvent.KEYCODE_1
            if (up && index < DroidEditActivity.`access$26`(a).size) a.changeDocument(index, true)
            return true
        }
        if (code == KeyEvent.KEYCODE_MENU && a.hasNoModifiers(e) && up && !prefs.getBoolean("actionBar", true)) {
            a.menuLayout.toggle()
            return true
        }
        val plain = !e.isShiftPressed && !ctrl(e) && !e.isAltPressed
        when {
            code == KeyEvent.KEYCODE_TAB && plain -> {
                if (up) runCatching { DroidEditActivity.`access$34`(a, a.tabCharacter, false) }   // wcięcie
                return true
            }
            code == KeyEvent.KEYCODE_TAB && e.isShiftPressed && !ctrl(e) && !e.isAltPressed -> {
                if (up) runCatching { DroidEditActivity.`access$35`(a, a.tabCharacter, false) }   // cofnij wcięcie
                return true
            }
            a.hasNoModifiers(e) && code == KeyEvent.KEYCODE_ENTER -> {
                if (up) DroidEditActivity.`access$36`(a)   // Enter z wcięciem
                return true
            }
        }
        val csv = Shortcut(ctrl(e), e.isShiftPressed, e.isAltPressed, code).toCSV()
        for (action in ACTIONS) {
            if (prefs.getString(action.key, action.default) == csv) return if (up) action.run(this, e) else true
            // klawisze bez skrótu w preferencjach (Home/End, Szukaj) – w miejscu, gdzie sprawdzała je wersja 1.0.0
            if (action.key == "shortcut_line_end") {
                if (code == KeyEvent.KEYCODE_MOVE_HOME && !ctrl(e)) return done(up) { lineStart(e.isShiftPressed) }
                if (code == KeyEvent.KEYCODE_MOVE_END && !ctrl(e)) return done(up) { lineEnd(e.isShiftPressed) }
            }
            if (action.key == "shortcut_find_menu" && code == KeyEvent.KEYCODE_SEARCH && !ctrl(e))
                return done(up) { DroidEditActivity.`access$46`(a) }
        }
        return false
    }

    private inline fun done(up: Boolean, run: () -> Unit): Boolean {
        if (up) run()
        return true
    }

    // --- akcje edytora ----------------------------------------------------------------------------------------

    private fun selection(): IntArray {
        val s = editor.selectionStart
        val t = editor.selectionEnd
        return intArrayOf(minOf(s, t), maxOf(s, t))
    }

    /** Granice wierszy zaznaczenia: [początek, koniec bez '\n']. */
    private fun lineBounds(): IntArray {
        val text = editor.text
        val (lo, hi) = selection().let { it[0] to it[1] }
        var end = if (hi > lo) hi - 1 else hi
        while (end < text.length && text[end] != '\n') end++
        var start = lo
        while (start > 0 && text[start - 1] != '\n') start--
        return intArrayOf(start, end)
    }

    private fun deleteLine() {
        val (start, end) = lineBounds().let { it[0] to it[1] }
        editor.editableText.delete(if (start > 0) start - 1 else start, end)
    }

    private fun duplicateLine() {
        val (start, end) = lineBounds().let { it[0] to it[1] }
        editor.editableText.insert(end, "\n" + editor.text.subSequence(start, end))
    }

    private fun lineStart(extend: Boolean) {
        val (lo, hi) = selection().let { it[0] to it[1] }
        var p = lo
        while (p > 0 && editor.text[p - 1] != '\n') p--
        if (extend) editor.setSelection(p, hi) else editor.setSelection(p)
    }

    private fun lineEnd(extend: Boolean) {
        val (lo, hi) = selection().let { it[0] to it[1] }
        var p = hi
        while (p < editor.text.length && editor.text[p] != '\n') p++
        if (extend) editor.setSelection(lo, p) else editor.setSelection(p)
    }

    private fun tab(step: Int) {
        val n = DroidEditActivity.`access$26`(a).size
        if (n > 0) a.changeDocument((DroidEditActivity.`access$44`(a) + step + n) % n, true)
    }

    /** Wyślij / podgląd: tylko zapisany plik (inaczej komunikat jak w 1.0.0). */
    private fun saved(run: (Document) -> Unit) {
        val d = document ?: return
        if (d.getPath() != null && !d.changed()) run(d)
        else Toast.makeText(a.applicationContext, AppUi.text(a, "external_save_file_first"), Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val GENERAL = "shortcut_title_general"
        private const val FILES = "shortcut_title_filemanagement"
        private const val EDIT = "shortcut_title_editor"
        private const val MENUS = "shortcut_title_menus"
        private const val TABS = "shortcut_title_documents"
        private const val EXTERNAL = "shortcut_title_external"

        /** Kategorie na ekranie Skróty, w kolejności z 1.0.0. */
        @JvmField
        val GROUPS = listOf(GENERAL, FILES, EDIT, MENUS, TABS, EXTERNAL)

        private fun k(key: String, group: String, title: String, def: String, run: EditorKeys.(KeyEvent) -> Unit) =
            KeyAction(key, group, title, def) { keys, e -> keys.run(e); true }

        private fun kb(key: String, group: String, title: String, def: String, run: EditorKeys.(KeyEvent) -> Boolean) =
            KeyAction(key, group, title, def) { keys, e -> keys.run(e) }

        /** Rejestr skrótów (kolejność sprawdzania z 1.0.0). */
        @JvmField
        val ACTIONS: List<KeyAction> = listOf(
            kb("shortcut_cut", EDIT, "action_bar_cut", "1,0,0,52") { DroidEditActivity.`access$37`(a) },
            kb("shortcut_copy", EDIT, "action_bar_copy", "1,0,0,31") { DroidEditActivity.`access$38`(a) },
            kb("shortcut_paste", EDIT, "action_bar_paste", "1,0,0,50") { DroidEditActivity.`access$39`(a) },
            k("shortcut_expand", EDIT, "action_bar_expand", "1,0,0,62") { a.emmetExpand() },
            k("shortcut_comment", EDIT, "action_bar_toggle_comment", "1,0,0,76") { a.toggleComment() },
            k("shortcut_wrap_abbr", EDIT, "action_bar_wrap", "1,0,0,39") { a.wrapAbbreviation() },
            k("shortcut_move_up", EDIT, "action_bar_move_up", "1,0,0,19") { a.moveLinesUp() },
            k("shortcut_move_down", EDIT, "action_bar_move_down", "1,0,0,20") { a.moveLinesDown() },
            k("shortcut_change_case", EDIT, "action_bar_change_case", "1,0,0,49") { a.changeCase() },
            k("shortcut_sort_lines", EDIT, "action_bar_sort_lines", "1,0,0,44") { a.sortLines() },
            k("shortcut_remove_duplicates", EDIT, "action_bar_remove_duplicates", "1,0,0,37") { a.removeDuplicateLines() },
            k("shortcut_next_tab", TABS, "action_bar_next_tab", "1,0,0,61") { tab(1) },
            k("shortcut_prev_tab", TABS, "action_bar_prev_tab", "1,1,0,61") { tab(-1) },
            k("shortcut_select_all", EDIT, "action_bar_select_all", "1,0,0,29") { DroidEditActivity.`access$40`(a) },
            k("shortcut_duplicate_line", EDIT, "action_bar_duplicate_line", "1,0,0,32") { duplicateLine() },
            k("shortcut_delete_line", EDIT, "action_bar_delete_line", "1,1,0,32") { deleteLine() },
            k("shortcut_line_start", EDIT, "action_bar_goto_line_start", "1,0,0,45") { lineStart(it.isShiftPressed) },
            k("shortcut_line_end", EDIT, "action_bar_goto_line_end", "1,0,0,33") { lineEnd(it.isShiftPressed) },
            k("shortcut_goto_line", MENUS, "action_bar_goto_line", "1,0,0,40") { DroidEditActivity.`access$41`(a) },
            k("shortcut_new_file", FILES, "action_bar_new", "1,0,0,42") { DroidEditActivity.`access$43`(a) },
            k("shortcut_save_file", FILES, "action_bar_save", "1,0,0,47") { a.compatSave(false) },
            k("shortcut_save_file_as", FILES, "action_bar_save_as", "1,1,0,47") { a.compatSave(true) },
            k("shortcut_close_file", FILES, "action_bar_close", "1,0,0,51") {
                DroidEditActivity.`access$45`(a, DroidEditActivity.`access$44`(a))
            },
            k("shortcut_open_file", FILES, "action_bar_open", "1,0,0,43") { a.compatOpen() },
            k("shortcut_find_menu", MENUS, "action_bar_find_replace", "1,0,0,34") { DroidEditActivity.`access$46`(a) },
            k("shortcut_undo", EDIT, "action_bar_undo", "1,0,0,54") { DroidEditActivity.`access$47`(a) },
            k("shortcut_redo", EDIT, "action_bar_redo", "1,0,0,53") { DroidEditActivity.`access$48`(a) },
            k("shortcut_document_list", MENUS, "action_bar_toggle_document_list", "1,0,1,32") {
                DroidEditActivity.`access$30`(a).animateToggle()
            },
            k("shortcut_find_again", MENUS, "action_bar_find_again", "1,0,0,46") {
                DroidEditActivity.`access$50`(a, DroidEditActivity.`access$49`(a).isChecked, true)
            },
            k("shortcut_exit", GENERAL, "action_bar_exit", "1,1,0,45") { DroidEditActivity.`access$51`(a) },
            k("shortcut_share_file", EXTERNAL, "external_send_file", "0,0,0,-1") {
                saved { DroidEditActivity.`access$52`(a) }
            },
            k("shortcut_preview_browser", EXTERNAL, "external_preview_broser", "0,0,0,-1") {
                saved { d ->
                    val ext = d.getExtension()
                    if (d.isLocal() && (ext == "html" || ext == "htm")) DroidEditActivity.`access$53`(a)
                }
            },
        )
    }
}
