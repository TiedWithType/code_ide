package com.code.ide.preview

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.widget.Toast
import com.code.ide.help.AssetPages
import com.code.ide.ui.AppUi
import com.code.ide.update.Markdown
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

/**
 * Podgląd Markdown i SVG w aplikacji (także niezapisanych zmian): WebView bez JavaScriptu, plików i sieci. Strona i obrazy z folderu
 * dokumentu są podawane z [WebResourceResponse] pod adresem [BASE]; linki http(s) otwiera przeglądarka.
 */
class PreviewActivity : Activity() {
    /** Treść przekazywana w pamięci: Intent nie mieści dużych dokumentów. Po zabiciu procesu ekran się zamyka. */
    class Source(val kind: ContentPreview.Kind, val title: String, val text: CharSequence, val dir: File?)

    private var web: WebView? = null
    private lateinit var source: Source

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        source = pending ?: return finish()
        title = source.title
        AppUi.homeBar(this)
        try {
            open()
        } catch (e: RuntimeException) {   // brak albo aktualizacja Android System WebView
            Toast.makeText(applicationContext, AppUi.text(this, "preview_failed"), Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun open() {
        val colors = AppUi.dialogColors(this)
        val css = intArrayOf(colors[0], colors[1], colors[3], colors[4])
        val alt = AppUi.text(this, "preview_svg_bad")
        web = WebView(this).apply {
            setBackgroundColor(colors[0])
            AssetPages.lockDown(settings, javaScript = false).apply {
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
            }
            webViewClient = Client(source, css, alt)
            setContentView(this)
            loadUrl(BASE)
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId != android.R.id.home) return super.onOptionsItemSelected(item)
        finish()
        return true
    }

    override fun onDestroy() {
        web?.let { (it.parent as? ViewGroup)?.removeView(it); it.destroy() }
        if (isFinishing && ::source.isInitialized && pending === source) pending = null
        super.onDestroy()
    }

    private inner class Client(private val source: Source, private val css: IntArray, private val alt: String) : AssetPages.Client() {
        /** Proces WebView zakończony (brak pamięci): powrót do edytora zamiast pustego ekranu. */
        override fun onGone(view: WebView) {
            super.onGone(view)
            web = null
            finish()
        }

        /** Wątek WebView, nie główny: konwersja i odczyt obrazów nie blokują ekranu. */
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
            val url = request.url
            if (url.scheme != "https" || url.host != AssetPages.HOST) return AssetPages.notFound()
            val path = url.path?.removePrefix(PATH) ?: return AssetPages.notFound()
            if (path.isEmpty()) return response("text/html", ByteArrayInputStream(page().toByteArray()))
            if (source.kind == ContentPreview.Kind.SVG) {
                return if (path == SVG) response("image/svg+xml", ByteArrayInputStream(source.text.toString().toByteArray())) else AssetPages.notFound()
            }
            val file = ContentPreview.image(source.dir, path) ?: return AssetPages.notFound()
            return try { response(ContentPreview.imageType(file.name)!!, file.inputStream()) } catch (e: java.io.IOException) { AssetPages.notFound() }
        }

        private fun page() = if (source.kind == ContentPreview.Kind.SVG) ContentPreview.svgPage(SVG, alt)
            else Markdown.page(source.text.toString(), css, images = source.dir != null)

        private fun response(type: String, body: InputStream) =
            WebResourceResponse(type, if (type.startsWith("text/") || type.endsWith("xml")) "UTF-8" else null, body)

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url
            if (url.toString().substringBefore('#') == BASE) return false   // kotwica na tej stronie
            if (url.scheme == "https" || url.scheme == "http") {
                try { startActivity(Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE)) }
                catch (e: ActivityNotFoundException) { }
            }
            return true
        }
    }

    companion object {
        private const val PATH = "/preview/"
        private const val SVG = "image.svg"
        private const val BASE = "https://${AssetPages.HOST}$PATH"
        private var pending: Source? = null

        fun show(a: Activity, source: Source) {
            pending = source
            a.startActivity(Intent(a, PreviewActivity::class.java))
        }
    }
}
