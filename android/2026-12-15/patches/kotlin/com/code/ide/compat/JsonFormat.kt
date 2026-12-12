package com.code.ide.compat

/**
 * Formatowanie JSON z zachowaniem kolejności kluczy i dokładnej postaci wartości (liczb, napisów, sekwencji \u…):
 * zmieniane są tylko białe znaki poza napisami. Nie używa org.json (gubi kolejność kluczy i zmienia liczby).
 */
object JsonFormat {
    fun interface Sink { fun put(c: Char) }

    /** Lekka kontrola składni: napisy zamknięte, nawiasy sparowane, poza napisami tylko znaki JSON. */
    @JvmStatic
    fun valid(s: CharSequence): Boolean {
        val stack = StringBuilder()
        var i = 0
        val n = s.length
        var seen = false
        while (i < n) {
            val c = s[i]
            when {
                c == '"' -> {
                    i++
                    while (i < n && s[i] != '"') { if (s[i] == '\\') i++; i++ }
                    if (i >= n) return false
                }
                c == '{' || c == '[' -> { stack.append(c); seen = true }
                c == '}' || c == ']' -> {
                    if (stack.isEmpty() || stack[stack.length - 1] != (if (c == '}') '{' else '[')) return false
                    stack.setLength(stack.length - 1)
                }
                c == ' ' || c == '\n' || c == '\t' || c == ':' || c == ',' -> {}
                c in '0'..'9' || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E' -> {}
                c in "truefalsn" -> {}
                else -> return false
            }
            i++
        }
        return seen && stack.isEmpty()
    }

    /** Wypisuje sformatowany tekst do [out]; wywoływać po [valid]. Pusty obiekt/tablica zostaje w jednej linii. */
    @JvmStatic
    fun format(s: CharSequence, indent: String, out: Sink) {
        var depth = 0
        val n = s.length
        var i = 0
        fun newline() { out.put('\n'); repeat(depth) { for (ch in indent) out.put(ch) } }
        fun nextSignificant(from: Int): Int {
            var j = from
            while (j < n && (s[j] == ' ' || s[j] == '\n' || s[j] == '\t')) j++
            return j
        }
        while (i < n) {
            val c = s[i]
            when (c) {
                '"' -> {
                    out.put(c); i++
                    while (i < n && s[i] != '"') {
                        if (s[i] == '\\' && i + 1 < n) { out.put(s[i]); i++ }
                        out.put(s[i]); i++
                    }
                    if (i < n) out.put('"')
                }
                '{', '[' -> {
                    out.put(c)
                    val j = nextSignificant(i + 1)
                    if (j < n && s[j] == (if (c == '{') '}' else ']')) { out.put(s[j]); i = j }
                    else { depth++; newline() }
                }
                '}', ']' -> { depth--; newline(); out.put(c) }
                ',' -> { out.put(c); newline() }
                ':' -> { out.put(c); out.put(' ') }
                ' ', '\n', '\t' -> {}
                else -> out.put(c)
            }
            i++
        }
        out.put('\n')
    }

    @JvmStatic
    fun longestLine(s: CharSequence, limit: Int): Boolean {
        var run = 0
        for (i in 0 until s.length) {
            if (s[i] == '\n') run = 0 else if (++run > limit) return true
        }
        return false
    }
}
