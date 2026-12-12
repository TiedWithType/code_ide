package com.aor.droidedit

import android.app.ActionBar
import android.content.ClipboardManager
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
import com.aor.droidedit.document.Document
import com.code.ide.compat.AppUi

/**
 * Pasek edytora (M5d): przyciski w widoku paska akcji rozłożone na całą szerokość (menu paska z
 * showAsAction="always" nie mieściło się na telefonie – ⋮ wypadał poza ekran). „Edytuj” otwiera listę
 * zaznacz/wytnij/kopiuj/wklej/kolor/wcięcia; reszta zostaje w menu ⋮. Akcje przez [EditorActions].
 */
object EditorToolbar {
    private const val TAG = "code.ide.toolbar"
    /** id akcji → ikona, podpis (napis zasobu). */
    private val BUTTONS = listOf(
        Triple("action_new", "new_file", "action_bar_new"),
        Triple("action_open", "open", "action_bar_open"),
        Triple("action_save", "save", "action_bar_save"),
        Triple("action_close", "close", "action_bar_close"),
        Triple("action_undo", "undo", "action_bar_undo"),
        Triple("action_redo", "redo", "action_bar_redo"),
        Triple(EDIT, "ic_bar_edit", "action_bar_text_actions"),
    )
    private const val EDIT = "edit"
    /** Lista „Edytuj”: id akcji → napis. */
    val EDIT_ITEMS = listOf(
        "action_select_all" to "action_bar_select_all",
        "action_cut" to "action_bar_cut",
        "action_copy" to "action_bar_copy",
        "action_paste" to "action_bar_paste",
        "action_insert_color" to "action_bar_insert_color",
        "action_indent" to "action_bar_indent",
        "action_unindent" to "action_bar_unindent",
    )

    private fun text(a: Context, name: String) = AppUi.id(a, name, "string").let { if (it == 0) name else a.getString(it) }

    /** Wołane z EditorMenu.prepare: zakłada pasek przy pierwszym razie, potem tylko stan przycisków. */
    @JvmStatic
    fun update(a: DroidEditActivity) {
        val bar = a.actionBar ?: return
        val row = (bar.customView as? LinearLayout)?.takeIf { it.tag == TAG } ?: build(a).also {
            bar.setCustomView(it, ActionBar.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            bar.setDisplayShowCustomEnabled(true)
        }
        val d = a.compatDocument() as? Document ?: return
        state(row, "action_save", d.changed())
        state(row, "action_undo", d.canUndo())
        state(row, "action_redo", d.canRedo())
    }

    private fun state(row: View, id: String, on: Boolean) {
        val b = row.findViewWithTag<ImageButton>(id) ?: return
        b.isEnabled = on
        b.imageAlpha = if (on) 255 else 96
    }

    private fun build(a: DroidEditActivity): LinearLayout {
        val bg = a.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackgroundBorderless))
        val row = LinearLayout(a).apply { tag = TAG; orientation = LinearLayout.HORIZONTAL }
        for ((id, icon, label) in BUTTONS) {
            val b = ImageButton(a).apply {
                tag = id
                setImageResource(AppUi.id(a, icon, "drawable"))
                background = bg.getDrawable(0)
                contentDescription = text(a, label)
                tooltipText = contentDescription
                setOnClickListener { v -> if (id == EDIT) edit(a, v) else EditorActions.run(a, id) }
            }
            row.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        bg.recycle()
        return row
    }

    /** Lista „Edytuj” pod przyciskiem; wytnij/kopiuj tylko z zaznaczeniem, wklej tylko z tekstem w schowku. */
    private fun edit(a: DroidEditActivity, anchor: View) {
        val selection = a.textEditor.selectionStart != a.textEditor.selectionEnd
        val clip = (a.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
        val paste = clip != null && clip.itemCount > 0 && !clip.getItemAt(0).coerceToText(a).isNullOrEmpty()
        val popup = PopupMenu(a, anchor)
        EDIT_ITEMS.forEachIndexed { i, (id, label) ->
            popup.menu.add(0, i, i, text(a, label)).isEnabled = when (id) {
                "action_cut", "action_copy" -> selection
                "action_paste" -> paste
                else -> true
            }
        }
        popup.setOnMenuItemClickListener { EditorActions.run(a, EDIT_ITEMS[it.itemId].first) }
        popup.show()
    }
}
