package com.code.ide.editor

import android.content.SharedPreferences
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.settings.Shortcut
import com.code.ide.ui.AppUi
import com.code.ide.ui.Notice

/**
 * Klawiatura sprzętowa w edytorze.
 * Skróty konfigurowalne są w jednym rejestrze [ACTIONS]: z niego czyta ta klasa i ekran Ustawienia → Skróty.
 * Kolejność rejestru = kolejność sprawdzania z 1.0.0 (przy dwóch akcjach z tym samym skrótem wygrywa wcześniejsza).
 */
class EditorKeys(private val a: CodeActivity, private val prefs: SharedPreferences) : View.OnKeyListener {

    /** Akcja ze skrótem: [key] – klucz preferencji (CSV ctrl,shift,alt,kod), [group]/[title] – nazwy napisów. */
    class KeyAction(val key: String, val group: String, val title: String, val default: String,
                    val run: (EditorKeys, KeyEvent) -> Boolean)

    private val editor get() = a.textEditor
    private val document get() = a.compatDocument()

    private fun ctrl(e: KeyEvent) = volumeCtrl || e.isCtrlPressed

    /** Klawisz naciśnięty w edytorze i jego modyfikatory: skrót działa przy puszczeniu klawisza, także gdy Ctrl puszczono wcześniej. */
    private var pressed = 0
    private var pressedMeta = 0

    /** Fokus odszedł: puszczenia trzymanego klawisza już tu nie będzie. */
    fun released() { volumeCtrl = false; shiftHeld = false; pressed = 0 }

    override fun onKey(v: View, keyCode: Int, e: KeyEvent): Boolean {
        if (KeyEvent.isModifierKey(keyCode) || keyCode == KeyEvent.KEYCODE_VOLUME_UP) return handle(v, keyCode, e)
        if (e.action == KeyEvent.ACTION_DOWN) {
            pressed = keyCode
            pressedMeta = if (volumeCtrl) e.metaState or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON else e.metaState
        } else if (e.action == KeyEvent.ACTION_UP && pressed == keyCode) {
            pressed = 0
            if (pressedMeta != e.metaState) return handle(v, keyCode, KeyEvent(e.downTime, e.eventTime, e.action, keyCode, e.repeatCount,
                pressedMeta, e.deviceId, e.scanCode, e.flags, e.source))
        }
        return handle(v, keyCode, e)
    }

    private fun handle(v: View, keyCode: Int, e: KeyEvent): Boolean {
        val field = v as? CodeView ?: return false
        if (field !== editor) return false
        if (keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT) shiftHeld = e.action == KeyEvent.ACTION_DOWN
        if (EditorAssist.key(field, e)) return true
        if (EmmetFields.key(field, keyCode, e)) return true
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
        if (EditorAssist.listKey(field, code, e, !ctrl(e) && e.hasNoModifiers())) return true   // lista podpowiedzi: Tab, strzałki, Esc
        if (e.isAltPressed && !ctrl(e)) return false
        val up = e.action == KeyEvent.ACTION_UP
        if (!up && (code == KeyEvent.KEYCODE_TAB || code == KeyEvent.KEYCODE_ENTER)) return true
        // Ctrl+1…9: karta o tym numerze
        if (code in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 && !e.isAltPressed && !e.isShiftPressed && ctrl(e)) {
            val index = code - KeyEvent.KEYCODE_1
            if (up) number(index)
            return true
        }
        if (code == KeyEvent.KEYCODE_MENU && e.hasNoModifiers()) {   // menu opcji pod ⋮ nagłówka
            if (up) EditorToolbar.more(a)
            return true
        }
        val plain = !e.isShiftPressed && !ctrl(e) && !e.isAltPressed
        when {
            code == KeyEvent.KEYCODE_TAB && plain -> {
                if (up) EditCommands.indent(a, a.tabCharacter, false)   // wcięcie
                return true
            }
            // Shift+Tab: cofnij wcięcie (Ctrl+Tab to skrót „Następna karta” z rejestru niżej)
            code == KeyEvent.KEYCODE_TAB && e.isShiftPressed && !ctrl(e) && !e.isAltPressed -> {
                if (up) EditCommands.unindent(a, a.tabCharacter, false)   // cofnij wcięcie
                return true
            }
            e.hasNoModifiers() && code == KeyEvent.KEYCODE_ENTER -> {
                if (up) EditCommands.enter(a)   // Enter z wcięciem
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
                return done(up) { act("action_find") }
        }
        // Ctrl+C / X / V / A (także Ctrl z klawisza głośności): schowek i zaznaczenie bez polegania na skrótach widoku;
        // skrót przypisany przez użytkownika do innej akcji (pętla wyżej) ma pierwszeństwo
        val clip = if (ctrl(e) && !e.isAltPressed && !e.isShiftPressed) when (code) {
            KeyEvent.KEYCODE_C -> android.R.id.copy
            KeyEvent.KEYCODE_X -> android.R.id.cut
            KeyEvent.KEYCODE_V -> android.R.id.paste
            KeyEvent.KEYCODE_A -> android.R.id.selectAll
            else -> 0
        } else 0
        if (clip != 0) return done(up) { editor.command(clip) }
        return false
    }

    private fun act(id: String) = EditorActions.run(a, id)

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
        editor.text.delete(if (start > 0) start - 1 else start, end)
    }

