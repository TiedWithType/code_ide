package com.code.ide.text

import java.util.regex.Pattern

/**
 * NAV1: symbole bieżącego pliku (klasy, funkcje, nagłówki, selektory…) z wyrażeń regularnych per tryb składni –
 * bez parsera i bez LSP. Wynik w kolejności w pliku; [Symbol.indent] (kolumna) daje zagnieżdżenie na liście.
 */
object Symbols {
    /** Limit przeszukiwanego tekstu (znaki) i liczby symboli: duży plik nie blokuje okna. */
    const val MAX_CHARS = 4 * 1024 * 1024
    const val MAX_SYMBOLS = 5000

    class Symbol(val name: String, val kind: String, val line: Int, val offset: Int, val indent: Int) {
        override fun toString() = "$kind $name @${line + 1}"
    }

    /** Reguła: wzorzec (grupa `name` = nazwa, opcjonalnie `kind`), domyślny rodzaj. */
    private class Rule(regex: String, val kind: String, flags: Int = 0) {
        val pattern: Pattern = Pattern.compile(regex, Pattern.MULTILINE or flags)
    }

    private const val CI = Pattern.CASE_INSENSITIVE

    private val C_LIKE_SKIP = setOf("if", "for", "while", "switch", "catch", "return", "else", "do", "sizeof", "new", "throw",
        "case", "using", "foreach", "lock", "when", "synchronized", "function", "elif", "and", "or", "not", "in", "typeof", "await")

