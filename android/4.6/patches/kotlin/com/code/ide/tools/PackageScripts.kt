package com.code.ide.tools

/** Skrypty z tekstu package.json w edytorze, także niezapisanego i z błędem w dalszej części: numer linii (od 0) → nazwa. */
object PackageScripts {
    const val MAX = 1 shl 18

    fun lines(text: CharSequence): Map<Int, String> {
        val out = LinkedHashMap<Int, String>()
        var depth = 0; var line = 0; var i = 0
        var key = ""; var inside = false; var value = false   // value: po dwukropku
        while (i < text.length) {
            when (text[i]) {
                '\n' -> line++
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
                    if (!value && depth == 2 && inside && s.isNotEmpty() && '\\' !in s) out.putIfAbsent(line, s)
                }
            }
            i++
        }
        return out
    }
}
