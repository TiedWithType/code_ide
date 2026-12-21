package com.code.ide

import com.code.ide.editor.*

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.inputmethodservice.KeyboardView
import android.os.Bundle
import android.view.Menu
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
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
    lateinit var keyboard: KeyboardView

    // Stan
    var openDocuments = ArrayList<Document>()
    var currentDocument = 0
    var initialIntent: Intent? = null
    var currentTheme: Any? = null
    var shTask: Runnable? = null
    var mWaitingAction: Action? = null
    private var compatWaitingAction: Action? = null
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

    /** false do czasu decyzji w oknie danych 1.x (LegacyData): widoki nie istnieją, cykl życia nic nie robi. */
    private var ready = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HomeShortcuts.migrate(this)
        if (!LegacyData.check(this)) return
        com.code.ide.util.GoogleFonts.prefetch(this)   // FONT3: DM Mono/Space Mono w tle przy starcie
        ready = true
        EditorController.create(this, savedInstanceState)
        com.code.ide.update.Updater.startup(this)   // po aktualizacji: informacja; sprawdzenie raz na dobę
    }

    override fun onStart() { super.onStart(); if (ready) EditorController.start(this) }
    override fun onResume() { super.onResume(); if (ready) EditorState.resume(this) }
    override fun onPause() { if (ready) EditorState.pause(this); super.onPause() }
    override fun onDestroy() { if (ready) EditorState.pause(this); super.onDestroy() }
    /** singleTask: każda intencja do działającego edytora (także ten sam plik ponownie); przed gotowością – na później. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (ready) IntentOpen.open(this, intent) else setIntent(intent)
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)   // AUD-C: stan widoków (pole edytora ma isSaveEnabled = false – treść nie trafia do Bundle)
        if (ready) EditorState.saveInstance(this, outState)
    }

    @Suppress("DEPRECATION", "UNCHECKED_CAST")
    public override fun onRestoreInstanceState(state: Bundle) {
        super.onRestoreInstanceState(state)
        if (!ready || !state.containsKey("openDocuments")) return
        val docs = (state.getSerializable("openDocuments") as? ArrayList<*>)?.filterIsInstance<Document>()
        if (docs.isNullOrEmpty()) return   // AUD-C: bez ślepego rzutowania; uszkodzony stan → karty z create()
        currentDocument = state.getInt("currentDocument").coerceIn(0, docs.size - 1)
        openDocuments = ArrayList(docs)
        EditorController.update(this, true)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        if (ready) EditorLayout.configurationChanged(this)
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
        Toast.makeText(this, StorageAccess.deniedMessage(this), Toast.LENGTH_LONG).show()
    }
}

