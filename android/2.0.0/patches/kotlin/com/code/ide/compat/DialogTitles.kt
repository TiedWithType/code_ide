package com.code.ide.compat

import android.app.AlertDialog
import android.content.DialogInterface
import android.view.LayoutInflater
import com.aor.droidedit.document.Document

/**
 * Okno „Zapisać zmiany?” przy zamykaniu pliku (wołane ze smali): ikona ostrzeżenia nad tytułem,
 * nazwa pliku w treści, „Nie zapisuj” (przycisk neutralny, po lewej) w kolorze błędu.
 */
object CloseFileDialogUi {
    @JvmStatic
    fun setTitle(builder: AlertDialog.Builder): AlertDialog.Builder = AppUi.destructive(
        AppUi.title(builder, AppUi.text(builder.context, "file_management_close_file")),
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

/** Tytuł okna wyboru systemu plików (własny układ z ikoną). */
object FileSystemDialogUi {
    @JvmStatic
    fun setTitle(builder: AlertDialog.Builder): AlertDialog.Builder = builder.setCustomTitle(
        LayoutInflater.from(builder.context)
            .inflate(AppUi.id(builder.context, "file_system_dialog_title", "layout"), null)
    )
}
