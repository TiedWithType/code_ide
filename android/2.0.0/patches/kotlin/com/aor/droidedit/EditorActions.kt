package com.aor.droidedit

import android.content.Intent
import com.aor.droidedit.custom.HelpPageViewer
import com.aor.droidedit.document.Document

/**
 * Rejestr akcji edytora (M5c): identyfikator = nazwa zasobu pozycji menu (`action_save` …).
 * Z rejestru korzystają menu ([EditorMenu]) i skróty klawiszowe ([EditorKeys]), więc akcja jest w jednym miejscu.
 */
object EditorActions {
    private val actions: Map<String, (DroidEditActivity) -> Unit> = mapOf(
        "action_new" to { a -> a.executeNewDocumentEncodingAction() },   // od M5a zawsze domyślne kodowanie
        "action_open" to { a -> a.compatOpen() },
        "action_save" to { a -> a.compatSave(false) },                    // tylko gdy są zmiany
        "action_save_as" to { a -> a.compatSave(true) },
        "action_close" to { a -> a.closeDocument(a.currentDocument) },
        "action_undo" to { a -> a.executeUndoAction() },
        "action_redo" to { a -> a.executeRedoAction() },
        "action_select_all" to { a -> EditCommands.selectAll(a) },
        "action_cut" to { a -> EditCommands.cut(a) },
        "action_copy" to { a -> EditCommands.copy(a) },
        "action_paste" to { a -> EditCommands.paste(a) },
        "action_insert_color" to { a -> EditCommands.insertColor(a) },
        "action_expand" to { a -> a.emmetExpand() },
        "action_toggle_comment" to { a -> a.toggleComment() },
        "action_wrap_abbreviation" to { a -> a.wrapAbbreviation() },
        "action_move_up" to { a -> a.moveLinesUp() },
        "action_move_down" to { a -> a.moveLinesDown() },
        "action_change_case" to { a -> a.changeCase() },
        "action_sort_lines" to { a -> a.sortLines() },
        "action_remove_duplicates" to { a -> a.removeDuplicateLines() },
        "action_find" to { a -> FindPanel.toggle(a) },
        "action_goto" to { a -> EditCommands.gotoLineDialog(a) },
        "action_share" to { a -> send(a, a.compatDocument() as Document?) },
        "action_preview" to { a -> EditCommands.openInBrowser(a) },
        "action_create_shortcut" to { a -> EditCommands.createShortcut(a) },
        "action_settings" to { a -> EditCommands.openPreferences(a) },
        "action_syntax" to { a -> a.changeSyntax() },
        "action_exit" to { a -> a.exit() },
        "action_help" to { a -> a.startActivity(Intent(a.applicationContext, HelpPageViewer::class.java)) },
    )

    @JvmStatic
    val ids: Set<String> get() = actions.keys

    /** Wykonuje akcję [id]; false – nieznany identyfikator. */
    @JvmStatic
    fun run(a: DroidEditActivity, id: String): Boolean {
        val action = actions[id] ?: return false
        action(a)
        return true
    }
}
