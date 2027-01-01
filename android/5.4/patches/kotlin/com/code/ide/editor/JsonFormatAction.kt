package com.code.ide.editor

import android.app.AlertDialog
import com.code.ide.CodeActivity
import com.code.ide.ui.AppUi
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Notice
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean

/** Formatuje JSON w tle; wynik stosuje tylko wtedy, gdy operacja nie została anulowana. */
object JsonFormatAction {
    fun show(a: CodeActivity) {
        if (a.isFinishing) return
        val editor = a.textEditor
        if (!editor.writable) {
            Notice.show(a, AppUi.text(a, "format_json_read_only"))
            return
        }
        // audyt 2.3.0: długość przed kopią (UTF-8 ≥ 1 B/znak) – za duży plik bez toString()
        val source = if (editor.text.length > EditorKeyFeatures.MAX_JSON_BYTES) null else editor.text.toString()
        if (source == null || source.toByteArray(StandardCharsets.UTF_8).size > EditorKeyFeatures.MAX_JSON_BYTES) {
            Notice.show(a, AppUi.text(a, "format_json_too_large"))
            return
        }

        val cancelled = AtomicBoolean(false)
        val unit = a.tabCharacter
        lateinit var dialog: AlertDialog   // wynik przychodzi na ten sam wątek po pokazaniu okna
        val worker = Thread({
            val formatted = try { EditorKeyFeatures.formatJson(source, unit) } catch (_: Exception) { null }
            if (cancelled.get() || Thread.currentThread().isInterrupted) return@Thread
            a.runOnUiThread {
                if (cancelled.get() || a.isFinishing) return@runOnUiThread
                if (editor.text.toString() != source) {
                    dialog.dismiss()
                    return@runOnUiThread
                }
                dialog.dismiss()
                if (formatted == null) {
                    Notice.show(a, AppUi.text(a, "format_json_invalid"))
                } else if (formatted != source) {
                    val start = editor.selectionStart.coerceAtLeast(0)
                    val end = editor.selectionEnd.coerceAtLeast(0)
                    editor.text.replace(0, editor.length(), formatted)
                    editor.setSelection(start.coerceAtMost(formatted.length), end.coerceAtMost(formatted.length))
                }
            }
        }, "CodeIDE-JsonFormat").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
        }
        dialog = Dialogs.show(AlertDialog.Builder(a)
            .setTitle(AppUi.text(a, "format_json_title"))
            .setView(Dialogs.working(a, AppUi.text(a, "format_json_working")))
            .setNegativeButton(AppUi.text(a, "generic_cancel")) { d, _ -> d.cancel() }
            .setOnCancelListener { cancelled.set(true); worker.interrupt() })
        dialog.setCanceledOnTouchOutside(false)
        worker.start()
    }
}
