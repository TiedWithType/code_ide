package com.aor.droidedit.preferences

import android.view.KeyEvent

/** Skrót klawiszowy; w ustawieniach jako CSV „ctrl,shift,alt,kod” (1/0, kod -1 = brak). */
class Shortcut(val isCtrlPressed: Boolean, val isShiftPressed: Boolean, val isAltPressed: Boolean, val keyCode: Int) {
    constructor(csv: String) : this(csv.split(","))

    private constructor(p: List<String>) : this(p[0] == "1", p[1] == "1", p[2] == "1", p[3].toInt())

    fun toCSV() = "${flag(isCtrlPressed)},${flag(isShiftPressed)},${flag(isAltPressed)},$keyCode"

    /** Nazwa klawisza bez modyfikatorów („Left”, „Tab”, litera…); pusta dla braku skrótu. */
    val displayLabel: String get() = when (keyCode) {
        -1 -> ""
        KeyEvent.KEYCODE_DPAD_LEFT -> "Left"
        KeyEvent.KEYCODE_DPAD_RIGHT -> "Right"
        KeyEvent.KEYCODE_DPAD_DOWN -> "Down"
        KeyEvent.KEYCODE_DPAD_UP -> "Up"
        KeyEvent.KEYCODE_SPACE -> "Space"
        KeyEvent.KEYCODE_ENTER -> "Enter"
        KeyEvent.KEYCODE_TAB -> "Tab"
        KeyEvent.KEYCODE_PAGE_UP -> "PgUp"
        KeyEvent.KEYCODE_PAGE_DOWN -> "PgDn"
        else -> KeyEvent(KeyEvent.ACTION_UP, keyCode).displayLabel.let { c ->
            if (c != 0.toChar()) c.toString() else KeyEvent.keyCodeToString(keyCode).substring(8)
        }
    }

    override fun toString(): String {
        if (keyCode == -1) return "No Shortcut Selected"
        val parts = mutableListOf<String>()
        if (isCtrlPressed) parts += "Ctrl"
        if (isAltPressed) parts += "Alt"
        if (isShiftPressed) parts += "Shift"
        parts += displayLabel
        return parts.joinToString("+")
    }

    private fun flag(b: Boolean) = if (b) "1" else "0"
}
