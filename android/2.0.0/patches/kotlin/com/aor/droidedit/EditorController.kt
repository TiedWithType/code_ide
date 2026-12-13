package com.aor.droidedit

import android.content.Intent
import android.inputmethodservice.Keyboard
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.preference.PreferenceManager
import android.util.TypedValue
import android.view.View
import android.widget.Toast
import com.aor.droidedit.custom.MessageBarController
import com.aor.droidedit.fs.implementation.local.LocalFileSystem
import com.aor.droidedit.document.Document
import com.aor.droidedit.util.FontUtils
import com.aor.droidedit.util.TooltipListener
import com.code.ide.compat.AppText
import com.code.ide.compat.AppUi
import com.code.ide.compat.ExtraRow
import com.code.ide.compat.ReadOnlyGuard
import com.code.ide.compat.StorageAccess
import com.code.ide.ui.Gutter

/**
 * Cykl życia edytora: budowa widoków i słuchaczy w onCreate (M5u), ustawienia przy każdym onStart (M5s; dawniej
 * 538 linii smali) i wczytanie dokumentu do pola (updateEditor). Pasek akcji systemu jest zawsze ukryty – karty i akcje są w [EditorToolbar].
 */
object EditorController {

    @Suppress("DEPRECATION", "UNCHECKED_CAST")
    @JvmStatic fun create(a: DroidEditActivity, state: Bundle?) {
        AppText.init(a)
        val p = PreferenceManager.getDefaultSharedPreferences(a.baseContext)
        a.setTheme(AppUi.id(a, "DroidEdit_Theme", "style"))
        val wrap = p.getBoolean("lineWrap", true)
        a.setContentView(AppUi.id(a, if (wrap) "main_window_wrapped" else "main_window", "layout"))
        fun <T : View> v(name: String): T = a.findViewById(AppUi.id(a, name, "id"))
        a.textEditor = v("textEditor")
        a.textEditor.setWrapped(wrap)
        a.lineNumbers = v("lineNumbers")
        a.lineNumbers.setOnLongClickListener(null)
        a.lineDivider = v("lineDivider")
        a.mProgress = v("progress")
        a.textInfo = v("text_info")
        a.docFindAnim = v("documentsFindAnimator")
        a.editorOuterLayout = v("mainLayout")
        a.editorInnerLayout = v("editorInnerLayout")
        a.editorHorizontalLayout = v("editorHorizontalLayout")
        a.documentListDrawer = v("SlidingDrawer")
        a.documentListButton = v("documentListButton")
        a.findButton = v("findButton")
        a.replaceButton = v("replaceButton")
        a.replaceAllButton = v("replaceAllButton")
        a.findText = v("findEdit")
        a.replaceText = v("replaceEdit")
        a.toggleWrap = v("checkBoxWrap")
        a.toggleIgnoreCase = v("checkBoxIgnoreCase")
        a.toggleRegularExpression = v("checkBoxRegularExpression")
        a.scrollView = v("scrollview")
        a.keyboardLayout = v("keyboardLayout")
        a.keyboard = v("keyboard")
        a.keyboard.keyboard = Keyboard(a.applicationContext, AppUi.id(a, "keyboard", "xml"))
        if (state != null) {
            a.currentDocument = state.getInt("currentDocument")
            @Suppress("UNCHECKED_CAST", "DEPRECATION")
            a.openDocuments = state.getSerializable("openDocuments") as? ArrayList<Document> ?: arrayListOf(Document(a.applicationContext))
        } else EditorState.load(a)
        a.textEditor.setTextSelectionListener { start, end ->
            if (a.documentListDrawer.isOpened && a.docFindAnim.displayedChild == 1) SearchReplace.updateReplaceState(a)
            if (a.mTextInfo) (a.compatDocument() as? Document)?.let { a.textInfo.text = it.getNumberWords(start, end) }
        }
        a.textEditor.addTextChangedListener(EditorChanges.watcher(a))
        a.scrollView.setScrollViewListener { _, _, _, _, _ -> a.syntaxHighlight(-1, -1, false) }
        a.textEditor.setOnKeyListener(EditorKeys(a, p))
        FindPanel.attach(a)
        for (b in listOf(a.findButton, a.replaceButton, a.replaceAllButton, a.toggleWrap, a.toggleIgnoreCase, a.toggleRegularExpression))
            b.setOnLongClickListener(TooltipListener(a))
        a.keyboard.setOnKeyboardActionListener(ExtraKeys(a))
        a.extraKeys = true
        ExtraKeys.show(a)
        StorageAccess.requestNotifications(a)
        a.editorOuterLayout.viewTreeObserver.addOnGlobalLayoutListener(ExtraKeys(a))
        EditorState.removeTempFiles(a)
        if (!p.getBoolean("navigation_tip_read", false))
            MessageBarController(v("undobar")) { p.edit().putBoolean("navigation_tip_read", true).apply() }
                .showUndoBar(false, AppUi.text(a, "navigation_drawer_tip"))
        EditorDrawer.attach(a)
        a.initialIntent = a.intent
        IntentOpen.open(a, a.intent)
        if (!StorageAccess.hasStorage(a)) StorageAccess.request(a, LocalFileSystem())
    }

