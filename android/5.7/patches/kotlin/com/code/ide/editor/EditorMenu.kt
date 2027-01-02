package com.code.ide.editor

import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.code.ide.CodeActivity
import com.code.ide.document.Document
import com.code.ide.preview.ContentPreview
import com.code.ide.tools.Terminal
import com.code.ide.ui.AppUi
import com.code.ide.ui.BottomSheet
import com.code.ide.ui.Icons
import com.code.ide.ui.Ui

/**
 * „Więcej” (przycisk ⋯ nagłówka i klawisz Menu; M5n): dolny arkusz w stylu Material 3 zamiast listy menu opcji.
 * Pozycje, których nie ma w nagłówku [EditorToolbar] – akcje na pliku i projekcie oraz wyjście,
 * przez [EditorActions]; przełączniki i aktualizacje są w Ustawieniach.
 */
object EditorMenu {

    /** Podgląd: Markdown, SVG, JSON i CSV zawsze (ekran w aplikacji), HTML po zapisaniu (przeglądarka czyta plik). */
    fun canPreview(a: CodeActivity, d: Document): Boolean = when (ContentPreview.kind(d, a)) {
        null -> false
        ContentPreview.Kind.HTML -> d.getPath() != null && !d.changed()
        else -> true
    }

    /** Udostępnienie: zapisany plik lokalny. */
    fun canShare(d: Document?): Boolean = d != null && !d.changed() && d.isLocal() && d.getPath() != null

    fun show(a: CodeActivity) {
        if (a.isFinishing) return
        fun px(v: Int) = Ui.dp(a, v)
        val primary = Ui.color(a, "text_primary")
        val dialog = BottomSheet(a)
        val sheet = dialog.content
        val secondary = dialog.secondary

        fun row(icon: String, label: String, enabled: Boolean = true, value: String? = null, note: String? = null, click: () -> Unit): LinearLayout {
            val line = LinearLayout(a).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = px(56)
                setPadding(px(24), 0, px(24), 0)
                val ta = a.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
                background = ta.getDrawable(0); ta.recycle()
                isEnabled = enabled
                alpha = if (enabled) 1f else 0.4f
                setOnClickListener { if (isEnabled) click() }
            }
            line.addView(ImageView(a).apply {
                setImageDrawable(Icons.get(a, icon))
                imageTintList = AppUi.tint(a)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(px(24), px(24)).apply { marginEnd = px(16) })
            line.addView(LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(a).apply { text = AppUi.text(a, label); textSize = 16f; setTextColor(primary) })
                if (note != null) addView(Ui.text(a, note, 13f, false, secondary).apply { setSingleLine(); ellipsize = TextUtils.TruncateAt.MIDDLE })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (value != null) line.addView(Ui.text(a, value, 14f, false, secondary))
            sheet.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return line
        }
        fun action(id: String) { dialog.dismiss(); EditorActions.run(a, id) }
        fun divider() = sheet.addView(View(a).apply { setBackgroundColor((secondary and 0x00FFFFFF) or 0x33000000) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(1)).apply { setMargins(px(24), px(8), px(24), px(8)) })

        fun project() {
            row("search", "search_title") { action("action_find_folder") }
            row("file", "quick_open_title") { action("action_quick_open") }
        }
        fun exit() {
            divider()
            row("exit", "action_bar_exit") { action("action_exit") }
            dialog.show()
        }

        if (a.terminal.shown) {
            row("launch", "run_open", a.terminal.url != null) { dialog.dismiss(); a.terminal.browse() }
            row("copy", "run_copy", a.terminal.text.isNotEmpty()) { dialog.dismiss(); a.terminal.copy() }
            project()
            return exit()
        }
        val d = a.compatDocument()
        row("save_as", "action_bar_save_as", d != null) { action("action_save_as") }
        row("compare", "compare_title", DiskCompare.suits(d)) { action("action_compare") }
        row("share", "external_send_file", canShare(d)) { action("action_share") }
        row("shortcut", "action_bar_create_shortcut", d?.getPath() != null) { action("action_create_shortcut") }
        row("lines", "action_bar_goto_line") { action("action_goto") }
        if (a.textEditor.folds.on) row("fold", if (a.textEditor.folds.empty()) "fold_all" else "unfold_all") { action("action_fold") }
        row("play", "run_title", RunAction.suits(a, d)) { action("action_run") }
        row("terminal", "terminal_open", note = AppUi.text(a, "terminal_folder", if (a.terminal.open) a.terminal.name else Terminal.name(RunAction.folder(a)))) { action("action_terminal") }
        project()
        row("outline", "symbols_title") { action("action_symbols") }   // NAV1
        if (CodeNav.suits(a, d)) {
            row("info", "nav_info") { action("action_info") }
            row("search", "nav_uses") { action("action_uses") }
            row("open", "nav_definition") { action("action_definition") }
            row("edit", "nav_rename") { action("action_rename") }
        }
        exit()
    }
}
