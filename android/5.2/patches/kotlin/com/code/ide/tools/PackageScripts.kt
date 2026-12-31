package com.code.ide.tools

/** Skrypty z tekstu package.json w edytorze, także niezapisanego i z błędem w dalszej części. */
object PackageScripts {
    /** [start]–[end]: nazwa bez cudzysłowów. */
    class Script(val start: Int, val end: Int, val name: String)

    const val MAX = 1 shl 18

    fun find(text: CharSequence): List<Script> {
        val out = ArrayList<Script>()
        var depth = 0; var i = 0
        var key = ""; var inside = false; var value = false   // value: po dwukropku
        while (i < text.length) {
            when (text[i]) {
                '{', '[' -> { depth++; if (depth == 2) inside = key == "scripts" && value && text[i] == '{'; value = false }
                '}', ']' -> { depth--; if (depth < 2) inside = false; value = false }
                ':' -> value = true
                ',' -> value = false
                '"' -> {
                    val from = ++i
                    while (i < text.length && text[i] != '"' && text[i] != '\n') i += if (text[i] == '\\') 2 else 1
                    if (i >= text.length) return out
                    if (text[i] == '\n') continue   // niedomknięty napis kończy się z wierszem
                    val s = text.substring(from, i)
                    if (!value && depth == 1) key = s
                    if (!value && depth == 2 && inside && s.isNotEmpty() && '\\' !in s) out.add(Script(from, i, s))
                }
            }
            i++
        }
        return out
    }
}
