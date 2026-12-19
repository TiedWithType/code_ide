package com.code.ide.diag

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.text.SpannableStringBuilder
import com.code.ide.compat.LineIndex
import com.code.ide.compat.PieceTable
import com.code.ide.compat.PieceTableEditable
import com.code.ide.compat.PieceTableFactory
import com.code.ide.document.LargeFileGuard
import com.code.ide.syntax.CustomModes
import com.code.ide.syntax.DefaultTokenHandler
import com.code.ide.syntax.Mode
import com.code.ide.syntax.ModePack
import com.code.ide.syntax.ModeProvider
import com.code.ide.syntax.PredictContext
import com.code.ide.syntax.Segment
import com.code.ide.syntax.Token
import com.code.ide.syntax.TokenMarker
import com.code.ide.syntax.XModeHandler
import com.code.ide.textops.Symbols
import com.code.ide.theme.Theme
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Diagnostyka na urządzeniu: pomiary ANL1 (kolorowanie długich plików, tryby z wieloma regułami) i AUD1-11
 * (próg 256 Ki, koszt PieceTable / PieceTableEditable / SpannableStringBuilder, LineIndex), wczytanie wszystkich
 * trybów, PredictContext, symbole (NAV1), własne tryby (SYN2), odczyt dużego pliku. Wynik: JSON do analizy poza
 * aplikacją (schema code-ide-diagnostics). Każdy test ma własny try/catch (także OutOfMemoryError) – błąd jednego
 * nie przerywa reszty.
 */
object Diagnostics {
    const val SCHEMA = "code-ide-diagnostics"
    const val VERSION = 1

    class Cancelled : RuntimeException()

    private class Run(val context: Context, val cancelled: AtomicBoolean, val progress: (String, Int, Int) -> Unit) {
        val errors = JSONArray()
        var step = 0
        val steps = 11
        fun check() { if (cancelled.get()) throw Cancelled() }
        fun section(name: String, out: JSONObject, body: (JSONObject) -> Unit) {
            check()
            progress(name, ++step, steps)
            val o = JSONObject()
            val t0 = SystemClock.elapsedRealtime()
            try {
                body(o)
            } catch (e: Cancelled) {
                throw e
            } catch (e: Throwable) {   // OOM i błędy testu: zapis i dalej
                o.put("error", e.toString())
                errors.put("$name: $e")
            }
            o.put("section_ms", SystemClock.elapsedRealtime() - t0)
            out.put(name, o)
        }
    }

    /** Uruchamia wszystkie testy (w wątku tła); [progress] (nazwa, krok, kroków). */
    fun run(context: Context, cancelled: AtomicBoolean, progress: (String, Int, Int) -> Unit): JSONObject {
        val r = Run(context.applicationContext, cancelled, progress)
        val out = JSONObject().put("schema", SCHEMA).put("version", VERSION)
        val started = System.currentTimeMillis()
        out.put("started", started)
        val results = JSONObject()
        try {
            r.section("device", results) { device(r.context, it) }
            r.section("crashes", results) { it.put("app", CrashLog.crashes(r.context)).put("exit_reasons", CrashLog.exitReasons(r.context)) }
            r.section("catalog", results) { catalog(r, it) }
            r.section("anl1_highlight", results) { highlight(r, it) }
            r.section("aud1_11_buffer", results) { buffer(r, it) }
            r.section("large_file_read", results) { largeRead(r, it) }
            r.section("predict_context", results) { predict(it) }
            r.section("nav1_symbols", results) { symbols(r, it) }
            r.section("syn2_custom_modes", results) { custom(r.context, it) }
            r.section("fonts", results) { fonts(r.context, it) }
            r.section("device_tests", results) { it.put("cases", DeviceTests.run(r.context, results) { r.check() }) }
            out.put("complete", true)
        } catch (e: Cancelled) {
            out.put("complete", false).put("cancelled", true)
        }
        out.put("results", results).put("errors", r.errors)
        out.put("duration_ms", System.currentTimeMillis() - started)
        return out
    }

