package com.code.ide.diag

import android.content.Context
import android.os.Bundle
import android.os.Parcel
import com.code.ide.compat.LineIndex
import com.code.ide.compat.PieceTable
import com.code.ide.compat.PieceTableEditable
import com.code.ide.document.Document
import com.code.ide.syntax.DefaultTokenHandler
import com.code.ide.syntax.Mode
import com.code.ide.syntax.ModeProvider
import com.code.ide.syntax.PredictContext
import com.code.ide.syntax.Segment
import com.code.ide.syntax.TokenMarker
import com.code.ide.syntax.XModeHandler
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Automatyczne odpowiedniki punktów DEVICE_TESTS.psv: to, co da się sprawdzić bez dotykania ekranu, na prawdziwym
 * Androidzie (ICU, ART, Parcel, android.text). Wynik: {id, ok, scope, detail}; scope "pełny" – punkt sprawdzony
 * w całości, "częściowy" – zostaje część ręczna (np. przewijanie, wygląd).
 */
internal object DeviceTests {
    class Case(val id: Int, val scope: String, val body: (Context, JSONObject, JSONObject) -> Boolean)

    private fun predict(text: String) = PredictContext.guess(text) { ModeProvider.instance.getMode(it) != null }

    private fun predictCases(o: JSONObject, cases: List<Pair<String, String>>): Boolean {
        var ok = true
        val rows = JSONArray()
        for ((expected, text) in cases) {
            val g = predict(text)
            if (g != expected) ok = false
            rows.put("$expected→${g ?: "null"}")
        }
        o.put("cases", rows)
        return ok
    }

    /** Błędy wczytania trybu świeżym handlerem (jak katalog), plus czy znacznik tokenizuje [sample]. */
    private fun modeLoads(c: Context, name: String, sample: String): String? {
        val cm = ModeProvider.instance.getMode(name) ?: return "brak trybu"
        val m = Mode(cm.getName()).apply { setProperty("file", cm.getProperty("file") as String) }
        val errs = ArrayList<String>()
        ModeProvider.instance.loadMode(c, m, object : XModeHandler(m.getName(), c) {
            override fun error(what: String, subst: Any?) { errs.add("$what $subst") }
            override fun getTokenMarker(modeName: String): TokenMarker? = ModeProvider.instance.getMode(modeName)?.getTokenMarker(c)
        })
        if (errs.isNotEmpty()) return errs.take(3).joinToString("; ")
        val marker = cm.getTokenMarker(c) ?: return "brak znacznika"
        val h = DefaultTokenHandler()
        h.init(); marker.markTokens(null, h, Segment().apply { set(sample, 0, sample.length) })
        return if (h.getTokens() == null) "brak tokenów" else null
    }

    /** Losowe edycje PieceTableEditable (z android.text.Selection) porównane z StringBuilder. */
    private fun editsMatch(pte: PieceTableEditable, ref: StringBuilder, ops: Int, seed: Long): Boolean {
        val rnd = java.util.Random(seed)
        repeat(ops) {
            val len = ref.length
            val a = if (len == 0) 0 else rnd.nextInt(len + 1)
            val b = minOf(len, a + rnd.nextInt(40))
            val ins = if (rnd.nextInt(4) == 0) "" else "x${rnd.nextInt(1000)}\n".repeat(1 + rnd.nextInt(3))
            when (rnd.nextInt(3)) {
                0 -> { pte.insert(a, ins); ref.insert(a, ins) }
                1 -> { pte.delete(a, b); ref.delete(a, b) }
                else -> { pte.replace(a, b, ins); ref.replace(a, b, ins) }
            }
        }
        if (pte.length != ref.length) return false
        val buf = CharArray(8192)
        var pos = 0
        while (pos < ref.length) {
            val end = minOf(ref.length, pos + buf.size)
            pte.getChars(pos, end, buf, 0)
            for (i in 0 until end - pos) if (buf[i] != ref[pos + i]) return false
            pos = end
        }
        return true
    }

