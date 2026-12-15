package com.code.ide.settings

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import com.code.ide.editor.SoftEditText
import com.code.ide.ui.Ui
import com.code.ide.settings.Shortcut
import com.code.ide.ui.AppUi

/**
 * Okno edycji skrótu (Ustawienia → Skróty): klawiatura fizyczna albo dotyk – Ctrl / Shift / Alt przełączają się
 * dotknięciem, pole klawisza otwiera listę klawiszy. Od 2.1.0 całe okno tutaj (bez układu `shortcut.xml`).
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

    /** Skrót do wyświetlenia (Ustawienia, okno): „Ctrl+Shift+S” albo przetłumaczone „Brak”. */
    @JvmStatic
    fun label(ctx: Context, s: Shortcut?): String =
        if (s == null || s.keyCode < 0) AppUi.text(ctx, "shortcut_none") else s.toString()

    /**
     * Okno skrótu (Ustawienia → Skróty), budowane w kodzie jak pozostałe okna (FileSystemChooser, M3 przez AppUi.show):
     * tytuł = akcja, opis, podgląd kombinacji, kafelki Ctrl / Alt / Shift (przełączane dotykiem) i klawisz (lista),
     * pod nimi „Usuń skrót” i „Przywróć domyślny”; Anuluj / OK. Klawiatura fizyczna: niewidoczne pole z fokusem;
     * [rawKeys] = klawiatura ekranowa jako źródło klawiszy; przycisk Głośniej działa jak Ctrl.
     * [store]: nowy skrót, null = domyślny.
     */
    @JvmStatic
    fun show(activity: Activity, title: String, initial: Shortcut, rawKeys: Boolean, store: (Shortcut?) -> Unit) {
        val ctx: Context = activity
        var combo = Combo(initial.isCtrlPressed, initial.isShiftPressed, initial.isAltPressed, initial.keyCode)
        fun shortcut() = Shortcut(combo.ctrl, combo.shift, combo.alt, combo.key)
        val accent = color(ctx, "accent_primary"); val primary = color(ctx, "text_primary")
        val secondary = color(ctx, "text_secondary"); val background = color(ctx, "app_background")

        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(ctx, 24), dp(ctx, 4), dp(ctx, 24), 0) }
        val preview = TextView(ctx).apply { textSize = 26f; setTextColor(accent); setPadding(0, dp(ctx, 4), 0, dp(ctx, 12)) }
        body.addView(preview)
        val chips = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        body.addView(chips)
        fun chip(text: String, click: () -> Unit) = TextView(ctx).apply {
            this.text = text; textSize = 15f; gravity = Gravity.CENTER; minHeight = dp(ctx, 40)
            setPadding(dp(ctx, 12), 0, dp(ctx, 12), 0); maxLines = 1
            setOnClickListener { click() }
        }.also { chips.addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(ctx, 8) }) }
        fun paint(v: TextView, on: Boolean) {
            v.background = GradientDrawable().apply {
                cornerRadius = dp(ctx, 8).toFloat()
                if (on) setColor(accent) else setStroke(dp(ctx, 1), secondary)
            }
            v.setTextColor(if (on) background else primary)
        }
        lateinit var refresh: () -> Unit
        val ctrl = chip("Ctrl") { combo = change(combo, 'c'); refresh() }
        val alt = chip("Alt") { combo = change(combo, 'a'); refresh() }
        val shift = chip("Shift") { combo = change(combo, 's'); refresh() }
        val key = chip("") { pick(ctx) { code -> combo = change(combo, 'k', code); refresh() } }
        (key.layoutParams as LinearLayout.LayoutParams).apply { weight = 1.4f; marginEnd = 0 }
        refresh = {
            preview.text = label(ctx, shortcut())
            paint(ctrl, combo.ctrl); paint(alt, combo.alt); paint(shift, combo.shift)
            key.text = shortcut().displayLabel.ifEmpty { AppUi.text(ctx, "shortcut_pick_key") }
            key.background = GradientDrawable().apply { cornerRadius = dp(ctx, 8).toFloat(); setStroke(dp(ctx, 1), accent) }
            key.setTextColor(if (combo.key >= 0) primary else secondary)
        }

        var dialog: AlertDialog? = null
        val actions = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(ctx, 12), 0, 0) }
        fun action(textKey: String, value: () -> Shortcut?) = TextView(ctx).apply {
            text = AppUi.text(ctx, textKey); textSize = 14f; setTextColor(accent); minHeight = dp(ctx, 40)
            gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, dp(ctx, 24), 0)
            setOnClickListener { store(value()); dialog?.dismiss() }
        }.also { actions.addView(it) }
        action("shortcut_remove") { Shortcut(false, false, false, -1) }
        action("shortcut_default") { null }
        body.addView(actions)

        // klawiatura fizyczna (i ekranowa przy rawKeys): pole bez wysokości z fokusem
        val sink = SoftEditText(ctx).apply { isFocusableInTouchMode = true; if (!rawKeys) inputType = InputType.TYPE_NULL }
        body.addView(sink, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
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
                    if (event.action == KeyEvent.ACTION_UP) {
                        combo = Combo(ctrlDown(), event.isShiftPressed, event.isAltPressed, event.keyCode); refresh()
                    }
                    true
                }
            }
        }
        refresh()
        dialog = AppUi.show(AlertDialog.Builder(ctx)
            .setTitle(title)
            .setMessage(AppUi.text(ctx, "shortcut_message"))
            .setView(body)
            .setPositiveButton(android.R.string.ok) { _, _ -> store(shortcut()) }
            .setNegativeButton(android.R.string.cancel, null))
        sink.requestFocus()
        if (rawKeys) sink.postDelayed({
            (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(sink, InputMethodManager.SHOW_FORCED)
        }, 200)
    }

    private val MODIFIERS = setOf(KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT, KeyEvent.KEYCODE_SHIFT_LEFT,
        KeyEvent.KEYCODE_SHIFT_RIGHT, KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT)

    private fun dp(c: Context, v: Int) = Ui.dp(c, v)
    private fun color(c: Context, name: String) = Ui.appColor(c, name, android.graphics.Color.GRAY)

    private fun pick(ctx: Context, done: (Int) -> Unit) {
        val keys = KEYS
        AppUi.show(AlertDialog.Builder(ctx)
            .setTitle(AppUi.text(ctx, "shortcut_pick_key"))
            .setItems(keys.map { it.second }.toTypedArray()) { _, i -> done(keys[i].first) }
            .setNegativeButton(android.R.string.cancel, null))
    }
}
