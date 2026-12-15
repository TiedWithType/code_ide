package com.code.ide.editor

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.preference.PreferenceManager
import com.code.ide.ui.AppUi
import java.io.File

/**
 * Strażnik danych z wersji 1.x (inne nazwy klas w zapisanym stanie): przy pierwszym uruchomieniu 2.x, gdy aplikacja
 * ma już jakieś dane, pyta o ich wyczyszczenie (karty, ostatnie, foldery, motywy własne, ustawienia, zgody SAF).
 * Pliki użytkownika na urządzeniu i skróty na ekranie głównym zostają. Nowa instalacja: tylko znacznik wersji danych.
 */
object LegacyData {
    private const val KEY = "dataVersion"
    private const val VERSION = 2

    /** true: można uruchamiać edytor; false: pokazano okno (aktywność czeka na decyzję). */
    @Suppress("DEPRECATION")
    @JvmStatic
    fun check(a: Activity): Boolean {
        val prefs = PreferenceManager.getDefaultSharedPreferences(a)
        if (prefs.getInt(KEY, 0) >= VERSION) return true
        if (!hasData(a)) { mark(a); return true }
        AlertDialog.Builder(a)
            .setTitle(AppUi.text(a, "legacy_data_title"))
            .setMessage(AppUi.text(a, "legacy_data_message"))
            .setCancelable(false)
            .setPositiveButton(AppUi.text(a, "legacy_data_clear")) { _, _ ->
                clear(a)
                mark(a)
                a.recreate()   // singleTask: ta sama instancja od nowa (finish + startActivity trafiałby w kończącą się)
            }
            .setNegativeButton(AppUi.text(a, "legacy_data_close")) { _, _ -> a.finish() }
            .show()
        return false
    }

    @Suppress("DEPRECATION")
    private fun mark(c: Context) = PreferenceManager.getDefaultSharedPreferences(c).edit().putInt(KEY, VERSION).commit()

    private fun prefsDir(c: Context) = File(c.applicationInfo.dataDir, "shared_prefs")

    private fun hasData(c: Context): Boolean =
        !c.filesDir.list().isNullOrEmpty() || !prefsDir(c).list().isNullOrEmpty() || c.contentResolver.persistedUriPermissions.isNotEmpty()

    private fun clear(c: Context) {
        for (p in c.contentResolver.persistedUriPermissions) try {
            c.contentResolver.releasePersistableUriPermission(p.uri,
                (if (p.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                    (if (p.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0))
        } catch (_: Exception) {}
        for (dir in listOf(c.filesDir, c.cacheDir, c.noBackupFilesDir)) dir.listFiles()?.forEach { it.deleteRecursively() }
        for (db in c.databaseList()) c.deleteDatabase(db)
        prefsDir(c).list()?.filter { it.endsWith(".xml") }?.forEach { c.deleteSharedPreferences(it.removeSuffix(".xml")) }
    }
}