    private val JS = listOf(
        Rule("""^[ \t]*(?:export\s+)?(?:default\s+)?(?:declare\s+)?(?:abstract\s+)?(?<kind>class|interface|enum|namespace|module)\s+(?<name>[\w$]+)""", "class"),
        Rule("""^[ \t]*(?:export\s+)?(?:declare\s+)?(?<kind>type)\s+(?<name>[\w$]+)\s*(?:<[^>]*>)?\s*=""", "type"),
        Rule("""^[ \t]*(?:export\s+)?(?:default\s+)?(?:async\s+)?(?<kind>function)\s*\*?\s*(?<name>[\w$]+)\s*\(""", "function"),
        Rule("""^[ \t]*(?:export\s+)?(?:const|let|var)\s+(?<name>[\w$]+)\s*(?::[^=]+)?=\s*(?:async\s+)?(?:function\b|\([^)]*\)\s*(?::[^=]+)?=>|[\w$]+\s*=>)""", "function"),
        Rule("""^[ \t]+(?:(?:public|private|protected|static|async|readonly|override|get|set)\s+)*(?<name>[\w$]+)\s*(?:<[^>]*>)?\s*\([^)]*\)\s*(?::\s*[^{=;]+)?\{\s*$""", "method"),
    )
    private val KOTLIN = listOf(
        Rule("""^[ \t]*(?:(?:public|private|internal|protected|open|abstract|sealed|data|enum|annotation|inner|value|inline|expect|actual|external|fun)\s+)*(?<kind>class|interface|object)\s+(?<name>\w+)""", "class"),
        Rule("""^[ \t]*companion\s+(?<kind>object)(?:\s+(?<name>\w+))?""", "object"),
        Rule("""^[ \t]*(?:(?:public|private|internal|protected|open|abstract|override|inline|suspend|operator|infix|tailrec|external|actual|expect)\s+)*(?<kind>fun)\s+(?:<[^>]*>\s*)?(?:[\w.<>?, ]+\.)?(?<name>`[^`]+`|\w+)\s*\(""", "function"),
        Rule("""^[ \t]*(?:(?:public|private|internal)\s+)?(?<kind>typealias)\s+(?<name>\w+)""", "type"),
    )
    private val JAVA = listOf(
        Rule("""^[ \t]*(?:(?:public|private|protected|static|final|abstract|sealed|non-sealed|strictfp|partial|internal|readonly|unsafe|new)\s+)*(?<kind>class|interface|enum|record|struct|@interface)\s+(?<name>\w+)""", "class"),
        Rule("""^[ \t]*(?:@\w+(?:\([^)]*\))?\s+)*(?:(?:public|private|protected|static|final|abstract|synchronized|native|default|virtual|override|async|internal|extern|unsafe|sealed|new)\s+)+(?:<[^>]+>\s+)?[\w<>\[\],.? ]+?\s+(?<name>\w+)\s*\([^;]*$""", "method"),
    )
    private val C = listOf(
        Rule("""^[ \t]*(?:typedef\s+)?(?<kind>struct|class|union|enum|namespace)\s+(?<name>\w+)\s*(?::[^{;]*)?\{?\s*$""", "class"),
        Rule("""^(?![ \t]*(?:#|//|/\*|\*|return\b|else\b))[\w*&:<>, ~\t]*?\b(?<name>~?[A-Za-z_]\w*(?:::~?\w+)*)\s*\([^;{}]*\)\s*(?:const\s*)?(?:noexcept\s*)?(?:override\s*)?\{?\s*$""", "function"),
        Rule("""^#define\s+(?<name>\w+)""", "macro"),
    )
    private val PYTHON = listOf(
        Rule("""^[ \t]*(?<kind>class)\s+(?<name>\w+)""", "class"),
        Rule("""^[ \t]*(?:async\s+)?(?<kind>def)\s+(?<name>\w+)""", "function"),
    )
    private val PHP = listOf(
        Rule("""^[ \t]*(?:(?:abstract|final|readonly)\s+)*(?<kind>class|interface|trait|enum)\s+(?<name>\w+)""", "class", CI),
        Rule("""^[ \t]*(?:(?:public|private|protected|static|abstract|final)\s+)*(?<kind>function)\s+&?(?<name>\w+)\s*\(""", "function", CI),
    )
    private val RUST = listOf(
        Rule("""^[ \t]*(?:pub(?:\([^)]*\))?\s+)?(?<kind>struct|enum|trait|mod|union|type)\s+(?<name>\w+)""", "class"),
        Rule("""^[ \t]*(?<kind>impl)(?:<[^>]*>)?\s+(?<name>[\w:<>, ]+?)\s*(?:\{|where|$)""", "impl"),
        Rule("""^[ \t]*(?:pub(?:\([^)]*\))?\s+)?(?:const\s+|async\s+|unsafe\s+|extern\s+"[^"]*"\s+)*(?<kind>fn)\s+(?<name>\w+)""", "function"),
        Rule("""^[ \t]*(?<kind>macro_rules!)\s+(?<name>\w+)""", "macro"),
    )
    private val GO = listOf(
        Rule("""^(?<kind>func)\s+(?:\([^)]*\)\s*)?(?<name>\w+)""", "function"),
        Rule("""^(?<kind>type)\s+(?<name>\w+)""", "type"),
    )
    private val SWIFT = listOf(
        Rule("""^[ \t]*(?:(?:public|private|fileprivate|internal|open|final|indirect)\s+)*(?<kind>class|struct|enum|protocol|extension|actor)\s+(?<name>[\w.]+)""", "class"),
        Rule("""^[ \t]*(?:(?:public|private|fileprivate|internal|open|final|static|class|override|mutating|@\w+)\s+)*(?<kind>func|init)\s*(?<name>\w*)""", "function"),
    )
    private val RUBY = listOf(
        Rule("""^[ \t]*(?<kind>class|module)\s+(?<name>[\w:]+)""", "class"),
        Rule("""^[ \t]*(?<kind>def)\s+(?<name>(?:self\.)?[\w?!=]+)""", "function"),
    )
    private val LUA = listOf(Rule("""^[ \t]*(?:local\s+)?(?<kind>function)\s+(?<name>[\w.:]+)""", "function"))
    private val SHELL = listOf(
        Rule("""^[ \t]*(?:function\s+)?(?<name>[\w.:-]+)\s*\(\)\s*\{?""", "function"),
        Rule("""^[ \t]*(?<kind>function)\s+(?<name>[\w.:-]+)\s*\{""", "function"),
    )
    private val POWERSHELL = listOf(Rule("""^[ \t]*(?<kind>function|filter|class|enum)\s+(?<name>[\w-]+)""", "function", CI))
    private val MARKDOWN = listOf(Rule("""^(?<kind>#{1,6})[ \t]+(?<name>.+?)[ \t#]*$""", "heading"))
    private val ASCIIDOC = listOf(Rule("""^(?<kind>={1,6})[ \t]+(?<name>.+?)[ \t]*$""", "heading"))
    private val HTML = listOf(
        Rule("""<h(?<kind>[1-6])\b[^>]*>(?<name>[^<]{1,120})""", "heading", CI),
        Rule("""<(?:section|article|nav|main|header|footer|form|template|div)\b[^>]*\bid\s*=\s*["'](?<name>[^"']+)["']""", "id", CI),
        Rule("""<(?<kind>script|style)\b""", "block", CI),
    )
    private val XML = listOf(Rule("""<(?<name>[\w:.-]+)\b[^>]*\b(?:id|name|android:id)\s*=\s*["'](?<kind>[^"']+)["']""", "element"))
    private val CSS = listOf(
        Rule("""^[ \t]*(?<name>@(?:media|supports|keyframes|font-face|layer|container|mixin|function|include)\b[^{;]*?)\s*\{""", "at-rule"),
        Rule("""^[ \t]*(?<name>[^\s@{}/;][^{};]*?)\s*\{""", "rule"),
    )
    private val SQL = listOf(Rule("""^[ \t]*create\s+(?:or\s+replace\s+)?(?:temp(?:orary)?\s+)?(?:unique\s+)?(?<kind>table|view|function|procedure|index|trigger|type|schema|sequence)\s+(?:if\s+not\s+exists\s+)?(?<name>[\w.$"`\[\]]+)""", "table", CI))
    private val YAML = listOf(Rule("""^(?<name>[\w"'.-][^:#\n]*?):(?:\s|$)""", "key"))
    private val INI = listOf(Rule("""^[ \t]*\[\[?(?<name>[^\]\n]+)\]\]?""", "section"))
    private val MAKE = listOf(Rule("""^(?<name>[\w./%$(){}-]+(?:[ \t]+[\w./%$(){}-]+)*)[ \t]*::?(?!=)""", "target"))
    private val DOCKER = listOf(Rule("""^[ \t]*FROM\s+\S+(?:\s+AS\s+(?<name>\w[\w.-]*))?""", "stage", CI))
    private val GENERIC = listOf(
        Rule("""^[ \t]*(?:(?:public|private|protected|static|export|async|pub|local)\s+)*(?<kind>class|struct|interface|module|trait|enum)\s+(?<name>[\w:.]+)""", "class"),
        Rule("""^[ \t]*(?:(?:public|private|protected|static|export|async|pub|local)\s+)*(?<kind>function|func|fun|fn|def|sub|proc|procedure)\s+(?<name>[\w:.]+)""", "function", CI),
    )

