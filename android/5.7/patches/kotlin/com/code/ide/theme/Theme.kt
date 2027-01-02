package com.code.ide.theme

/**
 * Motyw edytora: własne (filesDir/themes/<id>.json, format [ThemeJson]) i z działających rozszerzeń. [ref] – patrz [ThemeRef].
 * [allowEdit] – motyw z rozszerzenia tylko z `"allowEdit": true`, własny zawsze poza `false`; podstawą nowego może być każdy; [extension] – nazwa rozszerzenia (null = własny).
 */
class Theme internal constructor(val ref: String, val name: String, val author: String?, private val source: ThemeJson.Data, val extension: String?) {
    private var background = source.background
    private var fonts: List<String> = source.fonts
    private val styles = source.colors.mapTo(ArrayList()) { Style(it) }

    val allowEdit: Boolean get() = source.allowEdit ?: isOwn
    /** 0 = powstał z motywu domyślnego („Przywróć kolory”), inaczej -1. */
    val base: Int get() = source.base
    val isOwn: Boolean get() = ThemeRef.ownId(ref) != null

    fun getBackground(): Int = background
    fun setBackground(color: Int) { background = color }
    fun getColor(slot: Int): Int = styles[slot].getForeground()
    fun setColor(slot: Int, color: Int) { styles[slot] = Style(color) }
    fun getDefaultStyle(): Style = styles[0]
    fun getFonts(): List<String> = fonts
    /** TFONT1: wybór w edytorze motywu – [ThemeFonts.choose]. */
    fun setFonts(value: List<String>) { fonts = value }
    fun getStyleForToken(type: Int): Style? = if (type <= 0 || type >= styles.size) null else styles[type]

    internal fun data(name: String?, author: String?, base: Int = this.base) =
        ThemeJson.Data(name, base, background, IntArray(ThemeJson.SLOTS) { getColor(it) }, author, fonts, source.allowEdit)
}
