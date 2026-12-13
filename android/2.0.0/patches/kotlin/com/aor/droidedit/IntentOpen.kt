package com.aor.droidedit

import android.content.Intent
import android.util.Log
import android.widget.Toast
import com.aor.droidedit.document.Document
import com.aor.droidedit.fs.implementation.FSFile
import com.aor.droidedit.fs.implementation.local.LocalFile
import com.aor.droidedit.fs.implementation.local.LocalFileSystem
import com.code.ide.compat.AppUi
import com.code.ide.compat.B64
import com.code.ide.compat.UriBridge
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InvalidClassException
import java.io.ObjectInputStream
import java.io.ObjectStreamClass

/**
 * Otwieranie z intencji (M5p; dawniej openFromIntent/openTextIntent w smali): tekst udostępniony (SEND text/plain),
 * skrót z ekranu głównego (akcja „shortcut”), content:// (kopia przez UriBridge) i file://. Intencja zużyta → setIntent(null).
 */
object IntentOpen {
    private const val TAG = "Code IDE"

    @JvmStatic
    fun open(a: DroidEditActivity, intent: Intent?) {
        if (intent == null) return
        val scheme = intent.scheme
        if (scheme == null && intent.action == null) return
        if (scheme != null && intent.data == null) return
        try {
            when {
                intent.action == Intent.ACTION_SEND && intent.type == "text/plain" -> text(a, intent.getStringExtra(Intent.EXTRA_TEXT))
                intent.action == "shortcut" -> shortcut(a, intent)
                scheme == "content" -> UriBridge.open(a, intent.data)?.let { local(a, it) }
                scheme == "file" -> intent.data?.path?.let { local(a, File(it)) }
            }
        } catch (e: Exception) {
            Log.e(TAG, "open intent", e)
            error(a)
        }
        a.intent = null
    }

    private fun error(a: DroidEditActivity) =
        Toast.makeText(a.applicationContext, AppUi.text(a, "error_opening"), Toast.LENGTH_SHORT).show()

    private fun local(a: DroidEditActivity, f: File) {
        val file = LocalFile(f)
        file.fileSystem = LocalFileSystem()
        file.fileSystem?.updateLocalPath(a, file)
        FileActions.open(a, file)
    }

    /** Skrót: plik zapisany serializacją Javy (B64, format 1.0.0); kodowanie w skrócie pomijane (od M5a tylko UTF-8). */
    private fun shortcut(a: DroidEditActivity, intent: Intent) {
        val data = intent.getStringExtra("file")
        if (data == null) { error(a); return }
        val file = readFile(B64.decode(data)) ?: run { error(a); return }
        file.isDownloaded = false
        FileActions.open(a, file)
    }

    /**
     * Odczyt pliku ze skrótu. Aktywność przyjmuje intencje z zewnątrz, więc dozwolone są tylko klasy aplikacji
     * i podstawowe typy Javy (bez dowolnych klas z danych intencji).
     */
    @JvmStatic
    fun readFile(bytes: ByteArray): FSFile? = SafeInput(bytes).use { it.readObject() as? FSFile }

    private class SafeInput(bytes: ByteArray) : ObjectInputStream(ByteArrayInputStream(bytes)) {
        override fun resolveClass(desc: ObjectStreamClass): Class<*> {
            if (!allowed(desc.name)) throw InvalidClassException(desc.name, "niedozwolona klasa")
            return super.resolveClass(desc)
        }
    }

    @JvmStatic
    fun allowed(name: String): Boolean {
        val n = name.trimStart('[').removePrefix("L").removeSuffix(";")
        return n.length == 1 ||   // tablice typów prostych (np. [B)
            n.startsWith("com.aor.droidedit.fs.") || n.startsWith("com.code.ide.storage.") ||
            n in setOf("java.io.File", "java.lang.String", "java.lang.Number", "java.lang.Integer", "java.lang.Long",
                "java.lang.Boolean", "java.util.ArrayList", "java.util.HashMap", "java.util.Date")
    }

    /** Udostępniony tekst: do pustego, niezmienionego dokumentu bez pliku, inaczej w nowej karcie. */
    private fun text(a: DroidEditActivity, value: String?) {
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