    private fun duplicateLine() {
        val (start, end) = lineBounds().let { it[0] to it[1] }
        editor.text.insert(end, "\n" + editor.text.subSequence(start, end))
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

    private fun selectNextOccurrence() {
        val range = EditorKeyFeatures.nextOccurrence(editor.text, editor.selectionStart, editor.selectionEnd) ?: return
        editor.setSelection(range[0], range[1])
    }

    private fun matchBracket() {
        val cursor = if (editor.selectionStart == editor.selectionEnd) editor.selectionStart else editor.selectionEnd
        val partner = EditorKeyFeatures.matchingBracket(editor.text, cursor) ?: return
        editor.setSelection(partner)
    }

    private fun clipboard(action: Int) {
        when (action) {
            android.R.id.copy -> if (editor.selectionStart != editor.selectionEnd) editor.command(action)
            android.R.id.cut -> if (editor.writable && editor.selectionStart != editor.selectionEnd) editor.command(action)
            android.R.id.paste -> if (editor.writable) editor.command(action)
            android.R.id.selectAll -> editor.selectAll()
        }
    }

    private fun tab(step: Int) {
        val n = a.openDocuments.size + if (a.terminal.open) 1 else 0
        if (n > 0) EditorDocs.tab(a, ((if (a.terminal.shown) a.openDocuments.size else a.currentDocument) + step + n) % n)
    }

    private fun number(index: Int) { if (index < a.openDocuments.size || index == a.openDocuments.size && a.terminal.open) EditorDocs.tab(a, index) }

    private var held: Pair<Int, () -> Unit>? = null

    /** Skróty kart i plików wciśnięte w polu terminala ([TERMINAL]); jak w edytorze działają przy puszczeniu klawisza. */
    fun terminal(code: Int, e: KeyEvent): Boolean {
        if (e.action == KeyEvent.ACTION_UP) return held?.takeIf { it.first == code }?.also { held = null; it.second() } != null
        if (KeyEvent.isModifierKey(code)) return false
        val csv = Shortcut(e.isCtrlPressed, e.isShiftPressed, e.isAltPressed, code).toCSV()
        val action = ACTIONS.firstOrNull { it.key in TERMINAL && prefs.getString(it.key, it.default) == csv }
        held = when {
            action != null -> code to { action.run(this, e); Unit }
            e.isCtrlPressed && !e.isShiftPressed && !e.isAltPressed && code in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> code to { number(code - KeyEvent.KEYCODE_1) }
            code == KeyEvent.KEYCODE_MENU -> code to { EditorToolbar.more(a) }
            else -> null
        }
        return held != null
    }

    /** Wyślij / podgląd: tylko zapisany plik (inaczej komunikat jak w 1.0.0). */
    private fun saved(run: (Document) -> Unit) {
        val d = document ?: return
        if (d.getPath() != null && !d.changed()) run(d)
        else Notice.show(a.applicationContext, AppUi.text(a, "external_save_file_first"))
    }

    companion object {
        private var volumeCtrl = false   // trzymane „Głośniej” jako Ctrl
        private var shiftHeld = false

        private val TERMINAL = setOf("shortcut_next_tab", "shortcut_prev_tab", "shortcut_run", "shortcut_new_file", "shortcut_close_file", "shortcut_open_file",
            "shortcut_quick_open", "shortcut_find_folder", "shortcut_exit")

        /** Modyfikatory dla Tab wpisanego jako tekst; 0 = zwykły Tab. */
        fun tabMeta(ctrl: Boolean, shift: Boolean): Int =
            (if (ctrl) KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON else 0) or
                (if (shift) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0)

        /**
         * Tab z wiersza dodatkowych klawiszy albo z klawiatury ekranowej przychodzi jako tekst, bez Ctrl i Shift.
         * Z trzymanym modyfikatorem idzie jako zdarzenie klawisza, czyli zwykły skrót.
         */
        fun tabText(editor: CodeView): Boolean {
            val meta = tabMeta(volumeCtrl, shiftHeld)
            if (meta == 0) return false
            val now = SystemClock.uptimeMillis()
            for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP))
                editor.dispatchKeyEvent(KeyEvent(now, now, action, KeyEvent.KEYCODE_TAB, 0, meta))
            return true
        }

