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
        r("javascript", 3, """^\s*(export\s+)?(default\s+)?(abstract\s+)?class\s+\w+(\s+extends\s+[\w.]+)?\s*\{"""),   // class X {} bez modyfikatorów: JS (Java/C# mają własne reguły z modyfikatorem)
        r("javascript", 2, """\bnew\s+[A-Z]\w*\(|\bthis\.\w+\s*=|^\s*constructor\s*\("""),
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
        // TypeScript: nadzbiór JavaScriptu – przy dowodach TS punkty JS przechodzą na TS (guess)
        r("typescript", 3, """^\s*(export\s+)?(declare\s+)?type\s+\w+(<[^>\n]*>)?\s*=[^=]"""),
        r("typescript", 3, """^\s*(export\s+)?interface\s+\w+(<[^>\n]*>)?\s*(extends\s+[\w<>, .]+)?\{"""),
        r("typescript", 3, """[\w)?]\s*:\s*(string|number|boolean|any|void|unknown|never)\b(?!\s*[:(])"""),
        r("typescript", 2, """\b(private|public|protected)\s+readonly\b|\bas\s+(const|string|number|any)\b|:\s*Promise<"""),
        r("rust", 4, """^\s*(pub(\([\w:]+\))?\s+)?(async\s+)?(fn|impl|trait)\b"""),
        r("rust", 3, """\blet\s+mut\b|\b(println|vec|format|panic)!\(|^\s*use\s+(std|crate|super)::|&(mut\s+)?self\b"""),
        r("go", 4, """^func\s+(\(\w+\s+\*?\w+\)\s*)?\w+\("""),
        r("go", 3, """^import\s+\(\s*$|\bfmt\.\w+\(|\bgo\s+func\b|\bchan\s+\w+"""),
        r("go", 2, """^package\s+\w+\s*$|\b\w+\s*:=\s*"""),
        r("c#", 6, """^\s*using\s+System(\.[\w.]+)?\s*;"""),
        r("c#", 4, """\bConsole\.Write(Line)?\(|\{\s*get;\s*(private\s+)?(set;|init;)?\s*\}"""),
        r("c#", 2, """^\s*namespace\s+[\w.]+\s*(;|\{)?\s*$"""),
        r("swift", 6, """^\s*import\s+(UIKit|Foundation|SwiftUI|Combine)\s*$"""),
        r("swift", 3, """\bguard\s+let\b|\bif\s+let\s+\w+\s*=|^\s*func\s+\w+\(.*\)\s*->\s*\w+"""),
        r("ruby", 3, """^\s*require(_relative)?\s+['"]|\bputs\s|\battr_(accessor|reader|writer)\b|\.each\s+do\s*\|"""),
        r("ruby", 2, """^\s*def\s+(self\.)?\w+[?!]?(\([^)]*\))?\s*$|^\s*class\s+\w+\s*<\s*[A-Z]"""),
        r("lua", 3, """^\s*local\s+(function\s+)?\w+|--\[\[|\belseif\b.*\bthen\b|\bi?pairs\("""),
        r("lua", 2, """^\s*function\s+[\w.:]+\([^)]*\)\s*$"""),
        r("perl", 6, """\A#!\S*perl"""),
        r("perl", 4, """^\s*use\s+(strict|warnings)\s*;"""),
        r("perl", 3, """\bmy\s+[$@%]\w+"""),
        r("r", 4, """<-\s*function\s*\("""),
        r("r", 3, """^\s*library\(\w+\)|\w+\s*<-\s*c\("""),
        r("dart", 6, """^\s*import\s+['"](package|dart):"""),
        r("dart", 4, """\bWidget\s+build\(|\bvoid\s+main\(\)\s*(async\s*)?\{"""),
        r("scala", 6, """^\s*import\s+scala\.|^\s*object\s+\w+\s+extends\s+App\b"""),
        r("scala", 3, """^\s*(case\s+class|sealed\s+trait)\s+\w+|\bdef\s+\w+(\[[^\]]*\])?\([^)]*\)\s*:\s*\w+.*="""),
        r("powershell", 4, """^\s*param\s*\(|\b(Write-(Host|Output|Error)|Get-ChildItem|Set-Location)\b|^\s*function\s+\w+-\w+"""),
        r("powershell", 2, """\s-(eq|ne|lt|gt|le|ge|like|match)\s"""),
        r("dockerfile", 5, """\A(#.*\n|\s*\n)*(ARG\s.*\n)*FROM\s+\S+"""),
        r("dockerfile", 2, """^(RUN|COPY|ADD|WORKDIR|ENTRYPOINT|CMD|EXPOSE|ENV|USER|LABEL)\s"""),
        r("makefile", 6, """^\.PHONY\s*:"""),
        r("makefile", 3, """\$\((CC|CXX|CFLAGS|LDFLAGS|MAKE|RM)\)|\$@|\$<|\$\^"""),
        r("toml", 4, """^\[\[[\w .-]+]]\s*$"""),
        r("toml", 2, """^[\w.-]+\s*=\s*("[^"]*"|\[.*]|true|false|\{.*\})\s*$"""),
        r("scss", 4, """^\s*\$[\w-]+\s*:|@(mixin|include|extend|use)\s"""),
        r("scss", 2, """&(:[\w-]+|\.[\w-]+|-[\w-]+)"""),
        r("less", 4, """^\s*@[\w-]+\s*:\s*[^;]+;|\.[\w-]+\(\s*\)\s*;"""),
        r("graphql", 5, """^\s*(query|mutation|subscription|fragment)\s+\w+.*\{"""),
        r("graphql", 3, """^\s*(type|input|enum)\s+\w+\s*(implements\s+[\w& ]+)?\{\s*$|^\s*schema\s*\{"""),
        r("vue", 6, """^<template(\s[^>]*)?>\s*$"""),
        r("gradle", 4, """^\s*(plugins|dependencies|repositories|android|buildscript|allprojects)\s*\{"""),
        r("gradle", 3, """^\s*(implementation|api|testImplementation|classpath|compileOnly)\s*[('"]"""),
        r("groovy", 6, """\A#!\S*groovy"""),
        r("groovy", 3, """^\s*def\s+\w+\s*=|\bprintln\s+['"]"""),
        r("haskell", 6, """^\s*module\s+[\w.]+(\s*\(.*\))?\s+where\b"""),
        r("haskell", 4, """^\w+\s+::\s+\S"""),
        r("haskell", 2, """^import\s+(qualified\s+)?[A-Z][\w.]*"""),
        r("elixir", 6, """^\s*defmodule\s+[\w.]+\s+do\b"""),
        r("elixir", 3, """^\s*defp?\s+\w+.*\bdo\s*$"""),
        r("clojure", 6, """^\(ns\s+[\w.-]+"""),
        r("clojure", 4, """^\(defn-?\s+"""),
        r("erlang", 6, """^-module\(\w+\)\."""),
        r("zig", 6, """@import\("std"\)"""),
        r("batch", 6, """^@echo\s+off\b""", RegexOption.IGNORE_CASE),
        r("batch", 2, """^\s*(set\s+\w+=|goto\s+:?\w+|rem\s)""", RegexOption.IGNORE_CASE),
        r("cmake", 4, """^\s*(cmake_minimum_required|project|add_executable|add_library|target_link_libraries)\s*\(""", RegexOption.IGNORE_CASE),
        r("latex", 6, """^\s*\\(documentclass|usepackage)\b|\\begin\{document\}"""),
        r("protobuf", 6, """^syntax\s*=\s*"proto[23]"\s*;"""),
        r("protobuf", 3, """^\s*message\s+\w+\s*\{"""),
        r("solidity", 6, """^pragma\s+solidity\b"""),
        r("smali", 6, """^\.class\s+.*L[\w/$]+;"""),
        r("smali", 3, """^\.(method|field|super)\s"""),
        r("objectivec", 5, """^\s*#import\s+[<"]|^@(interface|implementation)\s+\w+"""),
        r("hcl", 5, """^\s*(resource|provider|variable|module|terraform|output|data)\s+("[\w.-]+"\s*)*\{"""),
        r("mermaid", 6, """\A\s*(graph|flowchart)\s+(TD|TB|LR|RL|BT)\b|\A\s*(sequenceDiagram|classDiagram|stateDiagram|gantt|pie)\b"""),
        r("dot", 5, """\A\s*(strict\s+)?(di)?graph\s+\w*\s*\{"""),
        r("nginx", 3, """^\s*(server|http|upstream)\s*(\w+\s*)?\{|^\s*location\s+[~=^/@]|^\s*(listen|server_name|proxy_pass|root)\s+\S+;"""),
    )

    /** Wzorce reguł (test ICU: klamra poza klasą znaków tylko jako kwantyfikator). */
    internal fun patterns(): List<String> = RULES.map { it.re.pattern }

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
        if ((score["typescript"] ?: 0) >= MIN_SCORE) score.remove("javascript")?.let { score.merge("typescript", it, Int::plus) }   // TS ⊃ JS
        if ((score["vue"] ?: 0) > 0) for (m in arrayOf("html", "xml", "javascript", "typescript", "css")) score.remove(m)   // SFC zawiera wszystko
        for (pre in arrayOf("scss", "less")) if ((score[pre] ?: 0) > 0) score.remove("css")   // preprocesor ⊃ CSS
        if ((score["gradle"] ?: 0) > 0) { score.remove("groovy"); score.remove("kotlin") }   // build.gradle(.kts)
        if ((score["swift"] ?: 0) > 0) score.remove("kotlin")   // var/let w Swift pasują do reguł Kotlina
        if ((score["scala"] ?: 0) > 0) score.remove("kotlin")
        if ((score["objectivec"] ?: 0) > 0) score.remove("c++")
        if ((score["go"] ?: 0) > (score["kotlin"] ?: 0)) score.remove("kotlin")   // „package main” pasuje też do Kotlina
        val ranked = score.entries.filter { available(it.key) }.sortedByDescending { it.value }
        val best = ranked.firstOrNull() ?: return null
        if (best.value < MIN_SCORE) return null
        if (ranked.size > 1 && ranked[1].value == best.value) return null
        return best.key
    }
}
