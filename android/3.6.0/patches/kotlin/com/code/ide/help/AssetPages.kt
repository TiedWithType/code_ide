package com.code.ide.help

import android.content.Context
import android.net.Uri
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.code.ide.syntax.ModePack
import com.code.ide.util.Config
import com.code.ide.util.GmsFonts

/**
 * Strony Pomocy z jednego pliku assets/help.bin (format [ModePack]) pod adresami https://appassets.androidplatform.net/assets/help/…:
 * poprawne typy MIME, 404 dla braków, bez dostępu do plików i sieci.
 */
object AssetPages {
    const val HOST = "appassets.androidplatform.net"   // domena zarezerwowana przez Google dla stron z aplikacji
    const val HELP = "/assets/help/"
    @Volatile private var pages: Map<String, ByteArray>? = null

    fun isHelp(url: Uri): Boolean = url.scheme == "https" && url.host == HOST && (url.path ?: "").startsWith(HELP)

    /** Strona Pomocy, czcionka Google albo 404; null = obsługa domyślna (inne adresy). Wywoływane poza wątkiem UI. */
    fun response(context: Context, url: Uri): WebResourceResponse? {
        if (url.scheme != "https" || url.host != HOST) return null
        val path = url.path ?: ""
        if (path.startsWith(GmsFonts.PREFIX)) return GmsFonts.response(context.applicationContext, path.removePrefix(GmsFonts.PREFIX)) ?: notFound()
        if (!path.startsWith(HELP)) return null
        val all = pages ?: context.assets.open(Config.Assets.HELP).use { ModePack.readAll(it) }.also { pages = it }
        val name = path.removePrefix(HELP)
        val data = all[name] ?: return notFound()
        val type = mime(name)
        return WebResourceResponse(type, if (type.startsWith("text/")) "UTF-8" else null, data.inputStream())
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
