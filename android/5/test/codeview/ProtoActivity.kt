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
import com.code.ide.document.Document
import com.code.ide.editor.CodeView
import com.code.ide.editor.text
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
        Thread.setDefaultUncaughtExceptionHandler { _, e -> synchronized(report) { saved.writeText("$report\nWYJĄTEK $e\n" + e.stackTrace.take(12).joinToString("\n")) }; android.os.Process.killProcess(android.os.Process.myPid()) }
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        out = TextView(this).apply { textSize = 11f; typeface = Typeface.MONOSPACE; setTextColor(-1); setPadding(16, 8, 16, 8); setTextIsSelectable(true) }
        box = FrameLayout(this)
        var buttons = LinearLayout(this)
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(buttons) }
        fun button(name: String, f: () -> Unit) = buttons.addView(Button(this).apply { text = name; textSize = 11f; isAllCaps = false; setOnClickListener { f() } }, LinearLayout.LayoutParams(0, -2, 1f))
        button("Pomiary") { report.clear(); thread { try { all() } catch (e: Throwable) { say("BŁĄD $e\n" + e.stackTrace.take(6).joinToString("\n")) } } }
        button("Stare pole") { thread { old(1); old(2); old(5) } }
        button("Test pisania") { report.clear(); thread { try { typing() } catch (e: Throwable) { say("BŁĄD $e\n" + e.stackTrace.take(8).joinToString("\n")) } } }
        button("Cofnij") { shown?.command(android.R.id.undo) }
        button("Ponów") { shown?.command(android.R.id.redo) }
        buttons = LinearLayout(this); panel.addView(buttons)
        button("mały plik") { thread { val t = read(file("kod10.js")).subSequence(0, 6000).toString(); val i = LineIndex.of(t); ui { show(t, i, true) } } }
        button("10 MB") { open("kod10.js", false) }
        button("zawijanie") { open("kod10.js", true) }
        button("1 linia") { open("min5.js", false) }
        button("1 linia, zaw.") { open("min5.js", true) }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setBackgroundColor(0xFF1A1B26.toInt())
            addView(panel)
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


    private var shown: CodeView? = null
    private var doc: Document? = null

    private fun show(text: CharSequence, index: LineIndex, wrap: Boolean): CodeView {
        val v = CodeView(this)
        v.paint.typeface = Typeface.MONOSPACE
        v.setTextSizePx(14 * resources.displayMetrics.scaledDensity)
        v.tabSize = 4
        val d = Document(this).apply { setText(text) }; doc = d
        v.setWrap(wrap); v.setText(text)
        if (ModeProvider.instance.getModes().isEmpty()) Theme.loadModeCatalog(this)
        v.colorize(ModeProvider.instance.getMode("javascript")!!.getTokenMarker(this), Theme.app(this))
        val at = index.start(if (index.count() > 5) 5 else 0)
        v.showProblems(listOf(com.code.ide.tools.Problem(minOf(at + 8, text.length), minOf(at + 60, text.length), true, "", null)))
        var own = false
        v.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { if (!own) d.textChanged(a, v.removed, v.added) }
        })
        v.history = { again ->
            if (if (again) d.canRedo() else d.canUndo()) {
                own = true
                v.replay(if (again) d.redo().map { Triple(it.getStart(), it.getStart() + it.getOldText().length, it.getNewText()) }
                    else d.undo().map { Triple(it.getStart(), it.getStart() + it.getNewText().length, it.getOldText()) }, d.getSelectionStart())
                own = false
            }
        }
        shown = v
        box.removeAllViews(); box.addView(v)
        return v
    }

    private fun open(name: String, wrap: Boolean) = thread { val t = read(file(name)); val i = LineIndex.of(t); ui { show(t, i, wrap) } }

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
        say("  pierwsza klatka: ${ms(frame { v = show(text, index, wrap) })}")
        Thread.sleep(300)
        val last = index.count() - 1
        if (last > 0) {
            say("  skok: środek ${ms(frame { v.scrollToLine(last / 2) })}, koniec ${ms(frame { v.scrollToLine(last) })}")
            ui { v.scrollToLine(last / 3) }; Thread.sleep(200)
        }
        if (last > 0 || wrap) { scroll(v, 40, 180, "wolno"); scroll(v, 400, 180, "szybko"); scroll(v, -400, 120, "w górę") }
        ui { v.scrollToLine(last) }
        // pisanie w środku pliku
        val edit = ArrayList<Long>(); val line = ArrayList<Long>(); val draw = ArrayList<Long>()
        var at = main<Int> { it(v.index.start(last / 2) + minOf(4, v.index.length(last / 2))) }
        for (i in 0 until 60) {
            val s = if (i % 10 == 9) "\n" else "x"
            frame { val a = System.nanoTime(); v.text.replace(at, at, s); (if (s == "x") edit else line) += System.nanoTime() - a; v.scrollToLine(v.index.lineForOffset(at)) }
            draw += v.drawNs; at++
        }
        ui { v.text.replace(at, at, "\"") }
        say("  znak w środku p95 ${ms(edit.p(.95))}, nowa linia p95 ${ms(line.p(.95))}, rysowanie p95 ${ms(draw.p(.95))}")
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

    // --- pisanie ---

    private fun dump(i: LineIndex) = (0 until i.count()).joinToString { "${i.start(it)}/${i.length(it)}/${i.tabs(it)}" } + " " + i.textLength()

    /** Polecenia klawiatury ekranowej i sprzętowej, schowek i cofanie na widoku; tekst porównywany z prostym modelem, indeks z policzonym od nowa. */
    private fun typing() {
        ui { result() }
        var bad = 0; var count = 0
        fun ok(name: String, got: Any?, want: Any?) { count++; if (got != want) { bad++; say("BŁĄD $name: jest [$got], ma być [$want]") } }
        fun state(v: CodeView) = v.text.toString().let { t -> val a = minOf(v.selStart, v.selEnd); val b = maxOf(v.selStart, v.selEnd); t.substring(0, a) + (if (a == b) "|" else "<" + t.substring(a, b) + ">") + t.substring(b) }
        fun key(v: CodeView, code: Int, meta: Int = 0) { val t = android.os.SystemClock.uptimeMillis(); v.dispatchKeyEvent(android.view.KeyEvent(t, t, 0, code, 0, meta)); v.dispatchKeyEvent(android.view.KeyEvent(t, t, 1, code, 0, meta)) }
        val K = android.view.KeyEvent.KEYCODE_A; val shift = 0x41; val ctrl = 0x3000
        fun case(name: String, text: String, a: Int, b: Int, want: String, f: (CodeView, android.view.inputmethod.InputConnection) -> Unit) {
            val got = main<String> { end ->
                val v = show(text, LineIndex.of(text), true); v.requestFocus(); v.select(a, b)
                box.post { val ic = v.onCreateInputConnection(android.view.inputmethod.EditorInfo())!!; f(v, ic); val s = state(v); v.command(android.R.id.undo).let { while (doc!!.canUndo()) v.command(android.R.id.undo) }
                    end(if (v.text.toString() != text) "$s; po cofnięciu ${v.text}" else s) }
            }
            ok(name, got, want)
        }
        case("commitText", "ab", 1, 1, "axy|b") { _, c -> c.commitText("xy", 1) }
        case("zamiana zaznaczenia", "abcd", 1, 3, "aż|d") { _, c -> c.commitText("ż", 1) }
        case("kompozycja", "a b", 2, 2, "a słowo |b") { _, c -> c.setComposingText("sl", 1); c.setComposingText("sło", 1); c.setComposingText("słowo", 1); c.commitText("słowo ", 1) }
        case("podpowiedź zamienia słowo", "ala ma", 6, 6, "ala mama|") { _, c -> c.setComposingRegion(4, 6); c.commitText("mama", 1) }
        case("porzucona kompozycja", "", 0, 0, "abc|") { _, c -> c.setComposingText("abc", 1); c.finishComposingText() }
        case("kasowanie obok", "abcd", 2, 2, "a|d") { _, c -> c.deleteSurroundingText(1, 1) }
        case("Backspace na emoji", "a👍🏽b", 5, 5, "a|b") { v, _ -> key(v, 67) }
        case("Backspace scala linie", "ab\n\ncd", 4, 4, "ab\n|cd") { v, _ -> key(v, 67) }
        case("Delete", "abc", 1, 1, "a|c") { v, _ -> key(v, 112) }
        case("Enter", "ab", 1, 1, "a\n|b") { v, _ -> key(v, 66) }
        case("Enter na końcu", "ab", 2, 2, "ab\n|") { v, _ -> key(v, 66) }
        case("litery", "", 0, 0, "aA|") { v, _ -> key(v, K); key(v, K, shift) }
        case("Tab", "ab", 1, 1, "a\t|b") { v, _ -> key(v, 61) }
        case("strzałki", "ab\ncd", 1, 1, "ab\nc|d") { v, _ -> key(v, 20) }
        case("w lewo przez emoji", "a👍🏽b", 5, 5, "a|👍🏽b") { v, _ -> key(v, 21) }
        case("w prawo do nowej linii", "ab\ncd", 2, 2, "ab\n|cd") { v, _ -> key(v, 22) }
        case("kolumna wraca", "abcd\n\nabcd", 3, 3, "abcd\n\nabc|d") { v, _ -> key(v, 20); key(v, 20) }
        case("w dół z ostatniej linii", "ab\ncd", 4, 4, "ab\ncd|") { v, _ -> key(v, 20) }
        case("Shift+strzałka", "abcd", 1, 1, "a<bc>d") { v, _ -> key(v, 22, shift); key(v, 22, shift) }
        case("Ctrl+strzałka", "foo bar(x)", 0, 0, "foo bar|(x)") { v, _ -> key(v, 22, ctrl); key(v, 22, ctrl) }
        case("Home, Home", "  ab", 4, 4, "|  ab") { v, _ -> key(v, 122); key(v, 122) }
        case("End", "ab\ncd", 0, 0, "ab|\ncd") { v, _ -> key(v, 123) }
        case("wytnij i wklej", "abcd", 1, 3, "adbc|") { v, _ -> key(v, 52, ctrl); v.select(2, 2); key(v, 50, ctrl) }
        case("zaznacz wszystko i pisz", "ab\ncd", 0, 0, "x|") { v, c -> c.performContextMenuAction(android.R.id.selectAll); c.commitText("x", 1) }
        case("usuń wszystko", "ab\ncd", 0, 0, "|") { v, _ -> v.command(android.R.id.selectAll); key(v, 67) }
        case("cofnij i ponów", "a", 1, 1, "ab|") { v, c -> c.commitText("b", 1); v.command(android.R.id.undo); v.command(android.R.id.redo) }
        case("ruch IME w trakcie", "abcd", 0, 0, "ab|cd") { _, c -> c.beginBatchEdit(); c.setSelection(4, 4); c.setSelection(2, 2); c.endBatchEdit() }
        case("okna tekstu", "abcd", 2, 2, "abcd|") { v, c -> val s = "${c.getTextBeforeCursor(9, 0)}/${c.getTextAfterCursor(9, 0)}/${c.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)?.text}/${c.getSurroundingText(1, 1, 0)?.text}"
            if (s != "ab/cd/abcd/bc") v.type(s) else v.select(4, 4) }
        say("polecenia: ${count - bad} z $count dobrze")

        // losowo: te same zmiany na widoku i na StringBuilder, z zawijaniem i bez, także linia dłuższa niż LONG
        getSharedPreferences(com.code.ide.emmet.EmmetSnippets.PREFS, 0).edit().putBoolean("pairs", false).commit()   // model nie domyka par
        val rnd = java.util.Random(5); val parts = listOf("a", "żó ", "\n", "\n\n", "\t", "👍", "{", "\"x\"", "długie słowo ")
        for (wrap in listOf(false, true)) {
            val m = StringBuilder((0 until 400).joinToString("") { parts[rnd.nextInt(parts.size)] } + "\n" + "ab ".repeat(1500) + "\nkoniec")
            val first = m.toString(); var fail: String? = null
            lateinit var v: CodeView; lateinit var c: android.view.inputmethod.InputConnection
            main<Int> { end -> v = show(first, LineIndex.of(first), wrap); v.requestFocus(); box.post { c = v.onCreateInputConnection(android.view.inputmethod.EditorInfo())!!; end(0) } }
            for (step in 0 until 40) {
                frame { for (i in 0 until 15) if (fail == null) {
                    val a = rnd.nextInt(m.length + 1); val b = minOf(m.length, a + if (rnd.nextInt(3) == 0) rnd.nextInt(30) else 0); val s = parts[rnd.nextInt(parts.size)]
                    val how = rnd.nextInt(4)
                    when (how) { 0 -> v.text.replace(a, b, s); 1 -> { c.setSelection(a, b); c.commitText(s, 1) }; 2 -> { v.select(b, a); v.type(s) }; else -> { c.setSelection(a, b); c.setComposingText(s, 1); c.finishComposingText() } }
                    m.replace(a, b, s)
                    if (v.text.toString() != m.toString()) fail = "tekst, krok $step/$i sposób $how [$a,$b) „$s”"
                    else if (dump(v.index) != dump(LineIndex.of(m.toString()))) fail = "indeks, krok $step/$i"
                    else { // punkt na ekranie wskazuje z powrotem ten sam znak (poza środkiem emoji)
                        val o = rnd.nextInt(m.length + 1); v.reveal(o); val p = FloatArray(2); v.spot(o, p)
                        val back = v.offsetAt(p[0] + 0.1f, p[1] + 2); val q = FloatArray(2); v.spot(back, q)
                        if (p[1] < 0 || p[1] + v.rowHeight > v.height) fail = "reveal $o: y=${p[1]} z ${v.height}"
                        else if (Math.abs(p[0] - q[0]) > 1.5f || p[1] != q[1]) fail = "miejsce $o wraca jako $back (${p[0]},${p[1]}) (${q[0]},${q[1]})"
                    }
                } }
                if (fail != null) break
            }
            val undone = main<String> { end -> while (doc!!.canUndo()) v.command(android.R.id.undo); end(v.text.toString()) }
            if (fail != null) bad++
            say("losowe zmiany${if (wrap) ", zawijanie" else ""}: ${fail ?: "600 zgodnych"}; cofanie do 100 kroków zgodne z indeksem: ${main<Boolean> { it(dump(v.index) == dump(LineIndex.of(undone))) }}")
        }
        // całe 10 MB: czas głównego wątku na każde polecenie
        for (name in listOf("kod10.js", "min5.js")) {
            val t = read(file(name)); val i = LineIndex.of(t); val size = t.length
            lateinit var v: CodeView
            main<Int> { end -> v = show(t, i, true); v.requestFocus(); box.post { end(0) } }
            Thread.sleep(1500)
            fun time(what: String, f: () -> Unit): String { var ms = 0L; frame { val a = System.nanoTime(); f(); ms = (System.nanoTime() - a) / 1_000_000 }; return "$what $ms" }
            val line = mutableListOf<String>()
            line += time("litera") { v.select(size / 2, size / 2); v.type("x") }
            line += time("koniec") { v.select(size, size) }
            line += time("w górę") { key(v, 19) }
            line += time("kopiuj całość") { v.command(android.R.id.selectAll); v.command(android.R.id.copy) }
            for ((what, want, f) in listOf<Triple<String, Int, () -> Unit>>(Triple("usuń całość", 0) { v.type("") }, Triple("wklej", size + 1) { v.command(android.R.id.paste) },
                Triple("cofnij", 0) { v.command(android.R.id.undo) }, Triple("cofnij", size + 1) { v.command(android.R.id.undo) }, Triple("cofnij", size) { v.command(android.R.id.undo) })) {
                line += time(what, f); ok("$name, $what", main<Int> { it(v.text.length) }, want)
            }
            ok("$name: treść jak na początku", main<Boolean> { it((0 until size).all { k -> v.text[k] == t[k] } && LineIndex.of(t).let { w -> w.count() == v.index.count() && (0 until w.count()).all { k -> w.start(k) == v.index.start(k) } }) }, true)
            say("$name, ms: " + line.joinToString(", ") + "; pamięć ${heap()}")
        }
        say("KONIEC, błędy: $bad"); ui { result() }
    }

    private fun all() {
        ui { result() }
        say("${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}, ${display?.refreshRate?.toInt()} Hz, sterta ${Runtime.getRuntime().maxMemory() shr 20} MB (czasy w ms)")
        empty()
        view("kod10.js", false); view("kod10.js", true); view("min5.js", false); view("min5.js", true)
        say("KONIEC"); ui { result() }
    }
}
