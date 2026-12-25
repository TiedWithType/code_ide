package com.code.ide.tools

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.net.Uri
import android.os.Bundle
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.code.ide.emmet.EmmetBridge
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.Config
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.util.WeakHashMap
import java.util.concurrent.Executors

/**
 * Uruchamia skrypty narzędzi z rozszerzeń. Osobny WebView na aktywność ze stroną `assets/tools/host.html`, w niej osobny Web Worker na narzędzie.
 * Skrypt dostaje tylko zapytanie: bez interfejsu JS, plików i sieci – na każde żądanie strony odpowiada [Engine.answer]. Strona pilnuje limitu czasu,
 * a gdy sama nie odpowie, aplikacja zamyka silnik. Po [IDLE] bez pracy silnik znika i zwalnia pamięć. Narzędzie z programem przejmuje [BunTool].
 */
object ToolHost {
    const val MIN_WEBVIEW = EmmetBridge.MIN_WEBVIEW
    private const val ORIGIN = "https://tools.invalid"
    private const val LOAD_LIMIT = 15_000L
    private const val SPARE = 5_000L
    private const val IDLE = 180_000L
    /** Odpowiedź w znakach JSON: tekst po formatowaniu bywa dłuższy, a znak zapisany jako \uXXXX zajmuje 6. */
    private const val MAX_ANSWER = 8 * Tools.MAX_TEXT

    /** [value] – JSONObject albo JSONArray; null, gdy [error]: timeout, large, script, webview, engine, cancelled. */
    class Answer(val value: Any?, val error: String = "")

    /** Zlecenie; [cancel] kończy je odpowiedzią cancelled. */
    interface Job { fun cancel() }

    private val engines = WeakHashMap<Activity, Engine>()
    private val background = Executors.newSingleThreadExecutor { Thread(it, "ToolHost").apply { isDaemon = true } }
    private var hooked = false

    /** Woła [method] (`format`, `check`) z zapytaniem z [request] (poza wątkiem interfejsu); [done] zawsze raz, w wątku interfejsu. */
    fun run(a: Activity, t: Tools.Tool, method: String, language: String, limit: Long, request: () -> JSONObject, done: (Answer) -> Unit): Job {
        if (t.tool.program != null) return BunTool.run(a, t, method, limit, request, done)
        val engine = if (a.isFinishing || a.isDestroyed) null else try { engine(a) } catch (e: Exception) { AppLog.e("CodeIDE", "ToolHost", e); null }
        if (engine == null || engine.outdated) {
            Ui.main.post { done(Answer(null, if (engine == null) "engine" else "webview")) }
            return object : Job { override fun cancel() {} }
        }
        return engine.call(t, method, language, limit, request, done)
    }

