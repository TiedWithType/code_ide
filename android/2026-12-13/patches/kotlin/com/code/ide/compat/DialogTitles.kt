package com.code.ide.compat

import android.app.AlertDialog
import android.view.LayoutInflater

/** Tytuł okna „Zamknij plik” (wołane ze smali). */
object CloseFileDialogUi {
    @JvmStatic
    fun setTitle(builder: AlertDialog.Builder): AlertDialog.Builder =
        AppUi.title(builder, AppUi.text(builder.context, "file_management_close_file"))
}

/** Tytuł okna wyboru systemu plików (własny układ z ikoną). */
object FileSystemDialogUi {
    @JvmStatic
    fun setTitle(builder: AlertDialog.Builder): AlertDialog.Builder = builder.setCustomTitle(
        LayoutInflater.from(builder.context)
            .inflate(AppUi.id(builder.context, "file_system_dialog_title", "layout"), null)
    )
}
