package com.code.ide.editor

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.code.ide.CodeActivity
import com.code.ide.util.B64
import com.code.ide.fs.implementation.FSFile
import com.code.ide.fs.implementation.FsJson
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Skróty plików na ekranie głównym: intencja „shortcut” do [CodeActivity] z plikiem w JSON (FsJson, extra „fileJson”).
 * AUD2-4: JSON podpisany HMAC-SHA256 kluczem z ustawień aplikacji (extra „sig”) – obca aplikacja nie podrobi skrótu
 * do pliku w pamięci aplikacji.
 */
object HomeShortcuts {
    const val ACTION = "shortcut"
    private const val EXTRA = "fileJson"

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

    /** AUD3-12: jeden klucz także przy równoległym pierwszym użyciu; zapis synchroniczny. */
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
}