    /** Zapis wyniku: filesDir/diagnostics/diag-<czas>.json (zostają 5 ostatnich). */
    fun save(context: Context, result: JSONObject): File {
        val d = File(context.filesDir, "diagnostics").apply { mkdirs() }
        val f = File(d, "diag-${result.optLong("started")}.json")
        f.writeText(result.toString(1))
        d.listFiles { x -> x.name.startsWith("diag-") }?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { it.delete() }
        return f
    }

    // --- sekcje ------------------------------------------------------------------------------------------------

    private fun device(c: Context, o: JSONObject) {
        val am = c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val pi = c.packageManager.getPackageInfo(c.packageName, 0)
        o.put("app_version", pi.versionName).put("app_code", pi.longVersionCode)
            .put("manufacturer", Build.MANUFACTURER).put("model", Build.MODEL).put("device", Build.DEVICE)
            .put("sdk", Build.VERSION.SDK_INT).put("release", Build.VERSION.RELEASE)
            .put("abis", JSONArray(Build.SUPPORTED_ABIS.toList()))
            .put("cores", Runtime.getRuntime().availableProcessors())
            .put("memory_class_mb", am.memoryClass).put("large_memory_class_mb", am.largeMemoryClass)
            .put("max_heap_mb", Runtime.getRuntime().maxMemory() / MB).put("total_ram_mb", mi.totalMem / MB)
            .put("avail_ram_mb", mi.availMem / MB).put("low_ram_device", am.isLowRamDevice)
            .put("density", c.resources.displayMetrics.density)
    }

    private fun catalog(r: Run, o: JSONObject) {
        val t0 = nanos()
        if (ModeProvider.instance.getModes().isEmpty()) Theme.loadModeCatalog(r.context)
        o.put("catalog_ms", ms(t0)).put("modes", ModeProvider.instance.getModes().size)
        val pack = r.context.assets.open(ModePack.PACK).use { ModePack.readAll(it) }
        o.put("modes_bin_entries", pack.size).put("modes_bin_bytes", pack.values.sumOf { it.size })
        // każdy tryb (także pomocnicze) świeżym handlerem: czas wczytania i błędy reguł
        val failures = JSONArray(); val slow = ArrayList<Pair<String, Double>>()
        var total = 0.0; var n = 0
        for (name in pack.keys.filter { it != "catalog" && it != "extmap" }) {
            r.check()
            val modeName = name.removeSuffix(".xml")
            val catalogMode = ModeProvider.instance.getMode(modeName) ?: ModeProvider.instance.getModes().firstOrNull {
                (it.getProperty("file") as? String)?.endsWith("/$name") == true } ?: continue
            val m = Mode(catalogMode.getName()).apply { setProperty("file", catalogMode.getProperty("file") as String) }
            val errs = ArrayList<String>()
            val t = nanos()
            ModeProvider.instance.loadMode(r.context, m, object : XModeHandler(m.getName(), r.context) {
                override fun error(what: String, subst: Any?) { errs.add("$what $subst") }
                override fun getTokenMarker(modeName: String): TokenMarker? = ModeProvider.instance.getMode(modeName)?.getTokenMarker(r.context)
            })
            val dt = ms(t); total += dt; n++
            slow.add(m.getName() to dt)
            if (errs.isNotEmpty()) failures.put(JSONObject().put("mode", m.getName()).put("errors", JSONArray(errs.take(5))))
        }
        o.put("loaded", n).put("load_total_ms", round(total)).put("load_failures", failures)
            .put("slowest", JSONArray(slow.sortedByDescending { it.second }.take(8).map { "${it.first} ${round(it.second)} ms" }))
    }

