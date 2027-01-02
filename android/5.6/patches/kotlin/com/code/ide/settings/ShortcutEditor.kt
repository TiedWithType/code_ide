package com.code.ide.settings

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import com.code.ide.editor.SoftEditText
import com.code.ide.ui.AppUi
import com.code.ide.ui.Buttons
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Ui

/**
 * Okno edycji skrótu (Ustawienia → Skróty): klawiatura fizyczna albo dotyk – Ctrl / Shift / Alt przełączają się
 * dotknięciem, pole klawisza otwiera listę klawiszy. Od 2.1.0 całe okno tutaj (bez układu `shortcut.xml`).
 */
object ShortcutEditor {
    data class Combo(val ctrl: Boolean, val shift: Boolean, val alt: Boolean, val key: Int)

    /** Klawisze do wyboru: (kod KeyEvent, etykieta). */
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

    /** Klawisz potrzebny do pisania i poruszania się: skrótem jest tylko z Ctrl. */
    private fun plain(key: Int) = key >= 0 && key !in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12

    /**
     * Zmiana stanu: 'c'/'s'/'a' przełącza modyfikator, 'k' ustawia klawisz [key].
     * Zasady jak w edytorze: Alt działa tylko z Ctrl; zwykły klawisz (nie F1–F12) ma zawsze Ctrl, żeby nie zabrać pisania.
     */
    fun change(c: Combo, what: Char, key: Int = c.key): Combo = when (what) {
        'c' -> (!c.ctrl || plain(c.key)).let { on -> c.copy(ctrl = on, alt = c.alt && on) }
        's' -> c.copy(shift = !c.shift)
        'a' -> (!c.alt).let { on -> c.copy(alt = on, ctrl = c.ctrl || on) }
        'k' -> c.copy(key = key, ctrl = c.ctrl || plain(key))
        else -> c
    }

    /** Skrót do wyświetlenia (Ustawienia, okno): „Ctrl+Shift+S” albo przetłumaczone „Brak”. */
    fun label(ctx: Context, s: Shortcut?): String =
        if (s == null || s.keyCode < 0) AppUi.text(ctx, "shortcut_none") else s.toString()

