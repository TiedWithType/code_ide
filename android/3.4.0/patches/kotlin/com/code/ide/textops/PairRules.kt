package com.code.ide.textops

import android.widget.EditText
import java.util.Locale
import com.code.ide.editor.EditorAssist

/**
 * Domykanie nawiasów i cudzysłowów oraz znaczników HTML/XML.
 * 2026.12.13: profile języków – C-podobne (Java, Kotlin, C/C++/C#, Go, Rust, Swift, Dart…),
 * z komentarzem „#” (smali, Python, Ruby, shell, YAML, TOML…) oraz bez „'” tam, gdzie apostrof
 * nie zaczyna napisu (Rust – lifetime, smali). Zachowanie dla znaczników bez zmian.
 */
object PairRules {
    class Edit(@JvmField val start: Int, @JvmField val end: Int, @JvmField val text: String,
               @JvmField val from: Int, @JvmField val to: Int)

    private const val OPEN = "([{\"'`"
    private const val CLOSE = ")]}\"'`"
    private const val MARKUP = "|html|xhtml|xml|svg|vue|"
    private const val VOID = "|area|base|br|col|embed|hr|img|input|link|meta|param|source|track|wbr|"

    internal enum class Comments { C, HASH, NONE }
    internal class Profile(val comments: Comments, val quotes: String)

    private val C_LIKE = Profile(Comments.C, "\"'`")
    private val HASH = Profile(Comments.HASH, "\"'`")

    internal fun profile(syntax: String?): Profile? = when (val s = (syntax ?: "").lowercase(Locale.ROOT)) {
        "html", "xhtml", "xml", "svg", "vue", "jsx", "tsx", "javascript", "js", "typescript", "ts", "css", "scss",
        "sass", "json", "jsonc", "json5", "java", "kotlin", "php", "text", "txt", "", "c", "c++", "c#", "go",
        "swift", "dart", "scala", "groovy", "gradle", "objectivec", "d", "haxe", "vala", "actionscript",
        "coffeescript", "graphql", "hlsl", "aspectj", "beanshell", "less", "sbt", "svelte", "handlebars", "jinja", "twig", "liquid",
        "zig", "glsl", "wgsl", "cuda", "protobuf", "solidity" -> C_LIKE
        "rust" -> Profile(Comments.C, "\"`")
        "smali" -> Profile(Comments.HASH, "\"")
        "python", "ruby", "perl", "shellscript", "yaml", "toml", "r", "makefile", "cmake", "powershell",
        "dockerfile", "properties", "ini", "awk", "tcl", "rakefile", "hcl", "nim", "elixir", "nushell", "julia", "nix", "fish", "nginx" -> HASH
        "ocaml", "fsharp", "elm" -> Profile(Comments.NONE, "\"")
        "sql", "mysql", "postgresql", "plsql", "transactsql", "lua", "haskell" -> Profile(Comments.NONE, "\"'`")
        else -> if (s.isEmpty()) C_LIKE else null
    }

    @JvmStatic
    fun type(text: String, start: Int, end: Int, c: Char, syntax: String?): Edit? {
        if (start < 0 || end < start || end > text.length) return null
        val lang = (syntax ?: "").lowercase(Locale.ROOT)
        val profile = profile(lang) ?: return null
        val open = OPEN.indexOf(c)
        val quote = c == '"' || c == '\'' || c == '`'
        if (quote && profile.quotes.indexOf(c) < 0) return null
        if (start < end && open >= 0) {
            return Edit(start, end, c + text.substring(start, end) + CLOSE[open], 1, end - start + 1)
        }
        if (start != end) return null
        if (CLOSE.indexOf(c) >= 0 && start < text.length && text[start] == c) return Edit(start, start, "", 1, 1)
        if (open >= 0) {
            if (c == '\'' && start > 0 && Character.isLetterOrDigit(text[start - 1])) return null
            if ((start > 0 && text[start - 1] == '\\') || inStringOrComment(text, start, profile)) return null
            if (start >= text.length || Character.isWhitespace(text[start]) || ")]},;:>".indexOf(text[start]) >= 0) {
                return Edit(start, end, "$c${CLOSE[open]}", 1, 1)
            }
            return null
        }
        if (c != '>' || !MARKUP.contains("|$lang|")) return null
        return closeTag(text, start, lang)
    }

