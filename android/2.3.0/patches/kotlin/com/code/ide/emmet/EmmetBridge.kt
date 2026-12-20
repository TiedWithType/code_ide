package com.code.ide.emmet

import com.code.ide.ui.Ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.Toast
import org.json.JSONObject
import java.util.Locale
import java.util.WeakHashMap
import com.code.ide.editor.EditorAssist
import com.code.ide.textops.LineActions
import com.code.ide.ui.AppUi

/**
 * Emmet offline (oficjalny silnik w WebView, bez interfejsu JS, plików i sieci).
 *
 * 2026.12.12: jeden „ciepły” WebView na aktywność — strona z emmet.js jest ładowana raz
 * (przy pierwszym sprawdzeniu, czy można rozwinąć skrót), kolejne rozwinięcia tylko wywołują JS.
 * Do silnika trafia okno tekstu wokół kursora (≤ 64 Ki znaków przed nim, do końca linii).
 *
 * 2026.12.13: najpierw własne bloki kodu (dowolny język, bez WebView – [CodeBlocks]), potem Emmet;
 * podpowiedzi paska ([EditorAssist]) korzystają z tego samego silnika zamiast drugiego WebView.
 */
object EmmetBridge {
    private const val WINDOW = 0x10000
    private const val MAX_DOCUMENT = 512 * 1024
    private const val SUPPORTED = "|html|xhtml|xml|xsl|svg|php|shtml|rhtml|jsp|gsp|asp|vue|css|scss|sass|stylus|jsx|tsx|javascript|typescript|text|txt||"

    private val active = WeakHashMap<Activity, Request>()
    private val engines = WeakHashMap<Activity, Engine>()
    private var page: String? = null
    private var lifecycleHooked = false

    @JvmStatic
    fun supported(syntax: String?): Boolean =
        SUPPORTED.contains("|" + (syntax ?: "").lowercase(Locale.ROOT) + "|")

    /** Podpowiedzi Emmet na pasku: w JS/TS tylko bloki (skrót Emmet rozwijany klawiszem jak JSX, bez podpowiedzi przy każdym słowie). */
    @JvmStatic
    fun suggests(syntax: String?): Boolean = supported(syntax) && (syntax ?: "").lowercase(Locale.ROOT) !in SCRIPT

    private val SCRIPT = setOf("javascript", "typescript")

    @JvmStatic
    fun canExpand(editor: EditText?, syntax: String?): Boolean {
        if (editor == null) return false
        val start = editor.selectionStart
        val end = editor.selectionEnd
        val position = start >= 0 && end >= 0 && (start != end || start > 0)
        if (!supported(syntax)) return position && EmmetSnippets.blocks(editor.context, syntax).isNotEmpty()
        (editor.context as? Activity)?.let { warm(it) }
        return position
    }

    @JvmStatic
    fun cancel(activity: Activity) {
        EmmetFields.cancel(activity)
        EditorAssist.dismiss(activity)
        active[activity]?.close()
    }

    @JvmStatic
    fun expand(activity: Activity, editor: EditText, syntax: String?, indent: String?) {
        if (!LineActions.writable(editor)) return
        val blocks = EmmetSnippets.blocks(activity, syntax)
        CodeBlocks.expand(editor.text, editor.selectionStart, editor.selectionEnd, blocks, indent ?: "    ")?.let {
            cancel(activity)
            insert(activity, editor, it.start, it.end, it.text, it.fields, it.select, it.mirrors)
            return
        }
        if (!supported(syntax)) { message(activity, if (blocks.isEmpty()) "syntax" else "no_snippet"); return }
        if (!canExpand(editor, syntax)) { message(activity, "empty"); return }
        if (editor.length() > MAX_DOCUMENT) { message(activity, "size"); return }
        cancel(activity)
        val request = Request(activity, editor, syntax ?: "", indent ?: "    ")
        active[activity] = request
        request.start()
    }

