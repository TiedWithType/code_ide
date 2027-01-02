package com.code.ide.editor

import com.code.ide.CodeActivity
import com.code.ide.ui.AppUi
import com.code.ide.ui.Notice

/**
 * Rejestr akcji edytora (M5c): identyfikator = nazwa zasobu pozycji menu (`action_save` …).
 * Z rejestru korzystają menu ([EditorMenu]) i skróty klawiszowe ([EditorKeys]), więc akcja jest w jednym miejscu.
 */
object EditorActions {
    private val actions: Map<String, (CodeActivity) -> Unit> = mapOf(
        "action_new" to { a -> FileActions.newDocument(a) },   // od M5a zawsze domyślne kodowanie
        "action_open" to { a -> FileActions.open(a) },
        "action_save" to { a -> FileActions.save(a, false) },                    // tylko gdy są zmiany
        "action_save_as" to { a -> FileActions.save(a, true) },
        "action_compare" to { a -> if (DiskCompare.suits(a.compatDocument())) DiskCompare.show(a) },
        "action_close" to { a -> FileActions.close(a, a.currentDocument) },
        "action_undo" to { a -> EditorChanges.undo(a) },
        "action_redo" to { a -> EditorChanges.redo(a) },
        "action_insert_color" to { a -> EditCommands.insertColor(a) },
        "action_format" to { a -> FormatAction.show(a) },
        "action_problems" to { a -> a.problems.open() },
        "action_expand" to { a -> EmmetBridge.expand(a, a.textEditor, a.emmetSyntaxName, a.emmetIndent) },
        "action_toggle_comment" to { a -> LineComments.toggle(a, a.textEditor, a.emmetSyntaxName) },
        "action_wrap_abbreviation" to { a -> EmmetBridge.wrap(a, a.textEditor, a.emmetSyntaxName, a.emmetIndent) },
        "action_move_up" to { a -> LineActions.moveUp(a.textEditor) },
        "action_move_down" to { a -> LineActions.moveDown(a.textEditor) },
        "action_change_case" to { a -> LineActions.changeCase(a.textEditor) },
        "action_sort_lines" to { a -> LineActions.sortLines(a.textEditor) },
        "action_remove_duplicates" to { a -> LineActions.removeDuplicates(a, a.textEditor) },
        "action_find" to { a -> FindDialog.show(a) },
        "action_goto" to { a -> EditCommands.gotoLineDialog(a) },
        "action_fold" to { a -> if (!a.textEditor.folds.all()) Notice.show(a, AppUi.text(a, "fold_none")) },
        "action_find_folder" to { a -> com.code.ide.browser.ResultsActivity.search(a) },
        "action_quick_open" to { a -> com.code.ide.browser.QuickOpen.show(a) },
        "action_symbols" to { a -> SymbolsDialog.show(a) },   // NAV1
        "action_info" to { a -> CodeNav.info(a) },
        "action_uses" to { a -> CodeNav.uses(a) },
        "action_definition" to { a -> CodeNav.definition(a) },
        "action_rename" to { a -> CodeNav.rename(a) },
        "action_share" to { a -> send(a, a.compatDocument()) },
        "action_preview" to { a -> EditCommands.preview(a) },
        "action_run" to { a -> RunAction.show(a) },
        "action_terminal" to { a -> RunAction.terminal(a) },
        "action_create_shortcut" to { a -> EditCommands.createShortcut(a) },
        "action_settings" to { a -> EditCommands.openPreferences(a) },
        "action_syntax" to { a -> EditorLook.changeSyntax(a) },
        "action_exit" to { a -> EditorState.exit(a) },
    )

    /** Akcje działające też na karcie terminala; pozostałe dotyczą dokumentu, którego wtedy nie widać. */
    private val terminal: Map<String, (CodeActivity) -> Unit> = listOf("action_new", "action_open", "action_settings", "action_exit", "action_find_folder", "action_quick_open").associateWith(actions::getValue) +
        mapOf("action_close" to { a -> a.terminal.close() }, "action_preview" to EditorToolbar::terminal, "action_run" to EditorToolbar::terminal)

    val ids: Set<String> get() = actions.keys

    /** Wykonuje akcję [id]; false – nieznany identyfikator. */
    fun run(a: CodeActivity, id: String): Boolean {
        val action = actions[id] ?: return false
        (if (a.terminal.shown) terminal[id] ?: return true else action)(a)
        return true
    }
}