    /** ANL1: tokenizacja silnikiem aplikacji jak w edytorze (linia po linii z kontekstem), plik krótki/długi, długie linie. */
    private fun highlight(r: Run, o: JSONObject) {
        val pack = r.context.assets.open(ModePack.PACK).use { ModePack.readAll(it) }
        val biggest = pack.entries.filter { it.key != "catalog" && it.key != "extmap" }.sortedByDescending { it.value.size }
            .take(4).map { it.key.removeSuffix(".xml") }
        val modes = (SAMPLES.keys + biggest).distinct()
        val rows = JSONArray()
        for (name in modes) {
            r.check()
            val mode = ModeProvider.instance.getMode(name) ?: ModeProvider.instance.getModes().firstOrNull {
                (it.getProperty("file") as? String)?.endsWith("/$name.xml") == true } ?: continue
            val marker = mode.getTokenMarker(r.context) ?: continue
            val sample = (SAMPLES[name] ?: GENERIC_SAMPLE).lines()
            val row = JSONObject().put("mode", mode.getName()).put("rule_bytes", pack["${mode.getName()}.xml"]?.size ?: pack["$name.xml"]?.size)
            for (lines in intArrayOf(2_000, 20_000)) {
                tokenize(marker, sample, 200)   // rozgrzewka JIT
                val res = tokenize(marker, sample, lines)
                row.put("lines_$lines", res)
                r.check()
                if (res.optDouble("total_ms") > 15_000) break
            }
            val longLine = sample.joinToString(" ").repeat(1 + 20_000 / (sample.joinToString(" ").length + 1)).take(20_000)
            row.put("line_20k_chars", tokenize(marker, listOf(longLine), 1))
            rows.put(row)
        }
        o.put("modes", rows).put("biggest_rule_sets", JSONArray(biggest))
    }

    private fun tokenize(marker: TokenMarker, sample: List<String>, lines: Int): JSONObject {
        var ctx: TokenMarker.LineContext? = null
        val h = DefaultTokenHandler(); val seg = Segment()
        var tokens = 0L; var maxLine = 0L; var chars = 0L
        val t0 = nanos()
        for (i in 0 until lines) {
            val line = sample[i % sample.size]
            val t = System.nanoTime()
            h.init(); seg.set(line, 0, line.length)
            ctx = marker.markTokens(ctx, h, seg)
            var tk: Token? = h.getTokens()
            while (tk != null && tk.id != Token.END) { tokens++; tk = tk.next }
            maxLine = maxOf(maxLine, System.nanoTime() - t); chars += line.length
        }
        val total = ms(t0)
        return JSONObject().put("total_ms", round(total)).put("us_per_line", round(total * 1000 / lines))
            .put("max_line_ms", round(maxLine / 1e6)).put("tokens", tokens).put("chars", chars)
    }

    /** AUD1-11: koszt buforów wokół progu 256 Ki znaków. */
    private fun buffer(r: Run, o: JSONObject) {
        o.put("threshold_chars", PieceTableFactory.THRESHOLD)
        val rows = JSONArray()
        val unit = GENERIC_SAMPLE + "\n"
        for (size in intArrayOf(64 * K, 128 * K, 256 * K, 512 * K, 1024 * K, 4096 * K)) {
            r.check()
            val row = JSONObject().put("chars", size)
            try {
                val text = unit.repeat(size / unit.length + 1).take(size)
                gc()
                val mat0 = PieceTable.materializations
                var t = nanos(); val pt = PieceTable.of(text); row.put("piecetable_of_ms", round(ms(t)))
                t = nanos(); pt.replace(size / 2, 0, "x"); pt.toString(); row.put("piecetable_edit_tostring_ms", round(ms(t)))
                val m0 = used()
                t = nanos(); val pte = PieceTableEditable(text); row.put("pte_new_ms", round(ms(t)))
                row.put("pte_heap_kb", (used() - m0) / 1024)
                t = nanos(); repeat(200) { pte.replace(size / 2 + it, size / 2 + it, "y") }; row.put("pte_200_inserts_ms", round(ms(t)))
                t = nanos(); val ptS = pte.toString(); row.put("pte_tostring_ms", round(ms(t)))
                t = nanos(); val li1 = LineIndex.of(pte); row.put("lineindex_of_pte_ms", round(ms(t)))
                t = nanos(); val li2 = LineIndex.of(ptS); row.put("lineindex_of_string_ms", round(ms(t)))
                t = nanos(); li1.updated(ptS, size / 2, 0, "z"); row.put("lineindex_updated_ms", round(ms(t)))
                row.put("lines", li2.count())
                gc(); val m1 = used()
                t = nanos(); val ssb = SpannableStringBuilder(text); row.put("ssb_new_ms", round(ms(t)))
                row.put("ssb_heap_kb", (used() - m1) / 1024)
                t = nanos(); repeat(200) { ssb.replace(size / 2 + it, size / 2 + it, "y") }; row.put("ssb_200_inserts_ms", round(ms(t)))
                t = nanos(); ssb.toString(); row.put("ssb_tostring_ms", round(ms(t)))
                row.put("materializations", PieceTable.materializations - mat0)
                row.put("equal", ssb.toString() == ptS)
            } catch (e: OutOfMemoryError) {
                row.put("error", "OutOfMemoryError")
            }
            rows.put(row)
            gc()
        }
        o.put("sizes", rows)
    }

