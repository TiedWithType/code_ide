package com.code.ide.compat

import android.preference.PreferenceManager
import android.widget.Toast
import com.aor.droidedit.DroidEditActivity
import com.aor.droidedit.document.Document
import java.util.Collections
import java.util.WeakHashMap

/**
 * Edytowalność edytora = przełącznik „Tylko do odczytu” i dokument w kodowaniu innym niż Unicode
 * ([Document.isLocked]: plik spoza UTF-8 – pokazany w stronie kodowej Windows, zapis go nie uszkodzi).
 * Wołane z onStart, z menu „Tylko do odczytu” i po każdej zmianie karty (updateEditor).
 */
object ReadOnlyGuard {
    private val told: MutableSet<Document> = Collections.newSetFromMap(WeakHashMap())

    @JvmStatic
    fun apply(activity: DroidEditActivity) {
        val editor = activity.compatEditor() ?: return
        val doc = activity.compatDocument() as? Document
        @Suppress("DEPRECATION")
        val readOnly = PreferenceManager.getDefaultSharedPreferences(activity).getBoolean("readOnly", false)
        val locked = doc?.isLocked() == true
        editor.setEditable(!readOnly && !locked)
        if (locked && told.add(doc!!)) {
            Toast.makeText(activity, AppUi.text(activity, "doc_legacy_read_only", doc.getName(),
                doc.getHumanEncoding()), Toast.LENGTH_LONG).show()
        }
    }
}
