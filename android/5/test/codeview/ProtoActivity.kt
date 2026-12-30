package com.code.ide.proto

import android.app.Activity
import android.graphics.Typeface
import android.os.Bundle
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.code.ide.compat.ChunkedCharSequence
import com.code.ide.compat.LineIndex
import com.code.ide.compat.PieceTableEditable
import com.code.ide.compat.PieceTableFactory
import com.code.ide.editor.CodeView
import com.code.ide.editor.LineColors
import com.code.ide.syntax.ModeProvider
import com.code.ide.theme.Theme
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/** Pomiary prototypu [CodeView]: wczytanie, pierwsza klatka, skok, przewijanie, edycja, pamięć; dla porównania pole EditText. */
class ProtoActivity : Activity() {
    private lateinit var box: FrameLayout
    private lateinit var out: TextView
    private val report = StringBuilder()
    private val saved by lazy { File(filesDir, "report.txt") }

    private fun ui(f: () -> Unit) = runOnUiThread(f)
    private fun say(s: String) { android.util.Log.i("CodeView", s); synchronized(report) { report.append(s).append('\n'); saved.writeText(report.toString()) }; ui { out.text = report } }
    private fun ms(ns: Long) = "%.1f".format(java.util.Locale.US, ns / 1e6)
    private fun List<Long>.p(q: Double) = sorted().let { if (it.isEmpty()) 0L else it[((it.size - 1) * q).toInt()] }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        out = TextView(this).apply { textSize = 11f; typeface = Typeface.MONOSPACE; setTextColor(-1); setPadding(16, 8, 16, 8); setTextIsSelectable(true) }
        box = FrameLayout(this)
        val buttons = LinearLayout(this)
        fun button(name: String, f: () -> Unit) = buttons.addView(Button(this).apply { text = name; textSize = 11f; isAllCaps = false; setOnClickListener { f() } }, LinearLayout.LayoutParams(0, -2, 1f))
        button("Pomiary") { report.clear(); thread { try { all() } catch (e: Throwable) { say("BŁĄD $e\n" + e.stackTrace.take(6).joinToString("\n")) } } }
        button("Stare pole") { thread { old(1); old(2); old(5) } }
        button("10 MB") { open("kod10.js", false) }
        button("zawijanie") { open("kod10.js", true) }
        button("1 linia") { open("min5.js", false) }
        button("1 linia, zaw.") { open("min5.js", true) }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setBackgroundColor(0xFF1A1B26.toInt())
            addView(buttons)
            addView(box, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        if (saved.exists()) {   // poprzednie uruchomienie przerwane: raport i przyczyna z systemu
            report.append(saved.readText()); out.text = report
            getSystemService(android.app.ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 1).firstOrNull()?.let {
                val why = when (it.reason) { android.app.ApplicationExitInfo.REASON_ANR -> "ANR"; android.app.ApplicationExitInfo.REASON_CRASH -> "wyjątek"; android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "brak pamięci"; else -> "kod ${it.reason}" }
                say("-- poprzednie zamknięcie: $why, ${it.description}")
            }
        }
        result()
    }

    private fun result() { box.removeAllViews(); (out.parent as? android.view.ViewGroup)?.removeAllViews(); box.addView(ScrollView(this).apply { addView(out) }) }

    // --- pliki ---

    private fun file(name: String): File {
        val f = File(cacheDir, name); if (f.length() > 0) return f
        val size = name.filter { it.isDigit() }.toInt() * 1024 * 1024L
        val sample = listOf("/** Opis funkcji {n} */", "export function item{n}(list, value = {n}) {", "    const text = `row \${value}`; // komentarz", "",
            "    if (list.length > {n} && value !== null) {", "\treturn list.map(x => x.name + \"żółw {n}\").join(', ');", "    }", "    return /ab+c/g.test(text) ? 0x1F : {n}.5;", "}", "")
        f.bufferedWriter().use { w ->
            var n = 0; var done = 0L
            while (done < size) { val s = sample[n % 10].replace("{n}", (n / 10).toString()); w.write(s); if (name.startsWith("min")) w.write(" ") else w.write("\n"); done += s.length + 1; n++ }
        }
        return f
    }

