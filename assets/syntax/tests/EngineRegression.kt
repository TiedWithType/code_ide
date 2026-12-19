@file:JvmName("EngineRegression")

import java.nio.file.Path
import java.util.Locale
import kotlin.system.exitProcess
import org.gjt.sp.jedit.syntax.ModeProvider
import org.gjt.sp.jedit.syntax.Token
import org.gjt.sp.jedit.syntax.TokenMarker
import org.w3c.dom.Element

/** Przypadki tests/cases.xml (EXPECT: 1. wystąpienie tekstu w linii ma typ) i globy nazw plików. Kompilacja z narzędziami z tools (JEditModes). */
val GLOB_TESTS = arrayOf(
    "a.r" to "r", "b.R" to "r", "q.sql" to "sql", "p.pls" to "plsql", "m.ml" to "ocaml", "s.sml" to "ml", "x.vue" to "vue",
    "y.scss" to "scss", "nginx.conf" to "nginx", "main.zig" to "zig", "k.cu" to "cuda", "a.ex" to "elixir", "a.xml" to "xml",
    "a.svg" to "xml", "catalog" to "xml", "a.vh" to "verilog", "a.vhdl" to "vhdl", "a.hxx" to "c++", "a.hlsl" to "hlsl",
    "Makefile" to "makefile", "test.mk" to "makefile", "test.mak" to "makefile", "a.f" to "fortran", "a.fth" to "forth",
    "a.mm" to "objectivec", "a.vbs" to "vbscript", "a.bas" to "visualbasic", "a.cfc" to "coldfusion", "a.cfs" to "cfscript",
    "a.p" to "progress", "a.ssi" to "shtml", "a.ssc" to "s+", "a.d.ts" to "typescript", "a.d.mts" to "typescript",
    "a.d.cts" to "typescript", "x.mjs" to "javascript", "x.cts" to "typescript", "jsconfig.app.json" to "jsonc", "a.xslt" to "xsl",
    "test.ts" to "typescript", "x.tsx" to "tsx", "x.jsx" to "jsx", "x.mts" to "typescript", "x.cjs" to "javascript", "x.rs" to "rust",
    "build.gradle.kts" to "kotlin", "Package.swift" to "swift", "Cargo.toml" to "toml", "query.graphql" to "graphql",
    "Dockerfile" to "dockerfile", "Dockerfile.dev" to "dockerfile", "main.tf" to "hcl", "terraform.tfvars" to "hcl",
    "tsconfig.json" to "jsonc", "package.json" to "json", "data.json5" to "json5", "legacy.jsonp" to "javascript",
    "x.pyi" to "python", "config.yml" to "yaml", "config.nu" to "nushell",
)

fun main(args: Array<String>) {
    var errors = 0
    val base = Path.of(args[0]).toAbsolutePath()
    val modeCount = loadCatalog(base) { m, id, arg -> errors++; System.err.println("LOAD_ERROR $m $id $arg") }
    for (m in ModeProvider.instance.modes) m.loadIfNecessary()
    val cases = xmlBuilder().parse(base.resolve("tests/cases.xml").toFile()).getElementsByTagName("CASE")
    var checks = 0
    for (i in 0 until cases.length) {
        val c = cases.item(i) as Element
        val mode = c.getAttribute("mode").lowercase(Locale.ROOT)
        val lines = c.getElementsByTagName("SOURCE").item(0).textContent.split("\n")
        val tm = ModeProvider.instance.getMode(mode).tokenMarker
        var ctx: TokenMarker.LineContext? = null
        val lineTypes = lines.map { line -> tokens(tm, line, ctx).let { (t, next) -> ctx = next; types(t, line.length) } }
        val es = c.getElementsByTagName("EXPECT")
        for (j in 0 until es.length) {
            checks++
            val e = es.item(j) as Element
            val ln = e.getAttribute("line").toInt() - 1
            val text = e.getAttribute("text")
            val pos = lines[ln].indexOf(text)
            val expected = Token.stringToToken(e.getAttribute("type"))
            val actual = LinkedHashSet<String>()
            var ok = pos >= 0
            if (ok) for (k in pos until pos + text.length) {
                val a = lineTypes[ln][k]
                actual.add(Token.tokenToString(a))
                if (a != expected) ok = false
            }
            if (!ok) {
                errors++
                println("FAIL case=${i + 1} $mode:${ln + 1} [$text] expected=${e.getAttribute("type")} actual=$actual")
            }
        }
    }
    for ((file, name) in GLOB_TESTS) {
        checks++
        val m = ModeProvider.instance.getModeForFile(file, "")
        if (m == null || m.name != name) { errors++; println("FAIL glob $file expected=$name actual=$m") }
    }
    println("Modes loaded: $modeCount, cases: ${cases.length}, assertions incl. globs: $checks, errors: $errors")
    if (errors > 0) exitProcess(1)
}