    /** BUF3: odczyt plików 1 / 4 / ~16 MiB (≤ LargeFileGuard.HARD_CAP): odczyt, edytor (PieceTableEditable bez kopii), indeks linii. */
    private fun largeRead(r: Run, o: JSONObject) {
        val rows = JSONArray()
        val dir = File(r.context.cacheDir, "diag").apply { mkdirs() }
        try {
            for (kb in intArrayOf(1024, 4096, 16000)) {
                r.check()
                val f = File(dir, "big-$kb.txt")
                val line = (GENERIC_SAMPLE.lines().first() + "\n").toByteArray()
                val row = JSONObject().put("kb", kb)
                try {
                    var t = nanos()
                    f.outputStream().buffered().use { out -> var n = 0L; while (n + line.size <= kb * 1024L) { out.write(line); n += line.size } }
                    row.put("write_ms", round(ms(t)))
                    gc(); val m0 = used()
                    t = nanos()
                    val seq = f.inputStream().use { LargeFileGuard.readSequence(r.context, it, f.length(), "UTF-8") }
                    row.put("read_ms", round(ms(t))).put("chars", seq.length).put("heap_kb", (used() - m0) / 1024)
                    t = nanos(); val pt = PieceTable.of(seq); row.put("piecetable_of_ms", round(ms(t)))
                    t = nanos(); val pte = com.code.ide.compat.PieceTableEditable(pt.frozen()); row.put("editable_ms", round(ms(t)))
                        .put("editable_heap_kb", (used() - m0) / 1024)
                    t = nanos(); val li = LineIndex.of(pte); row.put("lineindex_ms", round(ms(t))).put("lines", li.count())
                    t = nanos(); pte.insert(pte.length / 2, "x"); row.put("insert_mid_ms", round(ms(t)))
                } catch (e: Exception) {
                    row.put("error", e.toString())
                }
                rows.put(row)
                f.delete()
            }
        } finally {
            dir.deleteRecursively()
        }
        o.put("files", rows)
    }

    private fun predict(o: JSONObject) {
        val rows = JSONArray(); var ok = 0
        for ((mode, text) in SAMPLES) {
            val g = PredictContext.guess(text) { ModeProvider.instance.getMode(it) != null }
            if (g == mode) ok++
            rows.put(JSONObject().put("expected", mode).put("guessed", g))
        }
        o.put("cases", rows).put("ok", ok).put("total", SAMPLES.size)
    }

    private fun symbols(r: Run, o: JSONObject) {
        val rows = JSONObject()
        for ((mode, text) in SAMPLES) rows.put(mode, JSONArray(Symbols.find(mode, text).map { "${it.kind} ${it.name}:${it.line + 1}" }))
        o.put("samples", rows)
        val big = (SAMPLES["kotlin"]!! + "\n").repeat(20_000)
        val t = nanos(); val n = Symbols.find("kotlin", big) { r.cancelled.get() }.size
        o.put("kotlin_large_chars", big.length).put("kotlin_large_symbols", n).put("kotlin_large_ms", round(ms(t)))
    }

