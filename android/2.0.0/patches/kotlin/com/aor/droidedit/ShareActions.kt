@file:JvmName("ShareActions")

package com.aor.droidedit

import android.app.AlertDialog
import android.widget.Toast
import com.aor.droidedit.document.Document
import com.aor.droidedit.lib.R
import com.code.ide.compat.AppUi

/**
 * Akcja „Udostępnij” (2026.12.11): bez poleceń zewnętrznych.
 * Plik HTML zapisany lokalnie → wybór „Udostępnij plik” / „Podgląd w przeglądarce”,
 * każdy inny zapisany plik → od razu udostępnianie.
 */
fun show(activity: DroidEditActivity, doc: Document?) {
    if (doc == null) return
    if (doc.changed()) {
        Toast.makeText(activity.applicationContext, activity.getText(R.string.external_save_file_first), Toast.LENGTH_SHORT).show()
        return
    }
    if (doc.getPath() == null) return
    val ext = doc.getExtension()
    if (!doc.isLocal() || (ext != "html" && ext != "htm")) {
        DroidEditActivity.`access$52`(activity) // shareDocument()
        return
    }
    val items = arrayOf<CharSequence>(
        activity.getString(R.string.external_send_file),
        activity.getString(R.string.external_preview_broser),
    )
    val builder = AlertDialog.Builder(activity)
        .setIcon(android.R.drawable.ic_dialog_info)
        .setTitle(activity.getString(R.string.external_choose_action))
        .setItems(items) { _, which ->
            when (which) {
                0 -> DroidEditActivity.`access$52`(activity) // shareDocument()
                1 -> DroidEditActivity.`access$53`(activity) // openInBrowser()
            }
        }
    AppUi.show(builder)
}