    /**
     * Okno skrótu (Ustawienia → Skróty), budowane w kodzie jak pozostałe okna (FileSystemChooser, M3 przez Dialogs.show):
     * tytuł = akcja, opis, podgląd kombinacji, połączone Ctrl / Alt / Shift (przełączane dotykiem) i klawisz (lista),
     * OK, a pod strzałką „Usuń skrót”, „Przywróć domyślny” i Anuluj. Klawiatura fizyczna: niewidoczne pole z fokusem;
     * [rawKeys] = klawiatura ekranowa jako źródło klawiszy; przycisk Głośniej działa jak Ctrl.
     * [store]: nowy skrót, null = domyślny.
     */
    fun show(activity: Activity, title: String, initial: Shortcut, rawKeys: Boolean, store: (Shortcut?) -> Unit) {
        val ctx: Context = activity
        var combo = Combo(initial.isCtrlPressed, initial.isShiftPressed, initial.isAltPressed, initial.keyCode)
        fun shortcut() = Shortcut(combo.ctrl, combo.shift, combo.alt, combo.key)
        val accent = Ui.color(ctx, "accent_primary")

        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(ctx, 24), dp(ctx, 4), dp(ctx, 24), 0) }
        val preview = TextView(ctx).apply { textSize = 26f; setTextColor(accent); setPadding(0, dp(ctx, 4), 0, dp(ctx, 12)) }
        body.addView(preview)
        val chips = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        body.addView(chips)
        fun chip(text: String, click: () -> Unit) = TextView(ctx).apply {
            this.text = text; gravity = Gravity.CENTER
            ellipsize = android.text.TextUtils.TruncateAt.END
            setOnClickListener { click() }
        }.also { chips.addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(ctx, 2) }) }
        // jeden przycisk z czterech części: włączone w akcencie, klawisz zawsze na ciemnym tle
        fun paint(v: TextView, on: Boolean) {
            val i = chips.indexOfChild(v)
            Buttons.styleButton(v, if (on) AppUi.BTN_PRIMARY else AppUi.BTN_TONAL, left = i == 0, right = i == chips.childCount - 1)
            v.setPadding(dp(ctx, 6), 0, dp(ctx, 6), 0)   // cztery części obok siebie w wąskim oknie
            v.isSelected = on
        }
        val buttons = ArrayList<TextView>()
        fun refresh() {
            val (ctrl, alt, shift, key) = buttons
            preview.text = label(ctx, shortcut())
            paint(ctrl, combo.ctrl); paint(alt, combo.alt); paint(shift, combo.shift); paint(key, false)
            key.text = shortcut().displayLabel.ifEmpty { AppUi.text(ctx, "shortcut_pick_key") }
        }
        buttons += chip("Ctrl") { combo = change(combo, 'c'); refresh() }
        buttons += chip("Alt") { combo = change(combo, 'a'); refresh() }
        buttons += chip("Shift") { combo = change(combo, 's'); refresh() }
        buttons += chip("") { pick(ctx) { code -> combo = change(combo, 'k', code); refresh() } }.apply {
            (layoutParams as LinearLayout.LayoutParams).apply { weight = 1.4f; marginEnd = 0 }
        }

        // klawiatura fizyczna (i ekranowa przy rawKeys): niewidoczne pole z fokusem; wysokość 1, bo pole bez wymiaru nie dostaje fokusu
        val sink = SoftEditText(ctx).apply { background = null; alpha = 0f; isFocusableInTouchMode = true; if (!rawKeys) inputType = InputType.TYPE_NULL }
        body.addView(sink, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
        var volumeCtrl = false
        sink.setOnKeyListener { _, code, event ->
            fun ctrlDown() = volumeCtrl || event.isCtrlPressed
            when {
                code == KeyEvent.KEYCODE_VOLUME_UP -> {
                    if (event.action == KeyEvent.ACTION_DOWN) volumeCtrl = true
                    if (event.action == KeyEvent.ACTION_UP) volumeCtrl = false
                    true
                }
                event.isAltPressed && !ctrlDown() -> false
                code == KeyEvent.KEYCODE_BACK -> false
                code in MODIFIERS -> true
                else -> {
                    if (event.action == KeyEvent.ACTION_DOWN) {   // przy puszczeniu Ctrl, Shift albo Alt może już nie być
                        combo = change(Combo(ctrlDown(), event.isShiftPressed, event.isAltPressed, event.keyCode), 'k'); refresh()
                    }
                    true
                }
            }
        }
        refresh()
        Dialogs.show(Dialogs.more(AlertDialog.Builder(ctx)
            .setTitle(title)
            .setMessage(AppUi.text(ctx, "shortcut_message"))
            .setView(body)
            .setPositiveButton(AppUi.text(ctx, "generic_ok")) { _, _ -> store(shortcut()) }
            .setNegativeButton(AppUi.text(ctx, "generic_cancel"), null),
            Dialogs.Choice(AppUi.text(ctx, "shortcut_remove"), danger = true) { store(Shortcut(false, false, false, -1)) },
            Dialogs.Choice(AppUi.text(ctx, "shortcut_default")) { store(null) }))
        sink.requestFocus()
        if (rawKeys) sink.postDelayed({
            (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(sink, 0)
        }, 200)
    }

    private val MODIFIERS = setOf(KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT, KeyEvent.KEYCODE_SHIFT_LEFT,
        KeyEvent.KEYCODE_SHIFT_RIGHT, KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT)

    private fun dp(c: Context, v: Int) = Ui.dp(c, v)

    private fun pick(ctx: Context, done: (Int) -> Unit) {
        val keys = KEYS
        Dialogs.pick(ctx, AppUi.text(ctx, "shortcut_pick_key"), keys.map { it.second }, -1) { i -> done(keys[i].first) }
    }
}
