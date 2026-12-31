package com.code.ide.editor

import android.app.AlertDialog
import android.content.DialogInterface
import com.code.ide.document.Document
import com.code.ide.ui.AppUi
import com.code.ide.ui.Dialogs

/**
 * Okno „Zapisać zmiany?” przy zamykaniu pliku: tytuł bez ikony,
 * nazwa pliku w treści, „Nie zapisuj” (przycisk neutralny) na liście pod strzałką, w kolorze błędu.
 */
object CloseFileDialogUi {
    @JvmStatic
    fun setTitle(builder: AlertDialog.Builder): AlertDialog.Builder = Dialogs.destructive(
        Dialogs.title(builder, AppUi.text(builder.context, "file_management_close_file")),
        DialogInterface.BUTTON_NEUTRAL)

    @JvmStatic
    fun setMessage(builder: AlertDialog.Builder, document: Document?): AlertDialog.Builder {
        val name = try { document?.getName() } catch (e: RuntimeException) { null }
        val context = builder.context
        return builder.setMessage(
            if (name.isNullOrBlank()) AppUi.text(context, "file_management_close_file_warning")
            else AppUi.text(context, "file_management_close_file_named", name))
    }
}
