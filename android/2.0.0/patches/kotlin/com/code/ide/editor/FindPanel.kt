package com.code.ide.editor

import com.code.ide.CodeActivity

import android.preference.PreferenceManager
import android.view.KeyEvent
import android.view.View
import android.widget.SlidingDrawer
import com.code.ide.editor.MessageBarController
import com.code.ide.compat.AppUi
import com.code.ide.compat.BackHook
import com.code.ide.compat.MenuTransitions

/**
 * Panel szukania/zamiany w prawej szufladzie (M5k, dawniej openFindDialog i słuchacze CodeActivity$3/$4,
 * $22–$27, $57). Logika szukania jest w [SearchReplace]; tu tylko panel: otwieranie/zamykanie, przyciski, Enter
 * w polu szukania, wstecz (BackHook – od M7 klawisz Wstecz nie trafia do pól, Android 13+).
 */
object FindPanel {
    private const val TIP_READ = "find_tip_read"

    private fun drawer(a: CodeActivity): SlidingDrawer = a.documentListDrawer

    /** Słuchacze panelu (wołane w onCreate po znalezieniu widoków). */
    @JvmStatic
    fun attach(a: CodeActivity) {
        val back = BackHook(a) { drawer(a).close() }
        drawer(a).setOnDrawerOpenListener {
            EditorLayout.opened(a)
            back.set(true)
        }
        drawer(a).setOnDrawerCloseListener {
            EditorLayout.closed(a)
            back.set(false)
        }
        a.toggleIgnoreCase.setOnCheckedChangeListener { _, _ -> SearchReplace.updateReplaceState(a) }
        a.findButton.setOnClickListener { SearchReplace.findAgain(a) }
        a.replaceButton.setOnClickListener { SearchReplace.replace(a) }
        a.replaceAllButton.setOnClickListener { SearchReplace.replaceAll(a) }
        a.findText.setOnKeyListener { _, code, e -> fieldKey(a, code, e, true) }
        a.replaceText.setOnKeyListener { _, code, e -> fieldKey(a, code, e, false) }
    }

    /** Enter w polu szukania → szukaj dalej; Wstecz (klawiatura sprzętowa, Android < 13) → zamknij panel. */
    private fun fieldKey(a: CodeActivity, code: Int, e: KeyEvent, find: Boolean): Boolean {
        val up = e.action == KeyEvent.ACTION_UP
        when {
            find && up && code == KeyEvent.KEYCODE_ENTER -> SearchReplace.findAgain(a)
            up && code == KeyEvent.KEYCODE_BACK -> drawer(a).close()
            else -> {
                SearchReplace.updateReplaceState(a)
                return false
            }
        }
        return true
    }

    /** ⋮ → Szukaj: otwiera panel (z zaznaczonym jednolinijkowym tekstem w polu szukania) albo go zamyka. */
    @JvmStatic
    fun toggle(a: CodeActivity) {
        val d = drawer(a)
        if (a.docFindAnim.displayedChild == 0) {
            a.wasOpenedDrawer = d.isOpened && d.visibility == View.VISIBLE
            MenuTransitions.show(a.docFindAnim, 1)
            if (!a.wasOpenedDrawer) d.animateOpen()
            d.visibility = View.VISIBLE
            tip(a)
            val e = a.textEditor
            val lo = minOf(e.selectionStart, e.selectionEnd)
            val hi = maxOf(e.selectionStart, e.selectionEnd)
            if (lo < hi) {
                val selected = e.text.subSequence(lo, hi).toString()
                if (!selected.contains('\n')) a.findText.setText(selected)
            }
            a.findText.requestFocus()
        } else {
            if (!a.wasOpenedDrawer) d.close()
            d.visibility = View.GONE
            MenuTransitions.show(a.docFindAnim, 0)
            a.textEditor.requestFocus()
        }
    }

    /** Jednorazowa podpowiedź o panelu (do kliknięcia „przeczytane”). */
    private fun tip(a: CodeActivity) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(a.applicationContext)
        if (prefs.getBoolean(TIP_READ, false)) return
        val bar = a.findViewById<View>(AppUi.id(a, "undobar", "id")) ?: return
        MessageBarController(bar) { prefs.edit().putBoolean(TIP_READ, true).apply() }
            .showUndoBar(false, AppUi.text(a, "find_dialog_tip"))
    }
}