    /**
     * Owiń zaznaczenie skrótem Emmet (np. `ul>li*` – każda zaznaczona linia w osobnym `<li>`): okno z polem skrótu
     * (pamięta ostatni), potem rozwinięcie z zaznaczeniem jako tekstem (adapter.js: `wrap`).
     */
    @JvmStatic
    fun wrap(activity: Activity, editor: EditText?, syntax: String?, indent: String?) {
        if (editor == null || !LineActions.writable(editor)) return
        val s = editor.selectionStart
        val e = editor.selectionEnd
        if (s < 0 || s == e) { message(activity, "wrap_selection"); return }
        if (!supported(syntax)) { message(activity, "syntax"); return }
        if (editor.length() > MAX_DOCUMENT) { message(activity, "size"); return }
        warm(activity)
        val prefs = activity.getSharedPreferences(WRAP_PREFS, 0)
        val input = EditText(activity).apply {
            setSingleLine()
            hint = AppUi.text(activity, "emmet_wrap_hint")
            setText(prefs.getString("last", ""))
            selectAll()
        }
        val pad = (20 * activity.resources.displayMetrics.density).toInt()
        val box = android.widget.FrameLayout(activity).apply { setPadding(pad, pad / 2, pad, 0); addView(com.code.ide.ui.AppUi.labeled(input)) }
        var dialog: android.app.AlertDialog? = null
        var busy = false
        fun go() {
            // Enter z klawiatury fizycznej woła onEditorAction dwa razy (KEY_DOWN i KEY_UP) – jedno żądanie naraz.
            if (busy) return
            val abbr = input.text.toString().trim()
            if (abbr.isEmpty() || activity.isFinishing) { dialog?.dismiss(); return }
            busy = true
            input.error = null
            prefs.edit().putString("last", abbr).apply()
            cancel(activity)
            editor.setSelection(minOf(s, editor.length()), minOf(e, editor.length()))
            // błędny skrót: okno zostaje otwarte z komunikatem przy polu, poprawny – okno zamknięte
            val request = Request(activity, editor, syntax ?: "", indent ?: "    ", abbr) { error ->
                busy = false
                if (error == null || dialog?.isShowing != true) { dialog?.dismiss(); editor.requestFocus() }
                else { input.error = text(activity, error); input.requestFocus() }
            }
            active[activity] = request
            request.start()
        }
        input.setOnEditorActionListener { _, _, event ->
            if (event == null || event.action == android.view.KeyEvent.ACTION_UP) go()
            true
        }
        val builder = android.app.AlertDialog.Builder(activity)
            .setTitle(AppUi.text(activity, "emmet_wrap_title"))
            .setView(box)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
        dialog = AppUi.show(builder)
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.setOnClickListener { go() }
        input.requestFocus()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }

    private const val WRAP_PREFS = "emmet_wrap"

    /** Wstawia rozwinięcie jako jedną, odwracalną zmianę i uruchamia pola (pozycje względem [start]). */
    @JvmStatic
    @JvmOverloads
    fun insert(activity: Activity, editor: EditText, start: Int, end: Int, text: String, fields: List<IntArray>, select: IntArray,
               mirrors: List<List<IntArray>> = emptyList()) {
        editor.beginBatchEdit()
        try {
            editor.text.replace(start, end, text)
            editor.setSelection(start + select[0], start + select[1])
            EmmetFields.start(activity, editor, fields.map { intArrayOf(it[0] + start, it[1] + start) },
                mirrors.map { l -> l.map { intArrayOf(it[0] + start, it[1] + start) } })
        } finally {
            editor.endBatchEdit()
        }
    }

    /**
     * Podpowiedzi Emmet dla kursora (wynik JSON z CodeIDEEmmet.suggest albo null). Wołane z paska
     * podpowiedzi; używa ciepłego silnika aktywności.
     */
    @JvmStatic
    fun suggest(activity: Activity, request: JSONObject, done: (String?) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        val e = engine(activity)
        if (e.broken) { drop(activity, e); return }
        e.whenReady {
            val json = request.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
            try { e.view.evaluateJavascript("CodeIDEEmmet.suggest($json)") { done(it) } } catch (x: Exception) { done(null) }
        }
    }

    /**
     * Podgląd rozwinięcia skrótu [abbr] w składni [syntax] z podanymi snippetami (edytor snippetów: jeszcze niezapisanymi).
     * Wynik to JSON z CodeIDEEmmet.expand (ok, text, fields | error) albo null, gdy silnik niedostępny.
     */
    @JvmStatic
    fun preview(activity: Activity, syntax: String, abbr: String, snippets: JSONObject, done: (String?) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        val e = engine(activity)
        if (e.broken) { drop(activity, e); done(null); return }
        e.whenReady {
            try {
                val json = JSONObject().put("text", abbr).put("start", 0).put("end", abbr.length).put("syntax", syntax)
                    .put("indent", "    ").put("lang", Locale.getDefault().language).put("snippets", snippets).toString()
                    .replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
                e.view.evaluateJavascript("CodeIDEEmmet.expand($json)") { done(it) }
            } catch (x: Exception) { done(null) }
        }
    }

    /** Przygotowuje silnik dla aktywności (bez kosztu, jeśli już istnieje). */
    @JvmStatic
    fun warm(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        engine(activity)
    }

    @JvmStatic
    @Synchronized
    fun page(context: Context): String {
        page?.let { return it }
        val script = context.assets.open("emmet/emmet.js").use { it.readBytes() }
            .toString(Charsets.UTF_8).replace("</script", "<\\/script")
        val html = "<!doctype html><html><head><meta charset=\"utf-8\">" +
            "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; script-src 'unsafe-inline'; connect-src 'none'\">" +
            "</head><body><script>" + script + "</script></body></html>"
        page = html
        return html
    }

