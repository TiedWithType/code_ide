package com.code.ide.editor

import android.app.AlertDialog
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import com.code.ide.CodeActivity
import com.code.ide.ui.AppUi
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean

/** Formatuje JSON w tle; wynik stosuje tylko wtedy, gdy operacja nie została anulowana. */
object JsonFormatAction {
    @JvmStatic
    fun show(a: CodeActivity) {
        if (a.isFinishing) return
        val editor = a.textEditor
        if (!editor.isEditable()) {
            Toast.makeText(a, AppUi.text(a, "format_json_read_only"), Toast.LENGTH_SHORT).show()
            return
        }
        // audyt 2.3.0: długość przed kopią (UTF-8 ≥ 1 B/znak) – za duży plik bez toString()
        val source = if (editor.text.length > EditorKeyFeatures.MAX_JSON_BYTES) null else editor.text.toString()
        if (source == null || source.toByteArray(StandardCharsets.UTF_8).size > EditorKeyFeatures.MAX_JSON_BYTES) {
            Toast.makeText(a, AppUi.text(a, "format_json_too_large"), Toast.LENGTH_LONG).show()
            return
        }

        val cancelled = AtomicBoolean(false)
        val density = a.resources.displayMetrics.density
        fun px(value: Int) = (value * density).toInt()
        val content = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(24), px(20), px(24), px(20))
            addView(ProgressBar(a), LinearLayout.LayoutParams(px(32), px(32)))
            addView(TextView(a).apply {
                text = AppUi.text(a, "format_json_working")
                textSize = 14f
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = px(16)
            })
        }
        AppUi.applyFont(content)
        val dialog = AlertDialog.Builder(a)
            .setTitle(AppUi.text(a, "format_json_title"))
            .setView(content)
            .setNegativeButton(AppUi.text(a, "format_json_cancel"), null)
            .create()
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(false)

        val unit = a.tabCharacter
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
                    Toast.makeText(a, AppUi.text(a, "format_json_invalid"), Toast.LENGTH_LONG).show()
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
        dialog.setOnCancelListener {
            cancelled.set(true)
            worker.interrupt()
        }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener {
                cancelled.set(true)
                worker.interrupt()
                dialog.dismiss()
            }
        }
        dialog.show()
        worker.start()
    }
}
