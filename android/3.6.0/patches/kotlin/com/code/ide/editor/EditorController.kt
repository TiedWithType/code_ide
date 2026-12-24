package com.code.ide.editor

import com.code.ide.ui.Notice
import com.code.ide.ui.Ui

import com.code.ide.CodeActivity

import android.content.Intent
import android.inputmethodservice.Keyboard
import android.os.Bundle
import android.preference.PreferenceManager
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import com.code.ide.fs.implementation.local.LocalFileSystem
import com.code.ide.document.Document
import com.code.ide.util.FontUtils
import com.code.ide.ui.AppText
import com.code.ide.ui.AppUi
import com.code.ide.ui.ExtraRow
import com.code.ide.editor.ReadOnlyGuard
import com.code.ide.storage.StorageAccess
import com.code.ide.ui.Gutter

/**
 * Cykl życia edytora: budowa widoków i słuchaczy w onCreate , ustawienia przy każdym onStart
 * i wczytanie dokumentu do pola (updateEditor). Pasek akcji systemu jest zawsze ukryty – karty i akcje są w [EditorToolbar].
 */
object EditorController {

    /** Zawijanie wierszy: edytor bezpośrednio w układzie, w miejscu przewijania w poziomie. */
    private fun unscrolled(scroll: ViewGroup, editor: View) {
        val row = scroll.parent as ViewGroup
        scroll.removeView(editor)
        row.removeView(scroll)
        row.addView(editor, android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    @Suppress("DEPRECATION", "UNCHECKED_CAST")
    @JvmStatic fun create(a: CodeActivity, state: Bundle?) {
        AppText.init(a)
        val p = PreferenceManager.getDefaultSharedPreferences(a.baseContext)
        com.code.ide.theme.ThemeIO.keepEdits(a)
        val wrap = p.getBoolean("lineWrap", true)
        a.setContentView(AppUi.id(a, "main_window", "layout"))
        fun <T : View> v(name: String): T = a.findViewById(AppUi.id(a, name, "id"))
        a.textEditor = v("textEditor")
        if (wrap) unscrolled(v("editorHorizontalLayout"), a.textEditor)
        a.textEditor.setWrapped(wrap)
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
        a.keyboard.keyboard = Keyboard(a.applicationContext, AppUi.id(a, "keyboard", "xml"))
        if (state != null && state.containsKey("openDocuments")) {
            a.currentDocument = state.getInt("currentDocument")
            @Suppress("UNCHECKED_CAST", "DEPRECATION")
            a.openDocuments = (state.getSerializable("openDocuments") as? ArrayList<Document>)?.also { EditorState.recover(a, it) }
                ?.takeIf { it.isNotEmpty() } ?: arrayListOf(Document(a.applicationContext))
        } else EditorState.load(a)
        a.textEditor.setTextSelectionListener { start, end ->
            if (a.mTextInfo) (a.compatDocument() as? Document)?.let { a.textInfo.text = it.getNumberWords(start, end) }
        }
        a.textEditor.addTextChangedListener(EditorChanges.watcher(a))
        a.scrollView.setScrollViewListener { _, _, _, _, _ -> a.syntaxHighlight(-1, -1, false) }
        a.textEditor.setOnKeyListener(EditorKeys(a, p))
        a.keyboard.setOnKeyboardActionListener(ExtraKeys(a))
        a.extraKeys = true
        ExtraKeys.show(a)
        StorageAccess.requestNotifications(a)
        a.editorOuterLayout.viewTreeObserver.addOnGlobalLayoutListener(ExtraKeys(a))
        EditorState.removeTempFiles(a)
        if (!p.getBoolean("navigation_tip_read", false))
            Notice.show(a, AppUi.text(a, "navigation_drawer_tip"), action = AppUi.text(a, "got_it"), ms = 15_000) { p.edit().putBoolean("navigation_tip_read", true).apply() }
        EditorDrawer.attach(a)
        a.initialIntent = a.intent
        IntentOpen.open(a, a.intent)
        if (!StorageAccess.hasStorage(a)) StorageAccess.request(a, LocalFileSystem())
    }

    @Suppress("DEPRECATION")
    @JvmStatic fun start(a: CodeActivity) {
        val p = PreferenceManager.getDefaultSharedPreferences(a.baseContext)
        a.currentTheme = EditorLook.theme(a)
        val size = FontUtils.textSizeSp(a)
        a.textEditor.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        a.lineNumbers.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        Gutter.apply(a, p.getBoolean("lineNumbers", true))
        a.syntaxHighlighting = p.getBoolean("syntaxHighlight", true)
        a.extraKeys = p.getBoolean("extraKeys", false)
        ExtraRow.apply(a.keyboard)
        a.textWrap = p.getBoolean("lineWrap", true)
        a.highlightSize = int(p.getString("highlightSize", null), 50)
        ReadOnlyGuard.apply(a)
        a.mTextInfo = p.getBoolean("infoPanel", false)
        a.textInfo.visibility = if (a.mTextInfo) View.VISIBLE else View.GONE
        // Zawijanie ustawia się przy tworzeniu pola: zmiana wymaga ponownego uruchomienia aktywności.
        if (a.textWrap != a.textEditor.isWrapped()) {
            Notice.show(a.applicationContext, AppUi.text(a, "restarting"))
            a.finish()
            a.startActivity(Intent(a.applicationContext, a.javaClass))
        } else if (a.textWrap) {
            EditorLayout.wrapWidth(a)
        } else {
            a.previousLineCount = 1
            a.lineNumbers.text = "1"
            a.textEditor.minWidth = 0
            a.textEditor.maxWidth = Int.MAX_VALUE
            a.textEditor.requestLayout()
            a.textEditor.invalidate()
        }
        Document.setUndoLevel(int(p.getString("undoLevel", null), 100))
        a.tabCharacter = com.code.ide.textops.Indents.unit(p.getBoolean("spaceTab", false), int(p.getString("spaceTabSize", null), 2))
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
        a.autoTextChange = true
        try { a.textEditor.setText(d.getTextSequence()) } finally { a.autoTextChange = false }
        if (keep) {
            a.textEditor.setSelectionNoHack(d.getSelectionStart(), d.getSelectionEnd())
            EditorLoad.restoreScroll(a, d)
        }
        EditorDocs.lineCount(a)
        EditorDocs.undoRedo(a)
        EditorDocs.save(a)
        EditorToolbar.tabs(a)
        ReadOnlyGuard.apply(a)
        com.code.ide.extension.BaseSyntax.notice(a)
    }

    private fun int(s: String?, default: Int): Int = s?.trim()?.toIntOrNull() ?: default
}