    /** Początek linii nie dalej niż 64 Ki znaków przed [lo]; bez końca linii – zwykłe okno 64 Ki. */
    @JvmStatic
    fun windowStart(text: CharSequence, lo: Int): Int {
        if (lo <= WINDOW) return 0
        var i = lo - WINDOW
        while (i < lo) {
            if (text[i - 1] == '\n') return i
            i++
        }
        return lo - WINDOW
    }

    /**
     * Stan HTML tuż przed oknem [offset] (tekst odcięty przez okno 64 Ki): `comment` (niezamknięte `<!--`),
     * `script`/`style` (otwarty blok) albo null. Skan wstecz do pierwszego znacznika, komentarze pomijane.
     */
    @JvmStatic
    fun before(text: CharSequence, offset: Int): String? {
        var i = offset - 1
        while (i >= 0) {
            val c = text[i]
            if (c == '>' && i >= 2 && text[i - 1] == '-' && text[i - 2] == '-') {
                // koniec komentarza: przeskocz do jego początku
                var j = i - 3
                while (j >= 0 && !at(text, j, "<!--")) j--
                if (j < 0) return null
                i = j - 1; continue
            }
            if (c == '<') {
                if (at(text, i, "<!--")) return "comment"
                if (tag(text, i, "</script") || tag(text, i, "</style")) return null
                if (tag(text, i, "<script")) return "script"
                if (tag(text, i, "<style")) return "style"
            }
            i--
        }
        return null
    }

    private fun at(text: CharSequence, i: Int, s: String): Boolean {
        if (i + s.length > text.length) return false
        for (k in s.indices) if (text[i + k] != s[k]) return false
        return true
    }

    /** `<script`/`</style` itp. bez rozróżniania wielkości liter, zakończone spacją, `>` albo `/`. */
    private fun tag(text: CharSequence, i: Int, s: String): Boolean {
        if (i + s.length > text.length) return false
        for (k in s.indices) if (text[i + k].lowercaseChar() != s[k]) return false
        val n = i + s.length
        return n == text.length || text[n].isWhitespace() || text[n] == '>' || text[n] == '/'
    }

    /** Koniec bieżącej linii (najwyżej 64 Ki znaków za [hi]). */
    @JvmStatic
    fun windowEnd(text: CharSequence, hi: Int): Int {
        val limit = minOf(text.length, hi + WINDOW)
        var i = hi
        while (i < limit && text[i] != '\n') i++
        return i
    }

    /** Czy edytor nadal zawiera [text] od pozycji [offset]. */
    @JvmStatic
    fun same(editor: EditText, offset: Int, text: String): Boolean {
        if (offset < 0) return false
        val content = editor.text
        val end = offset + text.length
        if (end > content.length) return false
        return text.contentEquals(content.subSequence(offset, end))
    }