    @Suppress("DEPRECATION")
    @JvmStatic fun start(a: DroidEditActivity) {
        val p = PreferenceManager.getDefaultSharedPreferences(a.baseContext)
        a.currentTheme = EditorLook.theme(a, p.getString("themePrefId", "0"))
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
            Toast.makeText(a.applicationContext, AppUi.text(a, "restarting"), Toast.LENGTH_LONG).show()
            a.finish()
            a.startActivity(Intent(a.applicationContext, a.javaClass))
        } else if (a.textWrap) {
            EditorLayout.wrapWidth(a, a.documentListDrawer.isOpened)
        } else {
            a.previousLineCount = 1
            a.lineNumbers.text = "1"
            a.textEditor.minWidth = 0
            a.textEditor.maxWidth = Int.MAX_VALUE
            a.textEditor.requestLayout()
            a.textEditor.invalidate()
        }
        Document.setUndoLevel(int(p.getString("undoLevel", null), 100))
        a.tabCharacter = if (p.getBoolean("spaceTab", false))
            " ".repeat(int(p.getString("spaceTabSize", null), 2).coerceIn(2, 8)) else "\t"
        a.actionBar?.apply {
            setDisplayShowHomeEnabled(false)
            setDisplayShowTitleEnabled(false)
            title = ""
            hide()
        }
        EditorToolbar.tabs(a)
        a.documentListDrawer.visibility = View.GONE
        @Suppress("DEPRECATION")
        if (p.getBoolean("lowProfile", false)) a.editorOuterLayout.systemUiVisibility = View.SYSTEM_UI_FLAG_LOW_PROFILE
        EditorLook.spellAndFont(a)
        EditorLoad.start(a)
        Handler(Looper.getMainLooper()).postDelayed({ EditorLayout.menus(a) }, 500)
        a.textEditor.requestReflow()
    }

    /** Tekst dokumentu do pola bez zapisu w historii; [keep] przywraca zaznaczenie i przewinięcie. */
    @JvmStatic fun update(a: DroidEditActivity, keep: Boolean) {
        val d = a.compatDocument() as? Document ?: return
        EditorLook.spellAndFont(a)
        a.autoTextChange = true
        try { a.textEditor.setText(d.getText()) } finally { a.autoTextChange = false }
        if (keep) {
            a.textEditor.setSelectionNoHack(d.getSelectionStart(), d.getSelectionEnd())
            EditorLoad.restoreScroll(a, d)
        }
        EditorDocs.lineCount(a)
        EditorDocs.undoRedo(a)
        EditorDocs.save(a)
        EditorToolbar.tabs(a)
        ReadOnlyGuard.apply(a)
    }

    private fun int(s: String?, default: Int): Int = s?.trim()?.toIntOrNull() ?: default
}
