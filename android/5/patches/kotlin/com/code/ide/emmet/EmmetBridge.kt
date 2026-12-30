package com.code.ide.emmet

import com.code.ide.ui.Notice
import com.code.ide.ui.Ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import com.code.ide.editor.*
import org.json.JSONObject
import java.util.Locale
import java.util.WeakHashMap
import com.code.ide.editor.EditorAssist
import com.code.ide.textops.LineActions
import com.code.ide.ui.AppUi
import com.code.ide.extension.AppParts
import com.code.ide.extension.ExtensionStore
import com.code.ide.extension.Extensions
import com.code.ide.util.AppLog
import java.io.File
import java.io.IOException

/**
 * Emmet offline (oficjalny silnik w WebView, bez interfejsu JS, plików i sieci); od 4.5 skrypt jest w rozszerzeniu Emmet ([AppParts]).
 *
 * 2026.12.12: jeden „ciepły” WebView na aktywność — strona z emmet.js jest ładowana raz
 * (przy pierwszym sprawdzeniu, czy można rozwinąć skrót), kolejne rozwinięcia tylko wywołują JS.
 * Do silnika trafia okno tekstu wokół kursora (≤ 64 Ki znaków przed nim, do końca linii).
 *
 * 2026.12.13: najpierw własne bloki kodu (dowolny język, bez WebView – [CodeBlocks]), potem Emmet;
 * podpowiedzi paska ([EditorAssist]) korzystają z tego samego silnika zamiast drugiego WebView.
 *
 * 2.7.0: każde wywołanie silnika ma limit czasu ([Engine.eval]); po przekroczeniu proces renderujący jest zamykany
 * i następne wywołanie startuje na nowym silniku.
 */
object EmmetBridge {
    private const val WINDOW = 0x10000
    private const val MAX_DOCUMENT = 512 * 1024
    private const val SUPPORTED = "|html|xhtml|xml|xsl|svg|php|shtml|rhtml|jsp|gsp|asp|vue|css|scss|sass|stylus|jsx|tsx|javascript|typescript|text|txt||"

    /** Najstarszy silnik Chromium, na którym działa emmet.js (= WEBVIEW w android/emmet/build.mjs). */
    const val MIN_WEBVIEW = 100
    private const val EXPAND_LIMIT = 10_000L
    private const val SUGGEST_LIMIT = 3_000L
    private const val LOAD_LIMIT = 10_000L
    /** Tyle przekroczeń czasu z rzędu wyłącza podpowiedzi (do udanego rozwinięcia albo restartu aplikacji). */
    private const val MAX_HANGS = 3

    private var hangs = 0
    private var outdated = false
    private val active = WeakHashMap<Activity, Request>()
    private val engines = WeakHashMap<Activity, Engine>()
    private var page: String? = null
    /** [ExtensionStore.generation], z której jest [page]. */
    private var pageOf = -1
    private var lifecycleHooked = false

    @JvmStatic
    fun supported(syntax: String?): Boolean =
        SUPPORTED.contains("|" + (syntax ?: "").lowercase(Locale.ROOT) + "|")

    /** Podpowiedzi Emmet na pasku: w JS/TS tylko bloki (skrót Emmet rozwijany klawiszem jak JSX, bez podpowiedzi przy każdym słowie). */
    @JvmStatic
    fun suggests(syntax: String?): Boolean = supported(syntax) && (syntax ?: "").lowercase(Locale.ROOT) !in SCRIPT

    private val SCRIPT = setOf("javascript", "typescript")