    private fun message(context: Context, key: String) {
        text(context, key)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    private fun text(context: Context, key: String): String? {
        val id = context.resources.getIdentifier("emmet_$key", "string", context.packageName)
        return if (id != 0) context.getString(id) else null
    }

    private fun engine(activity: Activity): Engine {
        engines[activity]?.let { if (!it.broken) return it }
        hookLifecycle(activity)
        val engine = Engine(activity)
        engines[activity] = engine
        return engine
    }

    private fun drop(activity: Activity, engine: Engine) {
        if (engines[activity] === engine) engines.remove(activity)
        engine.destroy()
    }

    private fun hookLifecycle(activity: Activity) {
        if (lifecycleHooked) return
        lifecycleHooked = true
        activity.application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityDestroyed(a: Activity) {
                active.remove(a)?.close()
                engines.remove(a)?.destroy()
            }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
        })
    }

    /** Jeden WebView z załadowanym emmet.js; zlecenia czekają, aż strona będzie gotowa. */
    private class Engine(activity: Activity) {
        val view = WebView(activity)
        var ready = false
        var broken = false
        private val waiting = ArrayList<() -> Unit>()

        init {
            @Suppress("DEPRECATION")
            with(view.settings) {
                javaScriptEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                allowFileAccessFromFileURLs = false
                allowUniversalAccessFromFileURLs = false
                blockNetworkLoads = true
                blockNetworkImage = true
                domStorageEnabled = false
            }
            view.webViewClient = object : WebViewClient() {
                @Deprecated("API < 24")
                override fun shouldOverrideUrlLoading(v: WebView, url: String) = true
                override fun shouldOverrideUrlLoading(v: WebView, r: android.webkit.WebResourceRequest) = true
                override fun onPageFinished(v: WebView, url: String) {
                    if (broken || ready) return
                    ready = true
                    val run = ArrayList(waiting); waiting.clear()
                    run.forEach { it() }
                }
                @Deprecated("API < 23")
                override fun onReceivedError(v: WebView, code: Int, description: String?, url: String?) {
                    broken = true
                    waiting.clear()
                }
            }
            try {
                view.loadDataWithBaseURL("https://emmet.invalid/", page(activity), "text/html", "UTF-8", null)
            } catch (e: Exception) {
                broken = true
            }
        }

        fun whenReady(action: () -> Unit) {
            if (broken) return
            if (ready) action() else waiting.add(action)
        }

        fun destroy() {
            broken = true
            waiting.clear()
            Ui.main.post { view.stopLoading(); view.destroy() }
        }
    }

    private class Request(
        val activity: Activity,
        val editor: EditText,
        val syntax: String,
        val indent: String,
        val wrap: String? = null,
        /** Wynik dla okna owijania: null = wstawiono (albo przerwano), inaczej klucz błędu zamiast komunikatu Toast. */
        val done: ((String?) -> Unit)? = null,
    ) : TextWatcher {
        val selectionStart = editor.selectionStart
        val selectionEnd = editor.selectionEnd
        val offset: Int
        val original: String
        val handler = Handler(Looper.getMainLooper())
        var closed = false
        private var engine: Engine? = null
        private val timeout = Runnable { fail("timeout") }

        private val cutOff: String?

        init {
            val text = editor.text
            val lo = minOf(selectionStart, selectionEnd)
            val hi = maxOf(selectionStart, selectionEnd)
            offset = windowStart(text, lo)
            original = text.subSequence(offset, windowEnd(text, hi)).toString()
            cutOff = if (offset > 0) before(text, offset) else null
        }

        fun start() {
            try {
                editor.addTextChangedListener(this)
                handler.postDelayed(timeout, 10_000)
                val e = engine(activity)
                engine = e
                if (e.broken) { drop(activity, e); fail("engine"); return }
                e.whenReady { evaluate(e) }
            } catch (ex: Exception) {
                fail("engine")
            }
        }

        private fun evaluate(e: Engine) {
            if (closed) return
            try {
                val request = JSONObject()
                    .put("text", original)
                    .put("start", selectionStart - offset)
                    .put("end", selectionEnd - offset)
                    .put("syntax", syntax)
                    .put("indent", indent)
                    .put("lang", Locale.getDefault().language)
                    .put("snippets", EmmetSnippets.get(activity))
                if (cutOff != null) request.put("before", cutOff)
                if (wrap != null) request.put("wrap", wrap)
                val json = request.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
                e.view.evaluateJavascript("CodeIDEEmmet.expand($json)") { apply(it) }
            } catch (ex: Exception) {
                fail("engine")
            }
        }

        private fun apply(result: String?) {
            if (closed) return
            try {
                if (activity.isFinishing || activity.isDestroyed ||
                    editor.selectionStart != selectionStart || editor.selectionEnd != selectionEnd ||
                    !same(editor, offset, original)
                ) { close(); return }
                val value = JSONObject(result ?: "null")
                if (!value.optBoolean("ok")) {
                    var error = value.optString("error", "invalid")
                    if (error !in setOf("syntax", "size", "empty", "context")) error = "invalid"
                    fail(error); return
                }
                var start = value.getInt("start")
                var end = value.getInt("end")
                val replacement = value.getString("text")
                val from = value.getInt("selectionStart")
                val to = value.getInt("selectionEnd")
                if (start < 0 || end < start || end > original.length || from < 0 || to < from ||
                    to > replacement.length || replacement.length > 256 * 1024
                ) { fail("invalid"); return }
                start += offset
                end += offset
                close() // przed jedną, odwracalną zamianą
                editor.beginBatchEdit()
                try {
                    editor.text.replace(start, end, replacement)
                    editor.setSelection(start + from, start + to)
                    EmmetFields.start(activity, editor, start, value)
                } finally {
                    editor.endBatchEdit()
                }
            } catch (ex: Exception) {
                fail("invalid")
            }
        }

        private var reported = false

        /** Jedno zgłoszenie do okna: błąd z [fail] albo zakończenie (wstawiono/przerwano). */
        private fun finished(error: String? = null) {
            if (reported) return
            reported = true
            done?.invoke(error)
        }

        fun fail(key: String) {
            if (closed) return
            if (done != null) finished(key) else message(activity, key)
            if (key == "engine" || key == "timeout") engine?.let { drop(activity, it) }
            close()
        }

        fun close() {
            if (closed) return
            closed = true
            if (done != null) handler.post { finished() }
            handler.removeCallbacks(timeout)
            editor.removeTextChangedListener(this)
            if (active[activity] === this) active.remove(activity)
        }

        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { close() }
        override fun afterTextChanged(s: Editable?) {}
    }
}
