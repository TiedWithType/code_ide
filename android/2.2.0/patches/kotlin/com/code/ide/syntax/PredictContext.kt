package com.code.ide.syntax

/**
 * PredictContext: najbardziej prawdopodobny tryb składni z treści (pierwsze [HEAD] znaków), gdy użytkownik nie wymusił
 * składni (preferencja `syntax.<rozszerzenie>` albo wybór z listy) i nazwa pliku ani pierwsza linia nic nie dopasowały.
 * Heurystyka bez parsera: punkty za charakterystyczne konstrukcje, wygrywa najwyższy wynik ≥ [MIN_SCORE]; remis/za mało = null
 * (lepiej bez kolorowania niż zły tryb). Zwraca nazwę trybu jak w katalogu (małe litery).
 */
object PredictContext {
    const val HEAD = 4096
    private const val MIN_SCORE = 3

    private class Rule(val mode: String, val score: Int, val re: Regex)

    private fun r(mode: String, score: Int, pattern: String, vararg o: RegexOption) = Rule(mode, score, Regex(pattern, setOf(RegexOption.MULTILINE) + o))

    private val RULES = listOf(
        r("php", 6, """<\?php\b"""),
        r("xml", 5, """\A\s*<\?xml\b"""),
        r("html", 6, """\A\s*<!doctype\s+html""", RegexOption.IGNORE_CASE),
        r("html", 3, """<(html|head|body|div|span|script|p|a|ul|li|table)\b[^>]*>""", RegexOption.IGNORE_CASE),
        r("xml", 2, """<([A-Za-z_][\w.-]*:)?[A-Za-z_][\w.-]*(\s+[\w:.-]+="[^"]*")*\s*/?>"""),
        r("json", 4, """\A\s*[\[{]\s*"[^"\n]*"\s*:"""),
        r("json", 2, """^\s*"[^"\n]+"\s*:\s*("|\d|true|false|null|\{|\[)"""),
        r("shellscript", 6, """\A#!\s*/\S*(ba|z|k|da)?sh\b"""),
        r("shellscript", 2, """^\s*(fi|done|esac|then)\s*$"""),
        r("python", 6, """\A#!\S*python"""),
        r("python", 3, """^(def|class)\s+\w+.*:\s*$"""),
        r("python", 2, """^\s*(import\s+\w+|from\s+[\w.]+\s+import\s)"""),
        r("python", 2, """^if __name__ == ['"]__main__['"]:"""),
        r("javascript", 6, """\A#!\S*node\b"""),
        r("javascript", 3, """\b(const|let)\s+\w+\s*=|=>\s*\{|\bfunction\s*\w*\s*\(|\bconsole\.log\("""),
        r("javascript", 2, """\b(require\(['"]|module\.exports|export\s+(default|const|function))"""),
        r("java", 4, """^\s*(public|private|protected)\s+(static\s+)?(final\s+)?(class|interface|enum)\s+\w+"""),
        r("java", 3, """^\s*package\s+[\w.]+;\s*$"""),
        r("java", 2, """System\.out\.println\(|@Override\b"""),
        r("kotlin", 4, """^\s*(fun|val|var|data class|object)\s+\w+"""),
        r("kotlin", 3, """^\s*package\s+[\w.]+\s*$"""),
        r("c++", 3, """^\s*#include\s*[<"]"""),
        r("c++", 2, """\bstd::|\b(namespace|template)\s*[\w<]|\bcout\s*<<"""),
        r("css", 4, """^\s*(@media|@import|@font-face|:root)\b"""),
        r("css", 2, """^\s*[.#]?[\w-]+(\s*[,>+~]\s*[.#]?[\w-]+)*\s*\{\s*$"""),
        r("css", 2, """^\s*[\w-]+\s*:\s*[^;{}]+;\s*$"""),
        r("sql", 4, """^\s*(select\s+.+\s+from|insert\s+into|create\s+(table|index|view)|update\s+\w+\s+set|delete\s+from)\b""", RegexOption.IGNORE_CASE),
        r("markdown", 3, """^#{1,6}\s+\S"""),
        r("markdown", 2, """^```|^\s*[-*]\s+\[[ x]]\s|\[[^\]]+]\([^)]+\)"""),
        r("yaml", 4, """\A---\s*$"""),
        r("yaml", 2, """^[\w-]+:\s*$|^\s*-\s+[\w-]+:\s"""),
        r("diff", 6, """^(diff --git|--- \S.*\n\+\+\+ \S)"""),
        r("diff", 2, """^@@ -\d+(,\d+)? \+\d+(,\d+)? @@"""),
        r("ini", 3, """^\[[\w .-]+]\s*$"""),
        r("ini", 1, """^\s*[\w.-]+\s*=\s*\S"""),
    )

    /** Tryb dla treści albo null; [available] – nazwy trybów w katalogu (inne pomijane). */
    @JvmStatic
    fun guess(text: CharSequence, available: (String) -> Boolean = { true }): String? {
        val head = text.subSequence(0, minOf(text.length, HEAD)).toString()
        if (head.isBlank()) return null
        val score = HashMap<String, Int>()
        for (rule in RULES) {
            val n = rule.re.findAll(head).take(3).count()   // do 3 trafień na regułę: jedna linia nie przesądza
            if (n > 0) score.merge(rule.mode, rule.score * n, Int::plus)
        }
        if ((score["php"] ?: 0) > 0) { score.remove("html"); score.remove("javascript") }   // PHP z HTML-em / funkcjami to nadal PHP
        if ((score["html"] ?: 0) > 0) score["xml"]?.let { score["xml"] = it / 2 }   // znaczniki HTML pasują też do XML
        val ranked = score.entries.filter { available(it.key) }.sortedByDescending { it.value }
        val best = ranked.firstOrNull() ?: return null
        if (best.value < MIN_SCORE) return null
        if (ranked.size > 1 && ranked[1].value == best.value) return null
        return best.key
    }
}