    private fun closeTag(text: String, at: Int, lang: String): Edit? {
        val lt = text.lastIndexOf('<', at - 1)
        if (lt < 0 || at - lt > 2048) return null
        val before = text.substring(0, lt).lowercase(Locale.ROOT)
        if (before.lastIndexOf("<script") > before.lastIndexOf("</script>") ||
            before.lastIndexOf("<style") > before.lastIndexOf("</style>")) return null
        val tag = text.substring(lt, at)
        if (!tag.matches(Regex("<[A-Za-z][A-Za-z0-9:_-]*(?:\\s+[\\s\\S]*)?")) || tag.endsWith("/") || tag.indexOf('>') >= 0) return null
        var q = 0.toChar()
        for (i in 1 until tag.length) {
            val ch = tag[i]
            if (q.code != 0) { if (ch == q) q = 0.toChar() } else if (ch == '\'' || ch == '"') q = ch
        }
        if (q.code != 0 || text.lastIndexOf("<!--", lt) > text.lastIndexOf("-->", lt)) return null
        val name = tag.substring(1).split(Regex("\\s"), 2)[0]
        val lower = name.lowercase(Locale.ROOT)
        val isVoid = lang != "xml" && lang != "svg" && VOID.contains("|$lower|")
        if (isVoid || text.startsWith("</$name>", at)) return null
        return Edit(at, at, "></$name>", 1, 1)
    }

    internal fun inStringOrComment(text: String, end: Int, profile: Profile = C_LIKE): Boolean {
        var i = 0
        var quote = 0.toChar()
        var block = false
        var line = false
        while (i < end) {
            val c = text[i]
            val n = if (i + 1 < end) text[i + 1] else 0.toChar()
            when {
                line -> if (c == '\n') line = false
                block -> if (c == '*' && n == '/') { block = false; i++ }
                quote.code == 0 -> {
                    if (profile.comments == Comments.C && c == '/' && n == '/') line = true
                    else if (profile.comments == Comments.C && c == '/' && n == '*') { block = true; i++ }
                    else if (profile.comments == Comments.HASH && c == '#') line = true
                    else if (profile.quotes.indexOf(c) >= 0) quote = c
                }
                c == '\\' -> i++
                c == quote -> quote = 0.toChar()
                c == '\n' && quote != '`' && profile.comments != Comments.C -> quote = 0.toChar()
            }
            i++
        }
        return quote.code != 0 || block || line
    }

    @JvmStatic
    fun backspace(text: CharSequence, at: Int): Edit? {
        if (at < 1 || at >= text.length) return null
        val open = OPEN.indexOf(text[at - 1])
        if (open < 0 || text[at] != CLOSE[open]) return null
        return Edit(at - 1, at + 1, "", 0, 0)
    }

    /** Okno tekstu wokół kursora (≤ 32 Ki znaków w każdą stronę) i zastosowanie edycji. */
    @JvmStatic
    fun typeInEditor(editor: EditText?, c: Char, syntax: String?): Boolean {
        if (editor == null) return false
        val s = editor.selectionStart
        val e = editor.selectionEnd
        if (s < 0 || e < 0) return false
        val text = editor.text
        val lo = minOf(s, e)
        val hi = maxOf(s, e)
        val base = maxOf(0, lo - WINDOW)
        val edit = type(text.subSequence(base, minOf(text.length, hi + WINDOW)).toString(), lo - base, hi - base, c, syntax)
            ?: return false
        return EditorAssist.apply(editor, Edit(edit.start + base, edit.end + base, edit.text, edit.from, edit.to))
    }

    private const val WINDOW = 32768
}