    private fun rulesFor(mode: String?): List<Rule> = when (mode?.lowercase()) {
        "javascript", "typescript", "jsx", "tsx", "javascriptreact", "coffeescript", "actionscript", "json5" -> JS
        "kotlin", "kts" -> KOTLIN
        "java", "csharp", "scala", "groovy", "dart", "vala", "d", "beanshell", "processing", "apex" -> JAVA + C.take(1)
        "c", "c++", "cplusplus", "objective-c", "objectivec", "cuda", "hlsl", "glsl", "arduino", "verilog" -> C
        "python", "cython", "jython", "nim" -> PYTHON
        "php" -> PHP + JS
        "rust" -> RUST
        "go" -> GO
        "swift" -> SWIFT
        "ruby", "crystal", "elixir" -> RUBY
        "lua", "luau" -> LUA
        "shellscript", "bash", "sh", "zsh", "fish", "ksh", "nushell" -> SHELL
        "powershell" -> POWERSHELL
        "markdown", "gfm", "rmarkdown" -> MARKDOWN
        "asciidoc" -> ASCIIDOC
        "html", "shtml", "vue", "svelte", "jsp", "aspx", "erb", "twig", "handlebars", "django", "jinja" -> HTML + JS
        "xml", "xsl", "svg", "ant", "maven", "plist" -> XML
        "css", "scss", "sass", "less", "stylus", "postcss" -> CSS
        "sql", "plsql", "tsql", "mysql", "postgresql", "osql", "sqlite" -> SQL
        "yaml" -> YAML
        "ini", "toml", "properties", "editorconfig", "gitconfig" -> INI
        "makefile", "cmake" -> MAKE
        "dockerfile" -> DOCKER
        else -> GENERIC
    }

