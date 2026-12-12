package com.code.ide.compat

import android.app.AlertDialog
import android.content.Context
import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import com.aor.droidedit.preferences.Shortcut
import com.aor.droidedit.preferences.ShortcutPreference

/**
 * Okno edycji skrótu (ShortcutPreference) obsługiwane dotykiem: Ctrl / Shift / Alt przełączają się dotknięciem,
 * pole klawisza otwiera listę klawiszy. Klawiatura fizyczna działa jak dotąd (nasłuch w smali).
 * Wcześniej skrót dało się ustawić tylko klawiszami – bez klawiatury fizycznej nie było jak.
 */
object ShortcutEditor {
    data class Combo(val ctrl: Boolean, val shift: Boolean, val alt: Boolean, val key: Int)

    /** Klawisze do wyboru: (kod KeyEvent, etykieta). */
    @JvmStatic
    val KEYS: List<Pair<Int, String>> by lazy {
        val out = ArrayList<Pair<Int, String>>()
        for (i in 0 until 26) out.add(KeyEvent.KEYCODE_A + i to ('A' + i).toString())
        for (i in 0 until 10) out.add(KeyEvent.KEYCODE_0 + i to i.toString())
        out += listOf(
            KeyEvent.KEYCODE_DPAD_UP to "↑", KeyEvent.KEYCODE_DPAD_DOWN to "↓",
            KeyEvent.KEYCODE_DPAD_LEFT to "←", KeyEvent.KEYCODE_DPAD_RIGHT to "→",
            KeyEvent.KEYCODE_MOVE_HOME to "Home", KeyEvent.KEYCODE_MOVE_END to "End",
            KeyEvent.KEYCODE_PAGE_UP to "Page Up", KeyEvent.KEYCODE_PAGE_DOWN to "Page Down",
            KeyEvent.KEYCODE_TAB to "Tab", KeyEvent.KEYCODE_ENTER to "Enter", KeyEvent.KEYCODE_SPACE to "Space",
            KeyEvent.KEYCODE_DEL to "Backspace", KeyEvent.KEYCODE_FORWARD_DEL to "Delete",
            KeyEvent.KEYCODE_INSERT to "Insert", KeyEvent.KEYCODE_ESCAPE to "Esc",
            KeyEvent.KEYCODE_SLASH to "/", KeyEvent.KEYCODE_BACKSLASH to "\\", KeyEvent.KEYCODE_COMMA to ",",
            KeyEvent.KEYCODE_PERIOD to ".", KeyEvent.KEYCODE_SEMICOLON to ";", KeyEvent.KEYCODE_APOSTROPHE to "'",
            KeyEvent.KEYCODE_GRAVE to "`", KeyEvent.KEYCODE_MINUS to "-", KeyEvent.KEYCODE_EQUALS to "=",
            KeyEvent.KEYCODE_LEFT_BRACKET to "[", KeyEvent.KEYCODE_RIGHT_BRACKET to "]")
        for (i in 0 until 12) out.add(KeyEvent.KEYCODE_F1 + i to "F${i + 1}")
        out
    }

    private fun function(key: Int) = key in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12

    /**
     * Zmiana stanu: 'c'/'s'/'a' przełącza modyfikator, 'k' ustawia klawisz [key].
     * Zasady jak w edytorze: Alt działa tylko z Ctrl; zwykły klawisz (nie F1–F12) dostaje Ctrl, żeby nie zabrać pisania.
     */
    @JvmStatic
    fun change(c: Combo, what: Char, key: Int = c.key): Combo = when (what) {
        'c' -> (!c.ctrl).let { on -> c.copy(ctrl = on, alt = c.alt && on) }
        's' -> c.copy(shift = !c.shift)
        'a' -> (!c.alt).let { on -> c.copy(alt = on, ctrl = c.ctrl || on) }
        'k' -> c.copy(key = key, ctrl = c.ctrl || (key >= 0 && !function(key)))
        else -> c
    }

    /** Wołane ze smali na końcu ShortcutPreference.onCreateDialogView. */
    @JvmStatic
    fun attach(pref: ShortcutPreference, view: View) {
        val ctx = view.context
        fun find(name: String) = AppUi.id(ctx, name, "id").let { if (it == 0) null else view.findViewById<TextView>(it) }
        fun current(): Combo = pref.shortcut?.let { Combo(it.isCtrlPressed, it.isShiftPressed, it.isAltPressed, it.keyCode) }
            ?: Combo(false, false, false, -1)
        fun set(c: Combo) { pref.shortcut = Shortcut(c.ctrl, c.shift, c.alt, c.key); pref.refresh() }
        val pad = (12 * ctx.resources.displayMetrics.density).toInt()
        fun touch(v: TextView?, click: () -> Unit) {
            if (v == null) return
            val a = ctx.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
            v.background = a.getDrawable(0); a.recycle()
            v.setPadding(pad, pad, pad, pad)
            v.isClickable = true
            v.setOnClickListener { click() }
        }
        touch(find("textCtrl")) { set(change(current(), 'c')) }
        touch(find("textShift")) { set(change(current(), 's')) }
        touch(find("textAlt")) { set(change(current(), 'a')) }
        val key = find("textKey")
        key?.hint = AppUi.text(ctx, "shortcut_pick_key")
        touch(key) { pick(ctx) { code -> set(change(current(), 'k', code)) } }
    }

    private fun pick(ctx: Context, done: (Int) -> Unit) {
        val keys = KEYS
        AppUi.show(AlertDialog.Builder(ctx)
            .setTitle(AppUi.text(ctx, "shortcut_pick_key"))
            .setItems(keys.map { it.second }.toTypedArray()) { _, i -> done(keys[i].first) }
            .setNegativeButton(android.R.string.cancel, null))
    }
}
