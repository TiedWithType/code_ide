package com.code.ide.storage

import com.code.ide.ui.Screen
import android.app.Activity
import android.content.Intent
import android.net.Uri

/**
 * IMPORT1: jedno miejsce na wybór pliku (SAF) i miejsca eksportu. Aktywność bez widoków; pochodne
 * (PluginsActivity, PluginExportActivity) wołają [pickFile] / [createFile] i dostają wynik w [onPicked] /
 * [onCreated]; logika formatów zostaje w klasach domenowych.
 */
abstract class FileTransferActivity : Screen() {

    /** Wybrano plik do importu (żądanie z [pickFile]). */
    protected open fun onPicked(request: Int, uri: Uri) {}

    /** Wybrano miejsce eksportu (żądanie z [createFile]). */
    protected open fun onCreated(request: Int, uri: Uri) {}

    /** Selektor zamknięty bez wyniku (anulowanie albo błąd) – miejsce na wyczyszczenie stanu oczekującego żądania. */
    protected open fun onTransferCancelled(request: Int) {}

    protected fun pickFile(request: Int, mimeTypes: Array<String>? = null): Boolean = start(request,
        Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").also {
            if (mimeTypes != null) it.putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
        })

    protected fun createFile(request: Int, title: String, mime: String = "application/json"): Boolean = start(request or CREATE,
        Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE, title))

    private fun start(request: Int, intent: Intent): Boolean = try {
        @Suppress("DEPRECATION") startActivityForResult(intent, request)
        true
    } catch (e: Exception) { false }   // brak selektora dokumentów

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        val create = requestCode and CREATE != 0   // rodzaj żądania w kodzie (bez stanu: przetrwa odtworzenie aktywności)
        val request = requestCode and CREATE.inv()
        if (resultCode != RESULT_OK || uri == null) { onTransferCancelled(request); return }
        if (create) onCreated(request, uri) else onPicked(request, uri)
    }

    companion object {
        /** Bit kodu żądania oznaczający eksport (CREATE_DOCUMENT); kody pochodnych muszą być mniejsze niż 0x8000. */
        const val CREATE = 0x8000
    }
}
