package com.code.ide.theme

import com.code.ide.syntax.SyntaxPreview
import com.code.ide.syntax.TokenMarker

/**
 * Przykład kodu w podglądzie motywu, w którym występuje każdy token: początek w TypeScript koloruje prawdziwy silnik składni,
 * [REST] ma kolory wpisane na stałe – to tokeny, których tryb TypeScript nie używa.
 */
object ThemeSample {
    private const val CODE = "/* sample */ // note\n" +
        "@Inject export const re = /\\w+/g;\n" +
        "if (name === null) {\n" +
        "  return Math.max(42, \"3\", `x`);\n" +
        "}\n"
    private val REST = listOf("/// docs " to 3, "@param" to 4, " name\n" to 3,
        "main:" to 12, " " to 0, "print" to 6, "(" to 18, "\"Hi" to 13, "\\n" to 16, "\"" to 13, ")" to 18, " " to 0, "#error" to 7)
    val TEXT = CODE + REST.joinToString("") { it.first }

    /** Trójki [id tokenu, od, do]; bez [marker] kolory ma tylko część stała. */
    fun spans(marker: TokenMarker?): List<IntArray> {
        var at = CODE.length
        return (if (marker == null) emptyList() else SyntaxPreview.spans(marker, CODE)) +
            REST.map { (text, id) -> intArrayOf(id, at, at + text.length).also { at += text.length } }
    }
}