    private fun custom(c: Context, o: JSONObject) {
        val list = CustomModes.list(c)
        val rows = JSONArray()
        for (e in list) {
            val f = File(CustomModes.dir(c), "${e.name}.xml")
            val check = if (f.isFile) CustomModes.validate(f.readBytes()) else null
            rows.put(JSONObject().put("name", e.name).put("glob", e.glob).put("file", f.isFile)
                .put("errors", JSONArray(check?.errors ?: listOf("missing"))).put("registered", ModeProvider.instance.getMode(e.name) != null)
                .put("by_name", run {   // dopasowanie po nazwie pliku i kolorowanie próbki (jak przy otwarciu bez wymuszania)
                    val ext = Regex("""\*\.([A-Za-z0-9_]+)""").find(e.glob)?.groupValues?.get(1) ?: e.name
                    val m = ModeProvider.instance.getModeForFile("example.$ext", "")
                    JSONObject().put("file", "example.$ext").put("mode", m?.getName() ?: JSONObject.NULL)
                        .put("marker", try { m?.getTokenMarker(c) != null } catch (t: Throwable) { t.toString() })
                }))
        }
        // walidator na wzorcach (bez zapisu)
        val good = """<?xml version="1.0"?><MODE><RULES><SEQ TYPE="OPERATOR">=</SEQ><SEQ_REGEXP TYPE="DIGIT">\d+</SEQ_REGEXP></RULES></MODE>"""
        val bad = """<MODE><RULES><SEQ_REGEXP TYPE="DIGIT">(</SEQ_REGEXP></RULES></MODE>"""
        o.put("modes", rows).put("validator_good_ok", CustomModes.validate(good.toByteArray()).ok)
            .put("validator_bad_rejected", !CustomModes.validate(bad.toByteArray()).ok)
            .put("validator_not_xml_rejected", !CustomModes.validate("{}".toByteArray()).ok)
    }

    private fun fonts(c: Context, o: JSONObject) {
        o.put("user_fonts", com.code.ide.util.CustomFonts.list(c).size)
            .put("builtin_fonts", JSONArray(com.code.ide.util.FontUtils.builtinNames(c).toList()))
            .put("gms_font_provider_used", false)   // ANL1: UI bez Google Fonts (czcionki z APK / użytkownika)
    }

    // --- pomocnicze -----------------------------------------------------------------------------------------