    private fun engine(a: Activity): Engine {
        engines[a]?.takeIf { !it.closed }?.let { return it }
        if (!hooked) {
            hooked = true
            a.application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                override fun onActivityDestroyed(a: Activity) { engines.remove(a)?.close("cancelled") }
                override fun onActivityCreated(a: Activity, b: Bundle?) {}
                override fun onActivityStarted(a: Activity) {}
                override fun onActivityResumed(a: Activity) {}
                override fun onActivityPaused(a: Activity) {}
                override fun onActivityStopped(a: Activity) {}
                override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            })
        }
        return Engine(a).also { engines[a] = it }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private class Engine(a: Activity) {
        private val app = a.applicationContext
        private val view = WebView(a)
        private var port: WebMessagePort? = null
        private val waiting = ArrayList<String>()
        private val calls = LinkedHashMap<Int, Call>()
        /** Pliki, o które strona może poprosić: adres → odczyt z rozszerzenia; czyta je wątek WebView. */
        private val files = java.util.concurrent.ConcurrentHashMap<String, () -> java.io.InputStream>()
        private val keys = HashMap<String, String>()   // rozszerzenie/narzędzie → klucz workera
        private var last = 0
        val outdated = EmmetBridge.chromium(view.settings.userAgentString) in 1 until MIN_WEBVIEW
        var closed = false
            private set
        private val idle = Runnable { close("cancelled") }

        private inner class Call(val id: Int, val time: Long, val done: (Answer) -> Unit) : Job, Runnable {
            var armed = false

            /** Strona nie odpowiedziała w swoim limicie: proces zajęty, więc zamknięcie razem z nim. */
            override fun run() {
                try { view.webViewRenderProcess?.terminate() } catch (e: Exception) { }
                close("timeout")
            }

            override fun cancel() { if (calls[id] === this) { send(JSONObject().put("cancel", id).toString()); finish(Answer(null, "cancelled")) } }

            fun finish(answer: Answer) {
                if (calls.remove(id) == null) return
                Ui.main.removeCallbacks(this)
                timer()
                if (calls.isEmpty() && !closed) Ui.main.postDelayed(idle, IDLE)
                done(answer)
            }
        }

        init {
            with(view.settings) {
                javaScriptEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                blockNetworkLoads = true
                domStorageEnabled = false
            }
            view.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = true
                override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) = answer(r.url)
                override fun onPageFinished(v: WebView, url: String) { if (!closed && port == null) connect() }
                override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean { close("engine"); return true }
            }
            if (!outdated) view.loadUrl("$ORIGIN/")
        }

        /** Każde żądanie strony i workerów: strona, plik znanego narzędzia, a reszta nie istnieje. */
        private fun answer(url: Uri): WebResourceResponse {
            val at = url.toString()
            val (type, body) = try {
                if (at == "$ORIGIN/") "text/html" to app.assets.open(Config.Assets.TOOLS)
                else "text/javascript" to (files[at]?.invoke() ?: throw java.io.FileNotFoundException())
            } catch (e: Exception) {
                return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }
            return WebResourceResponse(type, "utf-8", 200, "OK", mapOf("Cache-Control" to "no-store"), body)
        }

        private fun connect() {
            val ports = view.createWebMessageChannel()
            port = ports[0].apply {
                setWebMessageCallback(object : WebMessagePort.WebMessageCallback() {
                    override fun onMessage(p: WebMessagePort, m: WebMessage) { m.data?.let(::receive) }
                })
            }
            view.postWebMessage(WebMessage("", arrayOf(ports[1])), Uri.parse(ORIGIN))
            waiting.forEach(::send)
            waiting.clear()
        }

        private fun send(message: String) {
            val p = port
            if (closed) return
            if (p == null) waiting.add(message) else try { p.postMessage(WebMessage(message)) } catch (e: Exception) { close("engine") }
        }

        private fun receive(message: String) {
            val m = try { JSONObject(message) } catch (e: Exception) { return }
            val call = calls[m.optInt("id", -1)] ?: return
            val ok = m.opt("ok") as? String
            if (ok == null) {
                val error = m.optString("error")
                return call.finish(Answer(null, error))
            }
            background.execute {
                val value = try { JSONTokener(ok).nextValue() } catch (e: Exception) { null }
                Ui.main.post { call.finish(if (value == null || value === JSONObject.NULL) Answer(null, "script") else Answer(value)) }
            }
        }

        fun call(t: Tools.Tool, method: String, language: String, limit: Long, request: () -> JSONObject, done: (Answer) -> Unit): Job {
            Ui.main.removeCallbacks(idle)
            val slot = t.extension.id + "/" + t.name
            val before = keys.put(slot, t.key)
            if (before != null && before != t.key) send(JSONObject().put("drop", before).toString())   // nowe pliki: stary worker zbędny
            val base = "$ORIGIN/" + Uri.encode(t.key, "/") + "/"
            val names = t.tool.files(language).map { f -> (base + Uri.encode(f)).also { u -> files[u] = { t.extension.open("tools/$f") } } }
            val call = Call(++last, limit + LOAD_LIMIT + SPARE, done)
            calls[call.id] = call
            timer()
            background.execute {
                val message = try {
                    JSONObject().put("id", call.id).put("tool", t.key).put("files", org.json.JSONArray(names)).put("method", method)
                        .put("request", request().toString()).put("limit", limit).put("load", LOAD_LIMIT).put("max", MAX_ANSWER).toString()
                } catch (e: Exception) { null }
                Ui.main.post { if (calls[call.id] === call) { if (message == null) call.finish(Answer(null, "engine")) else send(message) } }
            }
            return call
        }

        /** Zapasowy limit biegnie dla najstarszego zlecenia; strona i tak wykonuje zlecenia jednego narzędzia po kolei. */
        private fun timer() {
            val first = calls.values.firstOrNull() ?: return
            if (!first.armed) { first.armed = true; Ui.main.postDelayed(first, first.time) }
        }

        fun close(why: String) {
            if (closed) return
            closed = true
            Ui.main.removeCallbacks(idle)
            engines.values.remove(this)
            Ui.main.post { port?.close(); view.stopLoading(); view.destroy() }
            for (c in calls.values.toList()) c.finish(Answer(null, why))
        }
    }
}
