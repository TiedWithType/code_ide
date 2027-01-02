package com.code.ide.editor

import android.util.TypedValue
import android.view.View
import android.widget.FrameLayout
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.files.LocalFileSystem
import com.code.ide.files.StorageAccess
import com.code.ide.fonts.FontsEngine
import com.code.ide.text.PieceTable
import com.code.ide.ui.AppText
import com.code.ide.ui.AppUi
import com.code.ide.ui.Notice
import com.code.ide.ui.Ui
import com.code.ide.util.Prefs
import java.io.File

/**
 * Cykl życia edytora: budowa widoków i słuchaczy w onCreate , ustawienia przy każdym onStart
 * i wczytanie dokumentu do pola (updateEditor). Pasek akcji systemu jest zawsze ukryty – karty i akcje są w [EditorToolbar].
 */
object EditorEngine {
    /** Od tylu znaków szukanie i liczenie słów idą w tle. */
    const val LARGE = 150_000

    fun create(a: CodeActivity, restored: Boolean) {
        AppText.init(a)
        val p = Prefs.of(a.baseContext)
        a.setContentView(AppUi.id(a, "main_window", "layout"))
        fun <T : View> v(name: String): T = a.findViewById(AppUi.id(a, name, "id"))
        a.textEditor = v("textEditor")
        a.mProgress = v("progress")
        a.mProgress.isIndeterminate = true   // czas pracy nad dużym plikiem jest nieznany
        a.textInfo = v("text_info")
        a.editorOuterLayout = v("mainLayout")
        a.keyboardLayout = v("keyboardLayout")
        a.keyboard = v("keyboard")
        // licznik przy dolnej krawędzi edytora: nad paskiem klawiszy i panelem problemów, nie na nich
        a.keyboardLayout.getChildAt(0).addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, _ -> a.textInfo.translationY = (bottom - a.keyboardLayout.height).toFloat() }
        PieceTable.spillDir = File(a.filesDir, "state")   // treść dużych kart; zbędne pliki usuwa PieceTable.pruneSpills po zapisie stanu
        EditorState.load(a)
        a.textEditor.history = { again -> EditorActions.run(a, if (again) "action_redo" else "action_undo") }
        a.textEditor.selected = { start, end ->
            if (a.mTextInfo) a.compatDocument()?.let { a.textInfo.text = it.getNumberWords(start, end) }
            if (a.problems.count > 0) a.problems.updateBar()
        }
        a.textEditor.addTextChangedListener(EditorChanges.watcher(a))
        val keys = EditorKeys(a, p)
        a.keys = keys
        a.textEditor.setOnKeyListener(keys)
        a.textEditor.setOnFocusChangeListener { _, on -> if (!on) keys.released() }
        a.textEditor.viewTreeObserver.addOnWindowFocusChangeListener { on -> if (!on) keys.released() }
        StorageAccess.requestNotifications(a)
        a.editorOuterLayout.viewTreeObserver.addOnGlobalLayoutListener { ExtraKeys.update(a); a.problems.updateBar() }
        EditorState.removeTempFiles(a)
        if (!p.getBoolean("navigation_tip_read", false))
            Notice.show(a, AppUi.text(a, "navigation_drawer_tip"), action = AppUi.text(a, "got_it"), ms = 15_000) { p.edit().putBoolean("navigation_tip_read", true).apply() }
        EditorDrawer.attach(a)
        a.initialIntent = a.intent
        if (!restored) IntentOpen.open(a, a.intent)   // odtworzony ekran: intencja została już obsłużona
        if (!StorageAccess.hasStorage()) StorageAccess.request(a, LocalFileSystem())
    }

    fun start(a: CodeActivity) {
        val p = Prefs.of(a.baseContext)
        a.currentTheme = EditorLook.theme(a)
        val e = a.textEditor
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, FontsEngine.textSizeSp(a))
        e.numbered = p.getBoolean("lineNumbers", true)
        e.folds.set(p.getBoolean(CodeFolds.ON, true), int(p.getString(CodeFolds.LINES, null), CodeFolds.MIN))
        a.syntaxHighlighting = p.getBoolean("syntaxHighlight", true)
        a.extraKeys = p.getBoolean("extraKeys", false)
        ExtraKeys.apply(a)
        ReadOnlyGuard.apply(a)
        a.mTextInfo = p.getBoolean("infoPanel", false)
        a.textInfo.visibility = if (a.mTextInfo && !a.terminal.shown) View.VISIBLE else View.GONE
        val wrap = p.getBoolean("lineWrap", true)
        if (e.wrap != wrap) e.setWrap(wrap)
        Document.setUndoLevel(int(p.getString("undoLevel", null), 100))
        a.tabCharacter = com.code.ide.text.Indents.unit(p)
        e.tabSize = com.code.ide.text.Indents.size(p)
        a.actionBar?.apply {
            setDisplayShowHomeEnabled(false)
            setDisplayShowTitleEnabled(false)
            title = ""
            hide()
        }
        EditorToolbar.tabs(a)
        val awake = android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        a.window.setFlags(if (p.getBoolean("keepScreenOn", false)) awake else 0, awake)
        a.terminal.style()
        EditorLook.spellAndFont(a)
        update(a, true)
        Ui.main.postDelayed({ margins(a) }, 500)
    }

    /** Tekst dokumentu do pola bez zapisu w historii; [keep] przywraca zaznaczenie i przewinięcie. */
    fun update(a: CodeActivity, keep: Boolean) {
        val d = a.compatDocument() ?: return
        EditorLook.spellAndFont(a)
        val view = a.textEditor
        val same = view.shows(d)   // powrót na ekran: treść, kursor i przewinięcie są na miejscu
        if (!same) {
            a.autoTextChange = true
            try { view.setText(d.getTextSequence()) } finally { a.autoTextChange = false }
        }
        view.synced(d)
        a.highlight.paint(d)
        if (keep && !same) {
            view.folds.restore(d.folds)
            view.setSelection(d.getSelectionStart(), d.getSelectionEnd())
            view.restoreScroll(d.getScrollPositionX(), d.getScrollPositionY())
        }
        EditorDocs.undoRedo(a)
        EditorDocs.save(a)
        EditorToolbar.tabs(a)
        ReadOnlyGuard.apply(a)
        com.code.ide.extension.Welcome.notice(a)
        a.problems.reset()
    }

    /** Marginesy 2 dp nad dolną krawędzią (po starcie, z opóźnieniem). */
    private fun margins(a: CodeActivity) {
        val px = Ui.dp(a, 2)
        (a.keyboardLayout.layoutParams as FrameLayout.LayoutParams).setMargins(0, 0, 0, px)
        (a.textInfo.layoutParams as FrameLayout.LayoutParams).setMargins(0, 0, px, px)
        a.keyboardLayout.requestLayout()
        a.textInfo.requestLayout()
    }

    private fun int(s: String?, default: Int): Int = s?.trim()?.toIntOrNull() ?: default
}
