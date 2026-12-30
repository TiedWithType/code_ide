package com.code.ide.editor

import com.code.ide.ui.Notice
import com.code.ide.ui.Ui

import com.code.ide.CodeActivity

import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import com.code.ide.fs.implementation.local.LocalFileSystem
import com.code.ide.document.Document
import com.code.ide.document.LargeFileGuard
import com.code.ide.util.FontUtils
import com.code.ide.ui.AppText
import com.code.ide.ui.AppUi
import com.code.ide.editor.ReadOnlyGuard
import com.code.ide.storage.StorageAccess
import android.widget.LinearLayout
import com.code.ide.ui.Gutter
import com.code.ide.util.Prefs

/**
 * Cykl życia edytora: budowa widoków i słuchaczy w onCreate , ustawienia przy każdym onStart
 * i wczytanie dokumentu do pola (updateEditor). Pasek akcji systemu jest zawsze ukryty – karty i akcje są w [EditorToolbar].
 */
object EditorController {
    /** Ustawienie „Nowy edytor”. */
    const val NEW = "newEditor"

    /** Zawijanie wierszy: edytor bezpośrednio w układzie, w miejscu przewijania w poziomie. */
    private fun unscrolled(scroll: ViewGroup, editor: View) {
        val row = scroll.parent as ViewGroup
        scroll.removeView(editor)
        row.removeView(scroll)
        row.addView(editor, android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** Własny edytor: z ustawień, a przy otwartej karcie ponad 1 MB zawsze, bo dawne pole układałoby ją minutami. */
    private fun own(a: CodeActivity, p: android.content.SharedPreferences) =
        p.getBoolean(NEW, true) || a.openDocuments.any { it.textLength() > LargeFileGuard.OLD_CAP }

    @Suppress("DEPRECATION", "UNCHECKED_CAST")
    @JvmStatic fun create(a: CodeActivity, state: Bundle?) {
        AppText.init(a)
        val p = Prefs.of(a.baseContext)
        com.code.ide.theme.ThemeIO.keepEdits(a)
        val wrap = p.getBoolean("lineWrap", true)
        a.setContentView(AppUi.id(a, "main_window", "layout"))
        fun <T : View> v(name: String): T = a.findViewById(AppUi.id(a, name, "id"))
        val old: ObservableEditText = v("textEditor")
        a.lineNumbers = v("lineNumbers")
        a.lineNumbers.setOnLongClickListener(null)
        a.lineDivider = v("lineDivider")
        a.mProgress = v("progress")
        a.textInfo = v("text_info")
        a.editorOuterLayout = v("mainLayout")
        a.editorInnerLayout = v("editorInnerLayout")
        a.editorHorizontalLayout = v("editorHorizontalLayout")
        a.scrollView = v("scrollview")
        a.keyboardLayout = v("keyboardLayout")
        a.keyboard = v("keyboard")
        if (state != null && state.containsKey("openDocuments")) {
            a.currentDocument = state.getInt("currentDocument")
            @Suppress("UNCHECKED_CAST", "DEPRECATION")
            a.openDocuments = (state.getSerializable("openDocuments") as? ArrayList<Document>)?.also { EditorState.recover(a, it) }
                ?.takeIf { it.isNotEmpty() } ?: arrayListOf(Document(a.applicationContext))
        } else EditorState.load(a)
        if (own(a, p)) {   // własny edytor sam przewija i rysuje numery linii, więc zastępuje całe przewijanie
            val view = CodeView(a)
            view.setWrap(wrap)
            view.history = { again -> EditorActions.run(a, if (again) "action_redo" else "action_undo") }
            a.keyboardLayout.addView(view, a.keyboardLayout.indexOfChild(a.scrollView), LinearLayout.LayoutParams(-1, 0, 1f))
            a.keyboardLayout.removeView(a.scrollView)
            a.textEditor = view
        } else {
            if (wrap) unscrolled(a.editorHorizontalLayout as ViewGroup, old)
            old.setWrapped(wrap)
            a.textEditor = old
        }
        a.textEditor.setTextSelectionListener { start, end ->
            if (a.mTextInfo) (a.compatDocument() as? Document)?.let { a.textInfo.text = it.getNumberWords(start, end) }
            if (a.problems.count > 0) a.problems.updateBar()
        }
        a.textEditor.addTextChangedListener(EditorChanges.watcher(a))
        a.scrollView.setScrollViewListener { _, _, _, _, _ -> a.syntaxHighlight(-1, -1, false) }
        a.textEditor.view.setOnKeyListener(EditorKeys(a, p))
        StorageAccess.requestNotifications(a)
        a.editorOuterLayout.viewTreeObserver.addOnGlobalLayoutListener { ExtraKeys.update(a); a.problems.updateBar() }
        EditorState.removeTempFiles(a)
        if (!p.getBoolean("navigation_tip_read", false))
            Notice.show(a, AppUi.text(a, "navigation_drawer_tip"), action = AppUi.text(a, "got_it"), ms = 15_000) { p.edit().putBoolean("navigation_tip_read", true).apply() }
        EditorDrawer.attach(a)
        a.initialIntent = a.intent
        IntentOpen.open(a, a.intent)
        if (!StorageAccess.hasStorage(a)) StorageAccess.request(a, LocalFileSystem())
    }

    @JvmStatic fun start(a: CodeActivity) {
        val p = Prefs.of(a.baseContext)
        a.currentTheme = EditorLook.theme(a)
        val size = FontUtils.textSizeSp(a)
        a.textEditor.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        a.lineNumbers.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        Gutter.apply(a, p.getBoolean("lineNumbers", true))
        a.syntaxHighlighting = p.getBoolean("syntaxHighlight", true)
        a.extraKeys = p.getBoolean("extraKeys", false)
        ExtraKeys.apply(a)
        a.textWrap = p.getBoolean("lineWrap", true)
        a.highlightSize = int(p.getString("highlightSize", null), 50)
        ReadOnlyGuard.apply(a)
        a.mTextInfo = p.getBoolean("infoPanel", false)
        a.textInfo.visibility = if (a.mTextInfo) View.VISIBLE else View.GONE
        // Rodzaj edytora i zawijanie w dawnym ustawia się przy tworzeniu pola: zmiana wymaga ponownego uruchomienia aktywności.
        val e = a.textEditor
        if (own(a, p) != e is CodeView || e !is CodeView && a.textWrap != e.isWrapped()) {
            Notice.show(a.applicationContext, AppUi.text(a, "restarting"))
            a.finish()
            a.startActivity(Intent(a.applicationContext, a.javaClass))
        } else if (e is CodeView) {
            e.setWrap(a.textWrap)
        } else if (a.textWrap) {
            EditorLayout.wrapWidth(a)
        } else if (e is ObservableEditText) {
            a.previousLineCount = 1
            a.lineNumbers.text = "1"
            e.minWidth = 0
            e.maxWidth = Int.MAX_VALUE
            e.requestLayout()
            e.invalidate()
        }
        Document.setUndoLevel(int(p.getString("undoLevel", null), 100))
        a.tabCharacter = com.code.ide.textops.Indents.unit(p)
        a.textEditor.tabSize = com.code.ide.textops.Indents.size(p)
        a.actionBar?.apply {
            setDisplayShowHomeEnabled(false)
            setDisplayShowTitleEnabled(false)
            title = ""
            hide()
        }
        EditorToolbar.tabs(a)
        val awake = android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        a.window.setFlags(if (p.getBoolean("keepScreenOn", false)) awake else 0, awake)
        EditorLook.spellAndFont(a)
        EditorLoad.start(a)
        Ui.main.postDelayed({ EditorLayout.menus(a) }, 500)
        a.textEditor.requestReflow()
    }

    /** Tekst dokumentu do pola bez zapisu w historii; [keep] przywraca zaznaczenie i przewinięcie. */
    @JvmStatic fun update(a: CodeActivity, keep: Boolean) {
        val d = a.compatDocument() as? Document ?: return
        EditorLook.spellAndFont(a)
        val view = a.textEditor as? CodeView
        val same = view?.shows(d) == true   // powrót na ekran: treść, kursor i przewinięcie są na miejscu
        if (!same) {
            a.autoTextChange = true
            try { a.textEditor.setText(d.getTextSequence()) } finally { a.autoTextChange = false }
        }
        if (view != null) { view.synced(d); EditorHighlight.of(a).paint(d, view) }
        if (keep && !same) {
            a.textEditor.setSelectionNoHack(d.getSelectionStart(), d.getSelectionEnd())
            a.textEditor.restoreScroll(d.getScrollPositionX(), d.getScrollPositionY())
        }
        EditorDocs.lineCount(a)
        EditorDocs.undoRedo(a)
        EditorDocs.save(a)
        EditorToolbar.tabs(a)
        ReadOnlyGuard.apply(a)
        com.code.ide.extension.Welcome.notice(a)
        a.problems.reset()
    }

    private fun int(s: String?, default: Int): Int = s?.trim()?.toIntOrNull() ?: default
}