    @JvmStatic
    fun canExpand(editor: CodeField?, syntax: String?): Boolean {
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
    fun expand(activity: Activity, editor: CodeField, syntax: String?, indent: String?) {
        if (!LineActions.writable(editor)) return
        val blocks = EmmetSnippets.blocks(activity, syntax)
        CodeBlocks.expand(editor.text, editor.selectionStart, editor.selectionEnd, blocks, indent ?: "    ", syntax)?.let {
            cancel(activity)
            insert(activity, editor, it.start, it.end, it.text, it.fields, it.select, it.mirrors)
            return
        }
        if (!supported(syntax)) { message(activity, if (blocks.isEmpty()) "syntax" else "no_snippet"); return }
        if (!canExpand(editor, syntax)) { message(activity, "empty"); return }
        if (page(activity) == null) { missing(activity); return }
        if (editor.length() > MAX_DOCUMENT) { message(activity, "size"); return }
        cancel(activity)
        val request = Request(activity, editor, syntax ?: "", indent ?: "    ")
        active[activity] = request
        request.start()
    }

    /**
     * Owiń zaznaczenie skrótem Emmet (np. `ul>li*` – każda zaznaczona linia w osobnym `<li>`): okno z polem skrótu
     * (pamięta ostatni), potem rozwinięcie z zaznaczeniem jako tekstem (android/emmet/src/expand.ts: `wrap`).
     */
    @JvmStatic
    fun wrap(activity: Activity, editor: CodeField?, syntax: String?, indent: String?) {
        if (editor == null || !LineActions.writable(editor)) return
        val s = editor.selectionStart
        val e = editor.selectionEnd
        if (s < 0 || s == e) { message(activity, "wrap_selection"); return }
        if (!supported(syntax)) { message(activity, "syntax"); return }
        if (page(activity) == null) { missing(activity); return }
        if (editor.length() > MAX_DOCUMENT) { message(activity, "size"); return }
        warm(activity)
        val prefs = activity.getSharedPreferences(WRAP_PREFS, 0)
        val input = EditText(activity).apply {
            setSingleLine()
            hint = AppUi.text(activity, "emmet_wrap_hint")
            setText(prefs.getString("last", ""))
            selectAll()
        }
        var busy = false
        AppUi.input(activity, AppUi.text(activity, "emmet_wrap_title"), input) { dialog ->
            if (busy) return@input
            val abbr = input.text.toString().trim()
            if (abbr.isEmpty() || activity.isFinishing) { dialog.dismiss(); return@input }
            busy = true
            input.error = null
            prefs.edit().putString("last", abbr).apply()
            cancel(activity)
            editor.setSelection(minOf(s, editor.length()), minOf(e, editor.length()))
            // błędny skrót: okno zostaje otwarte z komunikatem przy polu, poprawny – okno zamknięte
            val request = Request(activity, editor, syntax ?: "", indent ?: "    ", abbr) { error ->
                busy = false
                if (error == null || !dialog.isShowing) { dialog.dismiss(); editor.requestFocus() }
                else { input.error = text(activity, error); input.requestFocus() }
            }
            active[activity] = request
            request.start()
        }
    }

    private const val WRAP_PREFS = "emmet_wrap"

    /** Wstawia rozwinięcie jako jedną, odwracalną zmianę i uruchamia pola (pozycje względem [start]). */
    @JvmStatic
    @JvmOverloads
    fun insert(activity: Activity, editor: CodeField, start: Int, end: Int, text: String, fields: List<IntArray>, select: IntArray,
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
     * podpowiedzi; używa ciepłego silnika aktywności. [done] jest wołane zawsze: pasek czeka z własnymi blokami na wynik.
     */
    @JvmStatic
    fun suggest(activity: Activity, request: JSONObject, done: (String?) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        val e = if (hangs < MAX_HANGS) usable(activity) else null
        if (e == null) done(null) else e.eval("suggest", request, SUGGEST_LIMIT, done)
    }

    /**
     * Podgląd rozwinięcia skrótu [abbr] w składni [syntax] z podanymi snippetami (edytor snippetów: jeszcze niezapisanymi).
     * [indent] – wcięcie z ustawień edytora. Wynik to JSON z CodeIDEEmmet.expand (ok, text, fields | error) albo null, gdy silnik niedostępny.
     */
    @JvmStatic
    fun preview(activity: Activity, syntax: String, abbr: String, snippets: JSONObject, indent: String, done: (String?) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        val e = usable(activity) ?: return done(null)
        e.eval("expand", JSONObject().put("text", abbr).put("start", 0).put("end", abbr.length).put("syntax", syntax)
            .put("indent", indent).put("lang", Locale.getDefault().language).put("snippets", snippets), SUGGEST_LIMIT, done)
    }

    /** Przygotowuje silnik dla aktywności (bez kosztu, jeśli już istnieje). */
    @JvmStatic
    fun warm(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        usable(activity)
    }

    /** Numer główny Chromium z nagłówka User-Agent WebView (wersja pakietu bywa własna producenta); 0 = nieznany. */
    @JvmStatic
    fun chromium(userAgent: String?): Int =
        Regex("\\bChrome/(\\d{1,6})").find(userAgent ?: "")?.groupValues?.get(1)?.toInt() ?: 0

    @JvmStatic
    @Synchronized
    fun page(context: Context): String? {
        val now = Extensions.store(context).generation
        if (pageOf == now) return page
        pageOf = now
        val script = try { AppParts.dir(context, AppParts.EMMET)?.let { File(it, "emmet.js").readText() } } catch (e: IOException) { AppLog.w("CodeIDE", "emmet.js", e); null }
            ?.replace("</script", "<\\/script") ?: return null.also { page = null }
        val html = "<!doctype html><html><head><meta charset=\"utf-8\">" +
            "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; script-src 'unsafe-inline'; connect-src 'none'\">" +
            "</head><body><script>" + script + "</script></body></html>"
        if (page != html) page = html   // ta sama treść = ten sam obiekt: silniki działają dalej
        return page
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
    fun same(editor: CodeField, offset: Int, text: String): Boolean {
        if (offset < 0) return false
        val content = editor.text
        val end = offset + text.length
        if (end > content.length) return false
        return text.contentEquals(content.subSequence(offset, end))
    }

    private fun message(context: Context, key: String) {
        text(context, key)?.let { Notice.show(context, it) }
    }

    /** Emmet jest rozszerzeniem: powiadomienie z przyciskiem do jego okna. */
    private fun missing(activity: Activity) =
        Notice.show(activity, AppUi.text(activity, if (AppParts.off(activity, AppParts.EMMET)) "emmet_off" else "emmet_missing"), action = AppParts.action(activity, AppParts.EMMET)) { AppParts.get(activity, AppParts.EMMET) }

    private fun text(context: Context, key: String): String? = com.code.ide.ui.Texts.get(context, "emmet_$key")

    /** Działający silnik aktywności albo null (WebView niedostępny, za stary lub uszkodzony). */
    private fun usable(activity: Activity): Engine? {
        if (outdated) return null
        val p = page(activity)
        engines[activity]?.let { if (it.page !== p) drop(activity, it) }   // rozszerzenie zaktualizowane, wyłączone albo usunięte
        val e = try { engine(activity, p ?: return null) } catch (x: Exception) { return null }
        if (e.broken) { drop(activity, e); return null }
        return e
    }

    private fun engine(activity: Activity, page: String): Engine {
        engines[activity]?.let { if (!it.broken) return it }
        hookLifecycle(activity)
        val engine = Engine(activity, page)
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

    /**
     * Jeden WebView z załadowanym emmet.js; zlecenia czekają, aż strona będzie gotowa. Każde zlecenie kończy się dokładnie
     * raz: wynikiem albo null (limit czasu, błąd strony, koniec procesu renderującego, zamknięcie aktywności).
     */
    private class Engine(activity: Activity, val page: String) {
        val view = WebView(activity)
        var ready = false
        var broken = false
        var timedOut = false
        private var destroyed = false
        private val waiting = ArrayList<() -> Unit>()
        private val pending = ArrayList<Call>()

        private inner class Call(val limit: Long, val done: (String?) -> Unit) : Runnable {
            var timed = false

            /** Limit czasu: JS nie da się przerwać, a wszystkie WebView aplikacji dzielą ten proces – trzeba go zamknąć. */
            override fun run() {
                timedOut = true
                hangs++
                try { view.webViewRenderProcess?.terminate() } catch (e: Exception) { }
                destroy()
            }

            fun finish(result: String?) {
                if (!pending.remove(this)) return
                Ui.main.removeCallbacks(this)
                startTimer()
                done(result)
            }
        }

        /** AUD5: JS wykonuje zlecenia po kolei, więc limit biegnie tylko dla pierwszego; następne nie płaci za czekanie. */
        private fun startTimer() {
            val next = pending.firstOrNull() ?: return
            if (broken || next.timed) return
            next.timed = true
            Ui.main.postDelayed(next, next.limit)
        }

        init {
            with(view.settings) {
                javaScriptEnabled = true
                allowFileAccess = false
                allowContentAccess = false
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
                override fun onReceivedError(v: WebView, code: Int, description: String?, url: String?) = destroy()
                /** Bez `true` system zamyka całą aplikację (także gdy proces zabił brak pamięci). */
                override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
                    destroy()
                    return true
                }
            }
            outdated = chromium(view.settings.userAgentString) in 1 until MIN_WEBVIEW
            if (outdated) broken = true else try {
                view.loadDataWithBaseURL("https://emmet.invalid/", page, "text/html", "UTF-8", null)
            } catch (e: Exception) {
                broken = true
            }
        }

        /** Woła CodeIDEEmmet.[function] z [request]; limit liczony od początku wykonania (z zapasem na wczytanie strony). */
        fun eval(function: String, request: JSONObject, limit: Long, done: (String?) -> Unit) {
            if (broken) { done(null); return }
            val json = request.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
            val call = Call(if (ready) limit else limit + LOAD_LIMIT, done)
            pending.add(call)
            startTimer()
            val action = {
                try {
                    view.evaluateJavascript("CodeIDEEmmet.$function($json)") { hangs = 0; call.finish(it ?: "null") }
                } catch (e: Exception) { call.finish(null) }
            }
            if (ready) action() else waiting.add(action)
        }

        fun destroy() {
            broken = true
            waiting.clear()
            if (!destroyed) {
                destroyed = true
                Ui.main.post { view.stopLoading(); view.destroy() }
            }
            ArrayList(pending).forEach { it.finish(null) }
        }
    }

    private class Request(
        val activity: Activity,
        val editor: CodeField,
        val syntax: String,
        val indent: String,
        val wrap: String? = null,
        /** Wynik dla okna owijania: null = wstawiono (albo przerwano), inaczej klucz błędu zamiast powiadomienia. */
        val done: ((String?) -> Unit)? = null,
    ) : TextWatcher {
        val selectionStart = editor.selectionStart
        val selectionEnd = editor.selectionEnd
        val offset: Int
        val original: String
        val handler = com.code.ide.ui.Ui.main
        var closed = false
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
                val e = usable(activity)
                if (e == null) { fail(if (outdated) "webview" else "engine"); return }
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
                // limit czasu działa także po przerwaniu żądania (pisaniem): zawieszony silnik i tak trzeba zamknąć
                e.eval("expand", request, EXPAND_LIMIT) { if (it == null) fail(if (e.timedOut) "timeout" else "engine") else apply(it) }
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
            close()
        }

        fun close() {
            if (closed) return
            closed = true
            if (done != null) handler.post { finished() }
            editor.removeTextChangedListener(this)
            if (active[activity] === this) active.remove(activity)
        }

        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { close() }
        override fun afterTextChanged(s: Editable?) {}
    }
}