    /** Symbole [text] dla trybu [mode] (nazwa trybu z katalogu, małymi literami); [cancelled] przerywa długie szukanie. */
    fun find(mode: String?, text: CharSequence, cancelled: () -> Boolean = { false }): List<Symbol> {
        val s = if (text.length > MAX_CHARS) text.subSequence(0, MAX_CHARS).toString() else text.toString()
        val lineStarts = lineStarts(s)
        val hits = HashMap<Int, Symbol>()   // jeden symbol na linię: pierwsza pasująca reguła wygrywa
        rules@ for (rule in rulesFor(mode)) {
            if (cancelled()) break   // AUD-E: anulowanie także między regułami bez trafień
            val m = rule.pattern.matcher(s)
            while (m.find()) {
                if (cancelled()) break@rules
                if (hits.size >= MAX_SYMBOLS) break
                val name = group(m, "name")?.trim()?.takeIf { it.isNotEmpty() } ?: (if (rule.kind == "object") "Companion" else continue)
                val kind = group(m, "kind")?.trim()?.takeIf { it.isNotEmpty() } ?: rule.kind
                if (name in C_LIKE_SKIP) continue
                val at = group(m, "name")?.let { m.start("name") } ?: m.start()
                val line = lineOf(lineStarts, at)
                if (hits.containsKey(line) || inComment(s, lineStarts[line], at)) continue
                hits[line] = Symbol(name.replace(Regex("\\s+"), " ").take(120), normKind(kind), line, at, indentOf(s, lineStarts[line]))
            }
        }
        return hits.values.sortedBy { it.offset }
    }

    /** Czy linia [line] zaczyna funkcję, klasę itp.; w plikach bez nich (znaczniki, dane, style) każdy blok jest tak samo ważny. */
    fun declares(mode: String?, line: String): Boolean {
        val rules = rulesFor(mode)
        return DATA.any { it === rules || it[0] === rules[0] } || find(mode, line).isNotEmpty()
    }
    private val DATA = listOf(HTML, XML, CSS, YAML, INI, MARKDOWN, ASCIIDOC, MAKE, DOCKER, SQL)

    private fun group(m: java.util.regex.Matcher, g: String): String? = try { m.group(g) } catch (_: IllegalArgumentException) { null }

    private fun normKind(k: String): String = when {
        k.startsWith("#") || k.startsWith("=") -> "h${k.length}"
        k.length == 1 && k[0].isDigit() -> "h$k"
        else -> k.lowercase()
    }

    /** Pomija trafienia w komentarzu liniowym / bloku zaczynającym linię (//, #!, *, <!--). */
    private fun inComment(s: String, lineStart: Int, at: Int): Boolean {
        var i = lineStart
        while (i < at && (s[i] == ' ' || s[i] == '\t')) i++
        return s.startsWith("//", i) || s.startsWith("/*", i) || s.startsWith("* ", i) || s.startsWith("<!--", i)
    }

    private fun indentOf(s: String, lineStart: Int): Int {
        var col = 0; var i = lineStart
        while (i < s.length) { when (s[i]) { ' ' -> col++; '\t' -> col += 4; else -> return col }; i++ }
        return col
    }

    private fun lineStarts(s: String): IntArray {
        var n = 1
        for (c in s) if (c == '\n') n++
        val a = IntArray(n); var k = 1
        for (i in s.indices) if (s[i] == '\n') a[k++] = i + 1
        return a
    }

    private fun lineOf(starts: IntArray, offset: Int): Int {
        val i = java.util.Arrays.binarySearch(starts, offset)
        return if (i >= 0) i else -i - 2
    }

    /** Głębokość wcięcia na liście: kolejne różne kolumny wcięcia symboli → 0, 1, 2… */
    fun depths(symbols: List<Symbol>): IntArray {
        val cols = symbols.map { it.indent }.distinct().sorted()
        return IntArray(symbols.size) { minOf(cols.indexOf(symbols[it].indent), 6) }
    }
}