        private const val GENERAL = "shortcut_title_general"
        private const val FILES = "shortcut_title_filemanagement"
        private const val EDIT = "shortcut_title_editor"
        private const val MENUS = "shortcut_title_menus"
        private const val TABS = "shortcut_title_documents"
        private const val EXTERNAL = "shortcut_title_external"

        /** Kategorie na ekranie Skróty, w kolejności z 1.0.0. */
        val GROUPS = listOf(GENERAL, FILES, EDIT, MENUS, TABS, EXTERNAL)

        private fun k(key: String, group: String, title: String, def: String, run: EditorKeys.(KeyEvent) -> Unit) =
            KeyAction(key, group, title, def) { keys, e -> keys.run(e); true }

        /** Rejestr skrótów (kolejność sprawdzania z 1.0.0). */
        val ACTIONS: List<KeyAction> = listOf(
            k("shortcut_expand", EDIT, "action_bar_expand", "1,0,0,62") { act("action_expand") },
            k("shortcut_suggest", EDIT, "action_bar_suggest", "1,1,0,62") { EditorAssist.open(editor) },
            k("shortcut_comment", EDIT, "action_bar_toggle_comment", "1,0,0,76") { act("action_toggle_comment") },
            k("shortcut_wrap_abbr", EDIT, "action_bar_wrap", "1,0,0,39") { act("action_wrap_abbreviation") },
            k("shortcut_move_up", EDIT, "action_bar_move_up", "1,0,0,19") { act("action_move_up") },
            k("shortcut_move_down", EDIT, "action_bar_move_down", "1,0,0,20") { act("action_move_down") },
            k("shortcut_change_case", EDIT, "action_bar_change_case", "1,0,0,49") { act("action_change_case") },
            k("shortcut_sort_lines", EDIT, "action_bar_sort_lines", "1,0,0,44") { act("action_sort_lines") },
            k("shortcut_remove_duplicates", EDIT, "action_bar_remove_duplicates", "1,0,0,37") { act("action_remove_duplicates") },
            k("shortcut_next_tab", TABS, "action_bar_next_tab", "1,0,0,61") { tab(1) },
            k("shortcut_prev_tab", TABS, "action_bar_prev_tab", "1,1,0,61") { tab(-1) },
            k("shortcut_duplicate_line", EDIT, "action_bar_duplicate_line", "1,0,0,32") { duplicateLine() },
            k("shortcut_delete_line", EDIT, "action_bar_delete_line", "1,1,0,32") { deleteLine() },
            k("shortcut_line_start", EDIT, "action_bar_goto_line_start", "1,0,0,45") { lineStart(it.isShiftPressed) },
            k("shortcut_line_end", EDIT, "action_bar_goto_line_end", "1,0,0,33") { lineEnd(it.isShiftPressed) },
            k("shortcut_goto_line", MENUS, "action_bar_goto_line", "1,0,0,40") { act("action_goto") },
            k("shortcut_fold", MENUS, "fold_title", "1,1,0,71") { if (editor.folds.on) act("action_fold") },   // Ctrl+Shift+[
            k("shortcut_format", MENUS, "format_title", "1,1,0,37") { act("action_format") },   // Ctrl+Shift+I
            k("shortcut_problems", MENUS, "problems_title", "1,1,0,41") { act("action_problems") },   // Ctrl+Shift+M
            k("shortcut_run", MENUS, "run_title", "1,1,0,46") { act("action_run") },   // Ctrl+Shift+R
            k("shortcut_symbols", MENUS, "symbols_title", "1,1,0,43") { act("action_symbols") },   // NAV1: Ctrl+Shift+O
            k("shortcut_info", MENUS, "nav_info", "0,0,0,131") { act("action_info") },   // F1
            k("shortcut_uses", MENUS, "nav_uses", "0,1,0,142") { act("action_uses") },   // Shift+F12
            k("shortcut_definition", MENUS, "nav_definition", "0,0,0,142") { act("action_definition") },   // F12
            k("shortcut_rename", EDIT, "nav_rename", "0,0,0,132") { act("action_rename") },   // F2
            k("shortcut_new_file", FILES, "action_bar_new", "1,0,0,42") { act("action_new") },
            k("shortcut_save_file", FILES, "action_bar_save", "1,0,0,47") { act("action_save") },
            k("shortcut_save_file_as", FILES, "action_bar_save_as", "1,1,0,47") { act("action_save_as") },
            k("shortcut_close_file", FILES, "action_bar_close", "1,0,0,51") { act("action_close") },
            k("shortcut_open_file", FILES, "action_bar_open", "1,0,0,43") { act("action_open") },
            k("shortcut_quick_open", FILES, "quick_open_title", "1,1,0,44") { act("action_quick_open") },   // Ctrl+Shift+P
            k("shortcut_find_folder", MENUS, "search_title", "1,1,0,34") { act("action_find_folder") },   // Ctrl+Shift+F
            k("shortcut_find_menu", MENUS, "action_bar_find_replace", "1,0,0,34") { act("action_find") },
            k("shortcut_select_next_occurrence", EDIT, "shortcut_select_next_occurrence", "1,0,0,38") { selectNextOccurrence() }, // Ctrl+J
            k("shortcut_match_bracket", EDIT, "shortcut_match_bracket", "1,0,0,41") { matchBracket() }, // Ctrl+M
            k("shortcut_copy", EDIT, "shortcut_copy", "1,0,0,31") { clipboard(android.R.id.copy) },
            k("shortcut_cut", EDIT, "shortcut_cut", "1,0,0,52") { clipboard(android.R.id.cut) },
            k("shortcut_paste", EDIT, "shortcut_paste", "1,0,0,50") { clipboard(android.R.id.paste) },
            k("shortcut_select_all", EDIT, "shortcut_select_all", "1,0,0,29") { clipboard(android.R.id.selectAll) },
            k("shortcut_undo", EDIT, "action_bar_undo", "1,0,0,54") { act("action_undo") },
            k("shortcut_redo", EDIT, "action_bar_redo", "1,0,0,53") { act("action_redo") },
            k("shortcut_find_again", MENUS, "action_bar_find_again", "1,0,0,46") {
                FindDialog.again(a)
            },
            k("shortcut_exit", GENERAL, "action_bar_exit", "1,1,0,45") { act("action_exit") },
            k("shortcut_share_file", EXTERNAL, "external_send_file", "0,0,0,-1") {
                saved { act("action_share") }
            },
            k("shortcut_preview_browser", EXTERNAL, "external_preview_broser", "0,0,0,-1") {
                act("action_preview")
            },
        )
    }
}
