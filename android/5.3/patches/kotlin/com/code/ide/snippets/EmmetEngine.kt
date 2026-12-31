package com.code.ide.snippets

import android.app.Activity
import android.content.Context
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import com.code.ide.extension.AppParts
import com.code.ide.extension.ExtensionStore
import com.code.ide.extension.ExtensionsEngine
import com.code.ide.ui.Ui
import com.code.ide.ui.onDestroyed
import com.code.ide.util.AppLog
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.WeakHashMap
import org.json.JSONObject

/**
 * Emmet offline: oficjalny silnik w WebView, bez interfejsu JS, plików i sieci; skrypt jest w rozszerzeniu Emmet ([AppParts]).
 *
 * Jeden „ciepły” WebView na aktywność: strona z emmet.js jest ładowana raz, kolejne rozwinięcia i podpowiedzi tylko wywołują JS.
 * Każde wywołanie ma limit czasu ([Engine.eval]); po przekroczeniu proces renderujący jest zamykany i następne startuje na nowym silniku.
 */
object EmmetEngine {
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
    private val engines = WeakHashMap<Activity, Engine>()
    private var page: String? = null
    /** [ExtensionStore.generation], z której jest [page]. */
    private var pageOf = -1

    @JvmStatic
    fun supported(syntax: String?): Boolean =
        SUPPORTED.contains("|" + (syntax ?: "").lowercase(Locale.ROOT) + "|")

    /** Podpowiedzi Emmet na pasku: w JS/TS tylko bloki (skrót Emmet rozwijany klawiszem jak JSX, bez podpowiedzi przy każdym słowie). */
    @JvmStatic
    fun suggests(syntax: String?): Boolean = supported(syntax) && (syntax ?: "").lowercase(Locale.ROOT) !in SCRIPT

    private val SCRIPT = setOf("javascript", "typescript")

    /** Rozwija [request] (CodeIDEEmmet.expand); [done] dostaje wynik JSON albo klucz błędu: `webview`, `engine`, `timeout`. */
    fun expand(activity: Activity, request: JSONObject, done: (result: String?, error: String?) -> Unit) {
        val e = usable(activity) ?: return done(null, if (outdated) "webview" else "engine")
        e.eval("expand", request, EXPAND_LIMIT) { done(it, if (it != null) null else if (e.timedOut) "timeout" else "engine") }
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
        val now = ExtensionsEngine.store(context).generation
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
        val engine = Engine(activity, page)
        engines[activity] = engine
        activity.onDestroyed { engines.remove(activity)?.destroy() }
        return engine
    }

    private fun drop(activity: Activity, engine: Engine) {
        if (engines[activity] === engine) engines.remove(activity)
        engine.destroy()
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
}
