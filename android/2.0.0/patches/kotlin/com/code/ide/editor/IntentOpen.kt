package com.code.ide.editor

import com.code.ide.CodeActivity

import android.content.Intent
import android.util.Log
import android.widget.Toast
import com.code.ide.document.Document
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.local.LocalFile
import com.code.ide.fs.implementation.local.LocalFileSystem
import com.code.ide.compat.AppUi
import com.code.ide.compat.UriBridge
import java.io.File

/**
 * Otwieranie z intencji: tekst udostępniony (SEND text/plain),
 * skrót z ekranu głównego ([HomeShortcuts]), content:// (kopia przez UriBridge) i file://. Intencja zużyta → setIntent(null).
 */
object IntentOpen {
    private const val TAG = "Code IDE"

    @JvmStatic
    fun open(a: CodeActivity, intent: Intent?) {
        if (intent == null) return
        val scheme = intent.scheme
        if (scheme == null && intent.action == null) return
        if (scheme != null && intent.data == null) return
        try {
            when {
                intent.action == Intent.ACTION_SEND && intent.type == "text/plain" -> text(a, intent.getStringExtra(Intent.EXTRA_TEXT))
                intent.action == HomeShortcuts.ACTION -> shortcut(a, intent)
                scheme == "content" -> UriBridge.open(a, intent.data)?.let { local(a, it) }
                scheme == "file" -> intent.data?.path?.let { local(a, File(it)) }
            }
        } catch (e: Exception) {
            Log.e(TAG, "open intent", e)
            error(a)
        }
        a.intent = null
    }

    private fun error(a: CodeActivity) =
        Toast.makeText(a.applicationContext, AppUi.text(a, "error_opening"), Toast.LENGTH_SHORT).show()

    private fun local(a: CodeActivity, f: File) {
        val file = LocalFile(f)
        file.fileSystem = LocalFileSystem()
        file.fileSystem?.updateLocalPath(a, file)
        FileActions.open(a, file)
    }

    /** Skrót z ekranu głównego (HomeShortcuts). */
    private fun shortcut(a: CodeActivity, intent: Intent) {
        val file = HomeShortcuts.file(a, intent) ?: run { error(a); return }
        file.isDownloaded = false
        FileActions.open(a, file)
    }

    /** Udostępniony tekst: do pustego, niezmienionego dokumentu bez pliku, inaczej w nowej karcie. */
    private fun text(a: CodeActivity, value: String?) {
        @Suppress("UNCHECKED_CAST")
        val docs = a.openDocuments as java.util.ArrayList<Document>
        val current = a.compatDocument() as? Document
        if (current != null && current.getFile() == null && !current.changed() && current.getText().isEmpty()) {
            current.setText(value ?: "")
            current.setChanged(true)
            EditorController.update(a, false)
            return
        }
        val d = Document(a)
        d.setText(value ?: "")
        d.setChanged(true)
        docs.add(d)
        EditorDocs.change(a, docs.size - 1, true)
        EditorController.update(a, false)
    }
}