    private fun read(f: File): ChunkedCharSequence {
        val out = ChunkedCharSequence.Builder(); val buf = CharArray(8192)
        InputStreamReader(f.inputStream(), "UTF-8").use { r -> while (true) { val n = r.read(buf); if (n < 0) break; out.append(buf, 0, n) } }
        return out.build()
    }

    private fun painter(v: CodeView, text: CharSequence, index: LineIndex): LineColors {
        if (ModeProvider.instance.getModes().isEmpty()) Theme.loadModeCatalog(this)
        val theme = Theme.app(this)
        return LineColors(ModeProvider.instance.getMode("javascript")!!.getTokenMarker(this)!!, text, index,
            { theme.getStyleForToken(it)?.getForeground() }) { a, b -> ui { colored = System.nanoTime(); v.recolored(a, b) } }
    }
    @Volatile private var colored = 0L

    private fun show(text: CharSequence, index: LineIndex, wrap: Boolean): CodeView {
        val v = CodeView(this)
        v.paint.typeface = Typeface.MONOSPACE
        v.setTextSizePx(14 * resources.displayMetrics.scaledDensity)
        v.tabSize = 4
        v.setContent(text, index, painter(v, text, index)); v.setWrap(wrap)
        val at = index.start(if (index.count() > 5) 5 else 0)
        v.marks = listOf(CodeView.Mark(at + 8, at + 60, 0xFFF7768E.toInt()))
        box.removeAllViews(); box.addView(v)
        return v
    }

    private fun open(name: String, wrap: Boolean) = thread { val t = read(file(name)); val i = LineIndex.of(t); ui { show(PieceTableEditable(t), i, wrap) } }

    // --- pomiary ---

    private fun <T> main(f: ((T) -> Unit) -> Unit): T {
        val q = java.util.concurrent.SynchronousQueue<Any>()
        ui { f { r -> thread { q.put(r as Any) } } }
        @Suppress("UNCHECKED_CAST") return q.take() as T
    }

    /** Czas od [f] do narysowania klatki. */
    private fun frame(f: () -> Unit): Long = main { end ->
        val t = System.nanoTime(); f()
        window.decorView.viewTreeObserver.let { box.invalidate() }
        Choreographer.getInstance().postFrameCallback { box.post { end(System.nanoTime() - t) } }
    }

    /** Ta sama pętla z widokiem, który rysuje jeden prostokąt: tyle kosztuje klatka na tym urządzeniu bez edytora. */
    private fun empty() {
        class Dot : View(this) {
            var at = 0f; private val p = android.graphics.Paint().apply { color = -1 }
            override fun onDraw(c: android.graphics.Canvas) { at = (at + 9) % maxOf(1, height); c.drawRect(0f, at, 50f, at + 50, p) }
        }
        val v = Dot()
        ui { box.removeAllViews(); box.addView(v) }; Thread.sleep(300)
        say("odniesienie, pusty widok: klatka ${frames(120) { v.invalidate() }}")
    }

    private fun frames(count: Int, step: () -> Unit): String {
        val total = ArrayList<Long>(); val cpu = ArrayList<Long>()
        val l = Window.OnFrameMetricsAvailableListener { _, m, _ ->
            total += m.getMetric(android.view.FrameMetrics.TOTAL_DURATION)
            cpu += longArrayOf(1, 2, 3, 4).sumOf { m.getMetric(it.toInt()) }   // wejście, animacja, układ, rysowanie: praca wątku interfejsu
        }
        val worker = android.os.HandlerThread("metrics").apply { start() }
        window.addOnFrameMetricsAvailableListener(l, android.os.Handler(worker.looper))
        main<Int> { end ->
            var n = 0
            Choreographer.getInstance().postFrameCallback(object : Choreographer.FrameCallback {
                override fun doFrame(t: Long) { if (n++ == count) end(0) else { step(); Choreographer.getInstance().postFrameCallback(this) } }
            })
        }
        Thread.sleep(100); window.removeOnFrameMetricsAvailableListener(l); worker.quit()
        return "p50 ${ms(total.p(.5))} p95 ${ms(total.p(.95))}, w tym wątek interfejsu p95 ${ms(cpu.p(.95))}"
    }

