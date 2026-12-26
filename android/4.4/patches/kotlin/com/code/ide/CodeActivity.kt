package com.code.ide

import com.code.ide.ui.Notice
import com.code.ide.editor.*

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import com.code.ide.ui.KeyRow
import android.os.Bundle
import android.view.Menu
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.code.ide.editor.ObservableEditText
import com.code.ide.editor.ObservableScrollView
import com.code.ide.document.Document
import com.code.ide.fs.tasks.RetryListing
import com.code.ide.storage.StorageAccess

/**
 * Główna aktywność edytora. Trzyma widoki i stan, a logika jest w obiektach Editor*, FileActions, SearchReplace i in.
 */
class CodeActivity : Activity() {
    /** Akcja czekająca na dostęp do pamięci lub inicjalizację systemu plików. */
    interface Action { fun execute() }

    // Widoki (EditorController.create)
    lateinit var textEditor: ObservableEditText
    lateinit var scrollView: ObservableScrollView
    lateinit var lineNumbers: TextView
    lateinit var lineDivider: View
    lateinit var textInfo: TextView
    lateinit var mProgress: ProgressBar
    lateinit var editorOuterLayout: FrameLayout
    lateinit var editorInnerLayout: LinearLayout
    var editorHorizontalLayout: HorizontalScrollView? = null
    lateinit var keyboardLayout: LinearLayout
    lateinit var keyboard: KeyRow

    // Stan
    var openDocuments = ArrayList<Document>()
    var currentDocument = 0
    var initialIntent: Intent? = null
    var currentTheme: Any? = null
    var shTask: Runnable? = null
    var mWaitingAction: Action? = null
    private var compatWaitingAction: Action? = null
    val problems = EditorProblems(this)
    var tabCharacter: String = "\t"
    var autoTextChange = false
    var syntaxHighlighting = false
    var highlightSize = 0
    var textWrap = false
    var mTextInfo = false
    var extraKeys = false
    var updateLineCount = false
    var previousLineCount = 1
    var lastUndoState = true
    var lastRedoState = true
    var lastSaveState = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notice.watch(this)
        EditorController.create(this, savedInstanceState)
        com.code.ide.update.Updater.startup(this, savedInstanceState == null)   // po aktualizacji: informacja; sprawdzenie nowej wersji
    }

    override fun onStart() { super.onStart(); EditorController.start(this) }
    override fun onResume() { super.onResume(); EditorState.resume(this) }
    override fun onPause() { EditorState.pause(this); super.onPause() }
    override fun onDestroy() { EditorState.pause(this); super.onDestroy() }
    /** singleTask: każda intencja do działającego edytora (także ten sam plik ponownie). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        IntentOpen.open(this, intent)
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)   // AUD-C: stan widoków (pole edytora ma isSaveEnabled = false – treść nie trafia do Bundle)
        EditorState.saveInstance(this, outState)
    }

    @Suppress("DEPRECATION", "UNCHECKED_CAST")
    public override fun onRestoreInstanceState(state: Bundle) {
        super.onRestoreInstanceState(state)
        if (!state.containsKey("openDocuments")) return
        val docs = (state.getSerializable("openDocuments") as? ArrayList<*>)?.filterIsInstance<Document>()
        if (docs.isNullOrEmpty()) return   // AUD-C: bez ślepego rzutowania; uszkodzony stan → karty z create()
        currentDocument = state.getInt("currentDocument")
        val list = ArrayList(docs)
        EditorState.recover(this, list)
        if (list.isEmpty()) return
        openDocuments = list
        EditorController.update(this, true)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        EditorLayout.configurationChanged(this)
        super.onConfigurationChanged(newConfig)
    }

    /** Menu opcji systemu wyłączone: menu jest pod ⋮ nagłówka (EditorToolbar). */
    override fun onCreateOptionsMenu(menu: Menu): Boolean = false

    @Deprecated("Activity Result API wymaga AndroidX")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (StorageAccess.result(this, requestCode, resultCode, data)) return
        if (requestCode == StorageAccess.REQ_ALL_FILES) { if (StorageAccess.hasStorage(this)) resumeCompatAction() else cancelCompatAction() }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) =
        com.code.ide.editor.RunAction.permission(this, requestCode, grantResults)

    /** Bieżący dokument; null przy pustej liście. Indeks poza listą cofa się do ostatniej karty. */
    fun compatDocument(): Document? {
        if (openDocuments.isEmpty()) return null
        if (currentDocument >= openDocuments.size) currentDocument = openDocuments.size - 1
        return openDocuments[currentDocument]
    }

    /** Edytor dla com.code.ide (null przed onCreate). */
    fun compatEditor(): ObservableEditText? = if (::textEditor.isInitialized) textEditor else null
    fun compatAutomaticEdit(): Boolean = autoTextChange
    val emmetSyntaxName: String get() = compatDocument()?.getSyntaxName(this) ?: "text"
    val emmetIndent: String get() = tabCharacter

    fun syntaxHighlight(start: Int, end: Int, change: Boolean) = EditorHighlight.request(this, start, end, change)

    // Akcja czekająca na zgodę na pamięć (StorageAccess)
    fun setCompatAction(a: Action?) { mWaitingAction = a }
    fun saveCompatAction() { compatWaitingAction = mWaitingAction }

    fun resumeCompatAction() {
        val a = compatWaitingAction
        compatWaitingAction = null
        mWaitingAction = null
        a?.execute()
    }

    fun cancelCompatAction() {
        (compatWaitingAction as? RetryListing)?.cancel()
        mWaitingAction = null
        compatWaitingAction = null
        Notice.show(this, StorageAccess.deniedMessage(this))
    }
}