    private const val K = 1024
    private const val MB = 1024L * 1024
    private fun nanos() = System.nanoTime()
    private fun ms(t0: Long) = (System.nanoTime() - t0) / 1e6
    private fun round(v: Double) = Math.round(v * 100) / 100.0
    private fun used() = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }
    private fun gc() { Runtime.getRuntime().gc(); try { Thread.sleep(50) } catch (_: InterruptedException) {} }

    private const val GENERIC_SAMPLE = """function compute(value, other) { // comment with "quotes" and 'single'
    const result = value * 42 + other.length; /* block */ return result > 0x1F ? "yes" : 'no';
}"""

    /** Próbki trybów (PredictContext, symbole, kolorowanie). Klucz = nazwa trybu z katalogu. */
    val SAMPLES: Map<String, String> = linkedMapOf(
        "kotlin" to """package demo

import kotlin.math.max

data class Point(val x: Int, val y: Int)

class Shape(private val points: List<Point>) {
    fun area(): Double { var s = 0.0; for (i in points.indices) { s += points[i].x * 1.5 }; return s }
    companion object { const val LIMIT = 0x10; fun of(vararg p: Point) = Shape(p.toList()) }
}

fun main() { val s = Shape.of(Point(1, 2)); println("area=${'$'}{s.area()} max=${'$'}{max(1, 2)}") }""",
        "java" to """package demo;

import java.util.List;

public class Shape implements Comparable<Shape> {
    private final List<Integer> points;
    public Shape(List<Integer> points) { this.points = points; }
    @Override public int compareTo(Shape o) { return Integer.compare(points.size(), o.points.size()); }
    public static void main(String[] args) { System.out.println("shape " + 42 + 'c'); }
}""",
        "python" to """import os
from typing import List

class Shape:
    def __init__(self, points: List[int]) -> None:
        self.points = points  # comment

    async def area(self) -> float:
        return sum(p * 1.5 for p in self.points)

def main():
    print(f"area {Shape([1, 2]).points!r}", os.sep)
""",
        "javascript" to """import { readFile } from 'fs';

export class Shape {
  constructor(points) { this.points = points; }
  area() { return this.points.reduce((a, b) => a + b, 0); }
}

const parse = (text) => JSON.parse(text);
function main() { console.log(`area ${'$'}{new Shape([1, 2]).area()}`); }
""",
        "typescript" to """interface Point { x: number; y: number }
type Id = string | number;

export class Shape<T extends Point> {
  constructor(private readonly points: T[]) {}
  area(): number { return this.points.length * 1.5; }
}

export const make = async (p: Point[]): Promise<Shape<Point>> => new Shape(p);
""",
        "php" to """<?php
namespace App;

final class Shape {
    public function __construct(private array ${'$'}points) {}
    public function area(): float { return array_sum(${'$'}this->points) * 1.5; }
}

function main(): void { echo "area " . (new Shape([1, 2]))->area(); }
""",
        "html" to """<!DOCTYPE html>
<html lang="pl">
<head><meta charset="utf-8"><title>Demo</title><style>body { color: #333; }</style></head>
<body>
<h1>Nagłówek</h1>
<section id="intro"><p class="lead">Tekst <a href="#x">link</a></p></section>
<h2>Sekcja</h2>
<script>function hello() { return 1; }</script>
</body>
</html>""",
        "css" to """:root { --main: #1e88e5; }
body { margin: 0; font: 14px/1.4 sans-serif; }
@media (max-width: 600px) {
  .card > h2::before { content: "»"; color: var(--main); }
}
#app .button:hover { transform: scale(1.05); }""",
        "markdown" to """# Tytuł

Akapit z **pogrubieniem** i `kodem`.

## Sekcja

- lista
- [link](https://example.com)

```kotlin
val x = 1
```

### Podsekcja""",
        "json" to """{
  "name": "demo",
  "version": "1.0.0",
  "items": [1, 2.5, true, null, {"nested": "value"}]
}""",
        "xml" to """<?xml version="1.0" encoding="utf-8"?>
<resources xmlns:tools="http://schemas.android.com/tools">
    <string name="app_name">Demo</string>
    <color name="accent">#FF1E88E5</color>
    <!-- comment -->
</resources>""",
        "sql" to """CREATE TABLE IF NOT EXISTS users (id INTEGER PRIMARY KEY, name TEXT NOT NULL);
CREATE VIEW active_users AS SELECT id, name FROM users WHERE name <> '';
SELECT u.name, COUNT(*) FROM users u JOIN orders o ON o.user_id = u.id GROUP BY u.name HAVING COUNT(*) > 2;""",
        "c++" to """#include <vector>
#define LIMIT 16

namespace demo {
class Shape {
public:
    explicit Shape(std::vector<int> p) : points(std::move(p)) {}
    double area() const { return points.size() * 1.5; }
private:
    std::vector<int> points;
};
}

int main(int argc, char** argv) { return demo::Shape({1, 2}).area() > LIMIT; }""",
        "shellscript" to """#!/bin/bash
set -euo pipefail

build() {
  local out="${'$'}{1:-out}"
  echo "building ${'$'}out" && mkdir -p "${'$'}out"
}

function clean { rm -rf ./out; }
build "${'$'}@"
""",
    )
}