    private fun scroll(v: CodeView, step: Long, frames: Int, name: String) {
        val draw = ArrayList<Long>()
        val f = frames(frames) { draw += v.drawNs; v.scrollBy(0, step) }
        say("  $name: rysowanie p50 ${ms(draw.p(.5))} p95 ${ms(draw.p(.95))}; klatka $f")
    }

    private fun heap(): String { System.gc(); Thread.sleep(200); System.gc(); val r = Runtime.getRuntime(); return "${(r.totalMemory() - r.freeMemory()) shr 20} MB" }

    private fun view(name: String, wrap: Boolean) {
        val f = file(name); val t0 = System.nanoTime()
        val text = read(f); val t1 = System.nanoTime(); val index = LineIndex.of(text); val t2 = System.nanoTime()
        say("== $name ${f.length() shr 20} MB, linii ${index.count()}${if (wrap) ", zawijanie" else ""}")
        say("  w tle: odczyt ${ms(t1 - t0)}, indeks ${ms(t2 - t1)}")
        lateinit var v: CodeView
        say("  pierwsza klatka: ${ms(frame { v = show(PieceTableEditable(text), index, wrap) })}")
        Thread.sleep(300)
        val last = index.count() - 1
        if (last > 0) {
            say("  skok: środek ${ms(frame { v.scrollToLine(last / 2) })}, koniec ${ms(frame { v.scrollToLine(last) })}")
            ui { v.scrollToLine(last / 3) }; Thread.sleep(200)
        }
        if (last > 0 || wrap) { scroll(v, 40, 180, "wolno"); scroll(v, 400, 180, "szybko"); scroll(v, -400, 120, "w górę") }
        val jump = System.nanoTime(); ui { v.scrollToLine(last) }
        while (System.nanoTime() - maxOf(colored, jump) < 3_000_000_000L) Thread.sleep(50)
        say("  kolory po skoku na koniec gotowe po ${ms(maxOf(0, colored - jump))}; pamięć ${heap()}")
        // pisanie w środku pliku
        val edit = ArrayList<Long>(); val line = ArrayList<Long>(); val draw = ArrayList<Long>()
        var at = main<Int> { it(v.index.start(last / 2) + minOf(4, v.index.length(last / 2))) }
        for (i in 0 until 60) {
            val s = if (i % 10 == 9) "\n" else "x"
            frame { val a = System.nanoTime(); v.replace(at, at, s); (if (s == "x") edit else line) += System.nanoTime() - a; v.scrollToLine(v.index.lineForOffset(at)) }
            draw += v.drawNs; at++
        }
        colored = 0; val e0 = System.nanoTime(); ui { v.replace(at, at, "\"") }
        while (colored == 0L && System.nanoTime() - e0 < 5_000_000_000L) Thread.sleep(5)
        say("  znak w środku p95 ${ms(edit.p(.95))}, nowa linia p95 ${ms(line.p(.95))}, rysowanie p95 ${ms(draw.p(.95))}, kolory po ${ms(colored - e0)}")
    }

    private fun old(mb: Int) {
        val text = read(file("kod$mb.js"))
        say("== obecne pole EditText, $mb MB: układanie całości w wątku interfejsu")
        val t = main<Long> { end ->
            box.removeAllViews()
            val e = EditText(this).apply { typeface = Typeface.MONOSPACE; textSize = 14f; PieceTableFactory.install(this) }
            box.addView(ScrollView(this).apply { addView(e) })
            val a = System.nanoTime()
            try { e.setText(text); e.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), 0) }
            catch (x: Throwable) { box.removeAllViews(); say("  padło: ${x.javaClass.simpleName}") }
            end(System.nanoTime() - a)
        }
        say("  stoi:  ${ms(t)}")
        ui { result() }; Thread.sleep(300)
    }

    private fun all() {
        ui { result() }
        say("${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}, ${display?.refreshRate?.toInt()} Hz, sterta ${Runtime.getRuntime().maxMemory() shr 20} MB (czasy w ms)")
        empty()
        view("kod10.js", false); view("kod10.js", true); view("min5.js", false); view("min5.js", true)
        say("KONIEC"); ui { result() }
    }
}
