package com.aor.droidedit.theme

/** Kolor tekstu jednego tokenu składni w motywie. */
class Style(private var foreground: Int) {
    fun getForeground() = foreground
    fun setForeground(c: Int) { foreground = c }
}
