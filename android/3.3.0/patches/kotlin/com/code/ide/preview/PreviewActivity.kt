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
import android.widget.LinearLayout
import android.widget.Toast
import com.code.ide.help.AssetPages
import com.code.ide.syntax.Token
import com.code.ide.theme.Theme
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui
import com.code.ide.update.Markdown
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

/**
 * Podgląd Markdown, SVG, JSON (drzewo) i CSV (tabela) w aplikacji (także niezapisanych zmian) oraz opis zmian wydania – ten sam ekran z przyciskiem na dole
 * ([Button]). WebView bez JavaScriptu, plików i sieci. Strona i obrazy z folderu dokumentu są podawane z [WebResourceResponse] pod adresem [BASE]; linki http(s) otwiera przeglądarka.
 */
class PreviewActivity : Activity() {
    /** Treść przekazywana w pamięci: Intent nie mieści dużych dokumentów. Po zabiciu procesu ekran się zamyka. */
    class Source(val kind: ContentPreview.Kind, val title: String, val text: CharSequence, val dir: File?, val button: Button? = null)

    /** Przycisk pod treścią: [click] zwraca true, gdy ekran ma się zamknąć; [left] – ekran zamknięty bez użycia przycisku. */
    class Button(val label: String, val left: () -> Unit = {}, val click: (Activity) -> Boolean = { true })

    private var web: WebView? = null
    private var used = false
    private lateinit var source: Source

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        used = state?.getBoolean(USED) == true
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
        val theme = if (source.kind == ContentPreview.Kind.MARKDOWN || source.kind == ContentPreview.Kind.JSON) Theme.current(applicationContext) else null
        val css = intArrayOf(colors[0], colors[1], colors[3], colors[4]) +
            if (theme == null) IntArray(0) else intArrayOf(theme.getBackground(), theme.getDefaultStyle().getForeground())
        val alt = AppUi.text(this, "preview_svg_bad")
        val view = WebView(this)
        web = view
        view.apply {
            setBackgroundColor(if (source.kind == ContentPreview.Kind.JSON) css[4] else colors[0])   // drzewo w kolorach edytora
            AssetPages.lockDown(settings, javaScript = false).apply {
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
            }
            webViewClient = Client(source, css, alt, theme)
            loadUrl(BASE)
        }
        val button = source.button ?: return setContentView(view)
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colors[0])
            addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            val side = Ui.dp(context, 24)
            val gap = Ui.dp(context, 12)
            addView(Ui.button(context, button.label, AppUi.BTN_PRIMARY) { used = true; if (button.click(this@PreviewActivity)) finish() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(side, gap, side, gap) })
            AppUi.applyFont(this)
        })
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        state.putBoolean(USED, used)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId != android.R.id.home) return super.onOptionsItemSelected(item)
        finish()
        return true
    }

    override fun onDestroy() {
        web?.let { (it.parent as? ViewGroup)?.removeView(it); it.destroy() }
        if (isFinishing && ::source.isInitialized) {
            if (pending === source) pending = null
            if (!used) source.button?.left?.invoke()
        }
        super.onDestroy()
    }

    private inner class Client(private val source: Source, private val css: IntArray, private val alt: String, private val theme: Theme?) : AssetPages.Client() {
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

        private fun page() = when (source.kind) {
            ContentPreview.Kind.SVG -> ContentPreview.svgPage(SVG, alt)
            ContentPreview.Kind.JSON -> JsonTree.page(source.text.toString(), json(), texts())
            ContentPreview.Kind.CSV -> CsvTable.page(source.text.toString(), source.title.endsWith(".tsv", ignoreCase = true), css, texts())
            else -> Markdown.page(source.text.toString(), css, images = source.dir != null,
                highlight = theme?.let { CodeColors(applicationContext, it)::html })
        }

        /** Te same kolory, które ma JSON w edytorze. */
        private fun json(): JsonTree.Colors {
            fun of(slot: Byte) = theme!!.getColor(slot.toInt())
            return JsonTree.Colors(css[4], css[5], of(Token.COMMENT1), of(Token.KEYWORD2), of(Token.LITERAL1), of(Token.DIGIT), of(Token.LITERAL2))
        }

        private fun texts(): PreviewTexts {
            val a = this@PreviewActivity
            return PreviewTexts({ shown, all -> AppUi.text(a, "preview_part", shown, all) },
                { line, column -> AppUi.text(a, "preview_json_bad", line, column) }, AppUi.text(a, "preview_empty"))
        }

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
        private const val USED = "used"
        private const val BASE = "https://${AssetPages.HOST}$PATH"
        private var pending: Source? = null

        fun show(a: Activity, source: Source) {
            pending = source
            a.startActivity(Intent(a, PreviewActivity::class.java))
        }

        /** Opis zmian wydania: tytuł, treść Markdown i przycisk na dole. */
        fun notes(a: Activity, title: String, markdown: String, button: Button) =
            show(a, Source(ContentPreview.Kind.MARKDOWN, title, markdown, null, button))
    }
}