    private fun bigFile(c: Context, mb: Int): File {
        val f = File(File(c.cacheDir, "diag").apply { mkdirs() }, "big-$mb.js")
        val line = "export function f(items, limit = 7) { return items.filter((x) => x % 2 === 0).slice(0, limit); } // ąę\n"
        f.bufferedWriter().use { w -> var n = 0L; while (n < mb * 1024L * 1024 - line.length * 2) { w.write(line); n += line.toByteArray().size } }
        return f
    }

    val CASES: List<Case> = listOf(
        Case(38, "pełny") { _, o, _ -> predictCases(o, listOf(
            "php" to "<?php\necho 'x';\n?>\n<div>a</div>", "html" to "<!DOCTYPE html>\n<html><body><p>x</p></body></html>",
            "json" to "{\n  \"name\": \"x\",\n  \"n\": 1\n}", "python" to "import os\n\ndef main():\n    print(1)\n",
            "java" to "package a.b;\n\npublic class X {\n  @Override\n  public String toString() { return \"\"; }\n}",
            "kotlin" to "package a.b\n\nfun main() {\n    val x = 1\n}\n")) },
        Case(39, "pełny") { _, o, _ ->
            val sh = ModeProvider.instance.getModeForFile("skrypt", "#!/bin/bash")?.getName()
            val py = ModeProvider.instance.getModeForFile("skrypt", "#!/usr/bin/env python3")?.getName()
            o.put("bash", sh).put("python", py)
            sh == "shellscript" && py == "python"
        },
        Case(40, "częściowy") { _, o, res ->
            val f = res.optJSONObject("catalog")?.optJSONArray("load_failures")
            o.put("loaded", res.optJSONObject("catalog")?.optInt("loaded")).put("failures", f?.length())
            f != null && f.length() == 0
        },
        Case(59, "pełny") { _, o, res ->
            val rows = res.optJSONObject("large_file_read")?.optJSONArray("files") ?: return@Case false
            var ok = rows.length() >= 3
            for (i in 0 until rows.length()) { val r = rows.getJSONObject(i); if (r.has("error") || !r.has("insert_mid_ms")) ok = false }
            o.put("files", rows.length())
            ok
        },
        Case(49, "częściowy") { _, o, _ ->
            val text = buildString { var i = 0; while (length < 400_000) append("linia ${i++} ąę €\n") }
            val pte = PieceTableEditable(PieceTable.of(text).frozen())
            val t0 = System.nanoTime()
            val ok = editsMatch(pte, StringBuilder(text), 3000, 49)
            o.put("chars", text.length).put("ops", 3000).put("ms", (System.nanoTime() - t0) / 1_000_000)
            ok
        },
        Case(53, "pełny") { _, o, _ -> predictCases(o, listOf("php" to "<?php\nfunction a() { return 1; }\nfunction b() {}\nconst X = 1;\n")) },
        Case(54, "częściowy") { c, o, _ ->
            val r = JSONObject()
            for ((m, s) in listOf("handlebars" to "{{#if a}}{{b}}{{/if}}", "jinja" to "{% if a %}{{ b }}{% endif %}",
                "liquid" to "{% if a %}{{ b }}{% endif %}", "twig" to "{% if a %}{{ b }}{% endif %}")) r.put(m, modeLoads(c, m, s) ?: "ok")
            o.put("modes", r)
            r.keys().asSequence().all { r.getString(it) == "ok" }
        },
        Case(55, "pełny") { _, o, _ -> predictCases(o, listOf(
            "rust" to "use std::io;\n\nfn main() {\n    let mut v = vec![1, 2];\n    println!(\"{:?}\", v);\n}\n",
            "go" to "package main\n\nimport (\n\t\"fmt\"\n)\n\nfunc main() {\n\tx := 1\n\tfmt.Println(x)\n}\n",
            "typescript" to "interface Point { x: number; y: number }\ntype Id = string | number;\nexport const make = (p: Point): Id => p.x;\n",
            "c#" to "using System;\nnamespace Demo\n{\n    public class P { public int X { get; set; } static void Main() { Console.WriteLine(1); } }\n}\n",
            "ruby" to "require 'json'\n\nclass Foo < Bar\n  attr_accessor :name\n  def hello\n    puts \"hi\"\n  end\nend\n",
            "dockerfile" to "FROM eclipse-temurin:21\nWORKDIR /app\nCOPY . .\nRUN ./gradlew build\n")) },
        Case(56, "pełny") { _, o, _ -> predictCases(o, listOf("javascript" to "class MyClass {}",
            "typescript" to "export class A {\n  private readonly x: number = 1;\n  get(): string { return ''; }\n}\n")) },
        Case(57, "częściowy") { c, o, _ ->
            val rows = JSONArray(); var ok = true
            for (e in com.code.ide.syntax.CustomModes.list(c)) {
                val ext = Regex("""\*\.([A-Za-z0-9_]+)""").find(e.glob)?.groupValues?.get(1) ?: continue
                val m = ModeProvider.instance.getModeForFile("example.$ext", "")?.getName()
                if (m != e.name) ok = false
                rows.put("example.$ext→$m")
            }
            o.put("custom", rows)
            if (rows.length() == 0) o.put("skipped", "brak własnych trybów")
            ok
        },
        Case(58, "częściowy") { c, o, _ ->
            // ścieżka otwarcia jak w edytorze: Document.load → getTextSequence → PieceTableEditable; stan karty (Bundle)
            val f = bigFile(c, 10)
            try {
                var t = System.nanoTime()
                val d = Document(c)
                d.load(c, f.path)
                o.put("load_ms", (System.nanoTime() - t) / 1_000_000).put("chars", d.textLength())
                t = System.nanoTime()
                val pte = PieceTableEditable(d.getTextSequence())
                o.put("editable_ms", (System.nanoTime() - t) / 1_000_000)
                t = System.nanoTime()
                val li = LineIndex.of(pte)
                o.put("lineindex_ms", (System.nanoTime() - t) / 1_000_000).put("lines", li.count())
                t = System.nanoTime()
                val ref = StringBuilder(pte.length).also { sb -> val b = CharArray(8192); var p = 0; while (p < pte.length) { val e = minOf(pte.length, p + b.size); pte.getChars(p, e, b, 0); sb.append(b, 0, e - p); p = e } }
                val editsOk = editsMatch(pte, ref, 200, 58)
                o.put("edits_ok", editsOk).put("edits_ms", (System.nanoTime() - t) / 1_000_000)
                // onSaveInstanceState: lista kart w Bundle (limit transakcji Binder ~1 MB)
                val bundle = Bundle().apply { putSerializable("openDocuments", arrayListOf(d)) }
                val p = Parcel.obtain()
                val parcelBytes = try { bundle.writeToParcel(p, 0); p.dataSize() } finally { p.recycle() }
                o.put("spill_dir_set", PieceTable.spillDir != null).put("bundle_bytes", parcelBytes)
                editsOk && parcelBytes < 500_000
            } finally { f.delete() }
        },
    )

    fun run(c: Context, results: JSONObject, check: () -> Unit): JSONArray {
        val out = JSONArray()
        if (ModeProvider.instance.getModes().isEmpty()) com.code.ide.theme.Theme.loadModeCatalog(c)
        for (t in CASES) {
            check()
            val o = JSONObject().put("id", t.id).put("scope", t.scope)
            val t0 = System.nanoTime()
            try { o.put("ok", t.body(c, o, results)) } catch (e: Throwable) { o.put("ok", false).put("error", e.toString().take(300)) }
            o.put("ms", (System.nanoTime() - t0) / 1_000_000)
            out.put(o)
        }
        return out
    }
}
