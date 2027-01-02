package com.code.ide.help

import android.content.Context
import android.net.Uri
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.code.ide.extension.AppParts
import com.code.ide.fonts.GmsFonts
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui
import java.io.IOException

/**
 * Strony Pomocy z rozszerzenia Help ([AppParts]) pod adresami https://appassets.androidplatform.net/assets/help/…:
 * poprawne typy MIME, 404 dla braków, bez dostępu do plików i sieci.
 */
object AssetPages {
    const val HOST = "appassets.androidplatform.net"   // domena zarezerwowana przez Google dla stron z aplikacji
    const val HELP = "/assets/help/"
    private const val STYLE = "style.css"

    fun isHelp(url: Uri): Boolean = url.scheme == "https" && url.host == HOST && (url.path ?: "").startsWith(HELP)

    /** Strona Pomocy, czcionka Google albo 404; null = obsługa domyślna (inne adresy). Wywoływane poza wątkiem UI. */
    fun response(context: Context, url: Uri): WebResourceResponse? {
        if (url.scheme != "https" || url.host != HOST) return null
        val path = url.path ?: ""
        if (path.startsWith(GmsFonts.PREFIX)) return GmsFonts.response(context.applicationContext, path.removePrefix(GmsFonts.PREFIX)) ?: notFound()
        if (!path.startsWith(HELP)) return null
        val name = path.removePrefix(HELP)
        // tylko nazwy z manifestu, wszystkie w jednym folderze
        val file = AppParts.dir(context, AppParts.HELP)?.listFiles()?.firstOrNull { it.name == name } ?: return notFound()
        val type = mime(name)
        if (name == STYLE) return try { WebResourceResponse(type, "UTF-8", (file.readText() + colors(context)).byteInputStream()) } catch (e: IOException) { notFound() }
        return try { WebResourceResponse(type, if (type.startsWith("text/")) "UTF-8" else null, file.inputStream()) } catch (e: IOException) { notFound() }
    }

    /** Kolory aplikacji (tło, karty, teksty, wiodący systemu) w zmiennych arkusza stron, dopisane na jego końcu. */
    private fun colors(c: Context): String {
        fun css(color: Int) = String.format(java.util.Locale.ROOT, "#%06x%02x", color and 0xFFFFFF, color ushr 24)
        fun named(name: String) = css(Ui.color(c, name))
        return ":root{--bg:${css(AppUi.BACK)};--surface:${css(AppUi.CARD)};--surface2:${css(AppUi.CARD_HIGH)};--text:${named("text_primary")};" +
            "--muted:${named("text_secondary")};--accent:${css(AppUi.fill(c))};--link:${named("accent_primary")};--border:${css(AppUi.DIVIDER)}}"
    }

    internal fun mime(name: String) = when (name.substringAfterLast('.')) {
        "html" -> "text/html"; "css" -> "text/css"; "woff2" -> "font/woff2"; else -> "application/octet-stream"
    }

    /** Bez JavaScriptu, plików, treści i sieci. */
    fun lockDown(settings: WebSettings) = settings.apply {
        javaScriptEnabled = false
        allowFileAccess = false
        allowContentAccess = false
        blockNetworkLoads = true
        cacheMode = WebSettings.LOAD_NO_CACHE
    }

    /**
     * Klient każdego WebView ze stroną: proces renderujący (wspólny dla całej aplikacji) może zniknąć – zabity przez brak
     * pamięci albo zamknięty po zawieszeniu Emmet. Bez `true` system zamknąłby aplikację; martwy widok trzeba usunąć.
     */
    open class Client : WebViewClient() {
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            onGone(view)
            return true
        }

        open fun onGone(view: WebView) {
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
        }
    }

    fun notFound() = WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", emptyMap(), null)
}
