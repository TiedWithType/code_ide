package com.code.ide.editor

import com.code.ide.util.AppLog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import com.code.ide.CodeActivity
import com.code.ide.util.B64
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FsJson
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import java.io.ByteArrayInputStream
import java.io.InvalidClassException
import java.io.ObjectInputStream
import java.io.ObjectStreamClass

/**
 * Skróty plików na ekranie głównym: intencja „shortcut” do [CodeActivity] z plikiem w JSON (FsJson, extra „fileJson”).
 * Skróty z wersji 1.x (inna aktywność, plik jako serializacja Javy) są przepisywane przy uruchomieniu ([migrate]).
 * AUD2-4: JSON podpisany HMAC-SHA256 kluczem z ustawień aplikacji (extra „sig”) – obca aplikacja nie podrobi skrótu
 * do pliku w pamięci aplikacji; przypięte skróty bez podpisu (2.0.0) są podpisywane w [migrate].
 */
object HomeShortcuts {
    const val ACTION = "shortcut"
    private const val EXTRA = "fileJson"
    private const val OLD_EXTRA = "file"
    private const val TAG = "CodeIDE"

    @JvmStatic
    fun intent(context: Context, file: FSFile): Intent = signed(context, FsJson.encode(file).toString())

    private fun signed(context: Context, json: String): Intent = Intent(ACTION)
        .setComponent(ComponentName(context, CodeActivity::class.java))
        .putExtra(EXTRA, json)
        .putExtra(SIG, sign(context, json))

    /** Plik ze skrótu; null dla uszkodzonego, nieznanego albo bez poprawnego podpisu. */
    @JvmStatic
    fun file(context: Context, intent: Intent): FSFile? = try {
        val json = intent.getStringExtra(EXTRA)
        if (json == null || !valid(context, json, intent.getStringExtra(SIG))) null
        else FsJson.decode(JSONObject(json), FsJson.resolver(context)) as? FSFile
    } catch (e: Exception) {
        null
    }

    private const val SIG = "sig"
    private const val KEY_PREF = "shortcutKey"

    @Volatile private var cachedKey: ByteArray? = null

    /** AUD3-12: jeden klucz także przy równoległym pierwszym użyciu (migrate + nowy skrót); zapis synchroniczny. */
    @Synchronized
    private fun key(context: Context): ByteArray {
        cachedKey?.let { return it }
        val prefs = context.getSharedPreferences("shortcuts", 0)
        val k = prefs.getString(KEY_PREF, null)?.let { B64.decode(it) } ?: ByteArray(32).also {
            SecureRandom().nextBytes(it)
            if (!prefs.edit().putString(KEY_PREF, B64.encodeBytes(it)).commit()) return it   // bez cache: następna próba zapisze
        }
        cachedKey = k
        return k
    }

    internal fun sign(context: Context, json: String): String = sign(key(context), json)

    internal fun sign(key: ByteArray, json: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return B64.encodeBytes(mac.doFinal(json.toByteArray(Charsets.UTF_8)))
    }

    private fun valid(context: Context, json: String, sig: String?): Boolean =
        sig != null && MessageDigest.isEqual(sig.toByteArray(), sign(context, json).toByteArray())

    /** Przypięte skróty z 1.x → nowa aktywność i JSON (raz; skróty już przepisane są pomijane). */
    @JvmStatic
    fun migrate(context: Context) {
        try {
            val sm = context.getSystemService(ShortcutManager::class.java) ?: return
            val target = ComponentName(context, CodeActivity::class.java)
            val updated = sm.pinnedShortcuts.mapNotNull { s ->
                val old = s.intent ?: return@mapNotNull null
                old.getStringExtra(EXTRA)?.let { json ->   // 2.0.0: JSON bez podpisu → podpisany (AUD2-4)
                    if (valid(context, json, old.getStringExtra(SIG))) return@mapNotNull null
                    return@mapNotNull ShortcutInfo.Builder(context, s.id).setIntent(signed(context, json)).build()
                }
                val data = old.getStringExtra(OLD_EXTRA) ?: return@mapNotNull null
                val file = readLegacy(B64.decode(data)) ?: return@mapNotNull null
                file.isDownloaded = false
                ShortcutInfo.Builder(context, s.id).setIntent(intent(context, file).setComponent(target)).build()
            }
            if (updated.isEmpty()) return
            sm.updateShortcuts(updated)
            try { sm.enableShortcuts(updated.map { it.id }) } catch (_: Exception) {}
        } catch (e: Exception) {
            AppLog.e(TAG, "skróty 1.x", e)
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
