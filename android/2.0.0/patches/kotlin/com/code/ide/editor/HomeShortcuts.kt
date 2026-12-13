package com.code.ide.editor

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.util.Log
import com.code.ide.CodeActivity
import com.code.ide.compat.B64
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FsJson
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.InvalidClassException
import java.io.ObjectInputStream
import java.io.ObjectStreamClass

/**
 * Skróty plików na ekranie głównym: intencja „shortcut” do [CodeActivity] z plikiem w JSON (FsJson, extra „fileJson”).
 * Skróty z wersji 1.x (inna aktywność, plik jako serializacja Javy) są przepisywane przy uruchomieniu ([migrate]).
 */
object HomeShortcuts {
    const val ACTION = "shortcut"
    private const val EXTRA = "fileJson"
    private const val OLD_EXTRA = "file"
    private const val TAG = "CodeIDE"

    @JvmStatic
    fun intent(context: Context, file: FSFile): Intent = Intent(ACTION)
        .setComponent(ComponentName(context, CodeActivity::class.java))
        .putExtra(EXTRA, FsJson.encode(file).toString())

    /** Plik ze skrótu; null dla uszkodzonego albo nieznanego. */
    @JvmStatic
    fun file(context: Context, intent: Intent): FSFile? = try {
        intent.getStringExtra(EXTRA)?.let { FsJson.decode(JSONObject(it), FsJson.resolver(context)) as? FSFile }
    } catch (e: Exception) {
        null
    }

    /** Przypięte skróty z 1.x → nowa aktywność i JSON (raz; skróty już przepisane są pomijane). */
    @JvmStatic
    fun migrate(context: Context) {
        try {
            val sm = context.getSystemService(ShortcutManager::class.java) ?: return
            val target = ComponentName(context, CodeActivity::class.java)
            val updated = sm.pinnedShortcuts.mapNotNull { s ->
                val old = s.intent ?: return@mapNotNull null
                val data = old.getStringExtra(OLD_EXTRA) ?: return@mapNotNull null
                val file = readLegacy(B64.decode(data)) ?: return@mapNotNull null
                file.isDownloaded = false
                ShortcutInfo.Builder(context, s.id).setIntent(intent(context, file).setComponent(target)).build()
            }
            if (updated.isEmpty()) return
            sm.updateShortcuts(updated)
            try { sm.enableShortcuts(updated.map { it.id }) } catch (_: Exception) {}
        } catch (e: Exception) {
            Log.e(TAG, "skróty 1.x", e)
        }
    }

    /** Plik zapisany w skrócie przez 1.x (null: uszkodzony, obca klasa albo nie format 1.x). */
    @JvmStatic
    fun readLegacy(bytes: ByteArray): FSFile? = Legacy.read(bytes)

    /**
     * Odczyt pliku zapisanego w skrócie przez 1.x: klasy systemu plików miały tam pakiet z poprzedniej nazwy
     * aplikacji; pola i serialVersionUID są te same, więc wystarczy podmienić pakiet. Inne klasy odrzucane.
     */
    private object Legacy {
        private const val OLD = "com.aor.droidedit.fs."
        private const val NEW = "com.code.ide.fs."
        private val BASIC = setOf("java.io.File", "java.lang.String", "java.lang.Number", "java.lang.Integer",
            "java.lang.Long", "java.lang.Boolean", "java.util.ArrayList", "java.util.HashMap", "java.util.Date")

        fun read(bytes: ByteArray): FSFile? = try {
            object : ObjectInputStream(ByteArrayInputStream(bytes)) {
                override fun resolveClass(desc: ObjectStreamClass): Class<*> {
                    val n = desc.name
                    return when {
                        n.startsWith(OLD) -> Class.forName(NEW + n.removePrefix(OLD))
                        n.startsWith("com.code.ide.storage.") || n in BASIC || n.trimStart('[').length == 1 -> super.resolveClass(desc)
                        else -> throw InvalidClassException(n, "niedozwolona klasa")
                    }
                }
            }.use { it.readObject() as? FSFile }
        } catch (e: Exception) {
            null
        }
    }
}
