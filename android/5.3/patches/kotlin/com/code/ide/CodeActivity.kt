package com.code.ide

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.code.ide.document.Document
import com.code.ide.editor.CodeView
import com.code.ide.editor.EditorEngine
import com.code.ide.editor.EditorHighlight
import com.code.ide.editor.EditorProblems
import com.code.ide.editor.EditorState
import com.code.ide.editor.IntentOpen
import com.code.ide.files.StorageAccess
import com.code.ide.ui.KeyRow
import com.code.ide.ui.Notice

/**
 * Główna aktywność edytora. Trzyma widoki i stan, a logika jest w obiektach Editor*, FileActions, SearchReplace i in.
 */
class CodeActivity : Activity(), StorageAccess.Host {
    /** Akcja czekająca na dostęp do pamięci lub inicjalizację systemu plików. */

    // Widoki (EditorEngine.create)
    lateinit var textEditor: CodeView
    lateinit var textInfo: TextView
    lateinit var mProgress: ProgressBar
    lateinit var editorOuterLayout: FrameLayout
    lateinit var keyboardLayout: LinearLayout
    lateinit var keyboard: KeyRow

    // Stan
    var openDocuments = ArrayList<Document>()
    var currentDocument = 0
    var initialIntent: Intent? = null
    var currentTheme: Any? = null
    val highlight = EditorHighlight(this)
    var mWaitingAction: StorageAccess.Waiting? = null
    private var compatWaitingAction: StorageAccess.Waiting? = null
    val problems = EditorProblems(this)
    var tabCharacter: String = "\t"
    var autoTextChange = false
    var syntaxHighlighting = false
    var mTextInfo = false
    var extraKeys = false
    var lastUndoState = true
    var lastRedoState = true
    var lastSaveState = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Android 13–14 (fitBars działa od 15): CodeView nie jest polem przewijanym, więc bez tego system przesuwa okno zamiast je zmniejszyć
        @Suppress("DEPRECATION")
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        Notice.watch(this)
        EditorEngine.create(this)
        com.code.ide.update.Updater.startup(this, savedInstanceState == null)   // po aktualizacji: informacja; sprawdzenie nowej wersji
    }

    override fun onStart() { super.onStart(); EditorEngine.start(this) }
    override fun onResume() { super.onResume(); EditorState.resume(this) }
    override fun onPause() { EditorState.pause(this); super.onPause() }
    override fun onDestroy() { EditorState.pause(this); super.onDestroy() }
    /** singleTask: każda intencja do działającego edytora (także ten sam plik ponownie). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        IntentOpen.open(this, intent)
    }
    /** Menu opcji systemu wyłączone: menu jest pod ⋮ nagłówka (EditorToolbar). */
    override fun onCreateOptionsMenu(menu: Menu): Boolean = false

    @Deprecated("Activity Result API wymaga AndroidX")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (StorageAccess.result(this, requestCode, resultCode, data)) return
        if (requestCode == StorageAccess.REQ_ALL_FILES) { if (StorageAccess.hasStorage(this)) resumeCompatAction() else cancelCompatAction() }
    }

    /** Bieżący dokument; null przy pustej liście. Indeks poza listą cofa się do ostatniej karty. */
    fun compatDocument(): Document? {
        if (openDocuments.isEmpty()) return null
        if (currentDocument >= openDocuments.size) currentDocument = openDocuments.size - 1
        return openDocuments[currentDocument]
    }

    /** Edytor dla com.code.ide (null przed onCreate). */
    fun compatEditor(): CodeView? = if (::textEditor.isInitialized) textEditor else null
    fun compatAutomaticEdit(): Boolean = autoTextChange
    val emmetSyntaxName: String get() = compatDocument()?.getSyntaxName(this) ?: "text"
    val emmetIndent: String get() = tabCharacter

    fun syntaxHighlight() = highlight.request()

    // Akcja czekająca na zgodę na pamięć (StorageAccess)
    override fun setCompatAction(a: StorageAccess.Waiting?) { mWaitingAction = a }
    override fun saveCompatAction() { compatWaitingAction = mWaitingAction }

    override fun resumeCompatAction() {
        val a = compatWaitingAction
        compatWaitingAction = null
        mWaitingAction = null
        a?.execute()
    }

    override fun cancelCompatAction() {
        compatWaitingAction?.cancel()
        mWaitingAction = null
        compatWaitingAction = null
        Notice.show(this, StorageAccess.deniedMessage(this))
    }
}

