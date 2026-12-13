@file:JvmName("ShareActions")

package com.aor.droidedit

import android.content.ClipData
import android.content.Intent
import android.webkit.MimeTypeMap
import android.widget.Toast
import com.aor.droidedit.document.Document
import com.aor.droidedit.lib.R
import com.code.ide.compat.AppUi
import com.code.ide.compat.StorageAccess
import java.io.File
import java.util.Locale

/**
 * „Wyślij plik” (dawne DroidEditActivity.shareDocument): content:// przez FileShare zamiast file:// –
 * file:// w ACTION_SEND kończył się FileUriExposedException (awaria od 1.0.0, target 34).
 * Plik spoza pamięci lokalnej (SAF, pamięć aplikacji) idzie z kopii roboczej.
 */
fun send(activity: DroidEditActivity, doc: Document?) {
    val fsFile = doc?.getFile() ?: return
    val path = if (doc.isLocal()) doc.getPath() else fsFile.localPath
    val file = path?.let { File(it) }?.takeIf { it.isFile }
    if (file == null) {
        Toast.makeText(activity.applicationContext, activity.getText(R.string.external_save_file_first), Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val uri = StorageAccess.shareUri(activity, file)
        val ext = fsFile.getName().substringAfterLast('.', "").lowercase(Locale.ROOT)
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "text/plain"
        val intent = Intent(Intent.ACTION_SEND).setType(type)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData(fsFile.getName(), arrayOf(type), ClipData.Item(uri))
        activity.startActivity(Intent.createChooser(intent, AppUi.text(activity, "external_send_file")))
    } catch (e: Exception) {
        Toast.makeText(activity.applicationContext, e.message ?: e.javaClass.simpleName, Toast.LENGTH_LONG).show()
    }
}
