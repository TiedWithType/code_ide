package com.code.ide.help

import android.content.Context
import android.net.Uri
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import com.code.ide.util.GmsFonts

/**
 * Strony z assets/<katalog>/ w WebView przez [WebViewAssetLoader] (https://appassets.androidplatform.net/assets/…)
 * zamiast file:///android_asset – poprawne typy MIME, 404 dla braków, bez dostępu do plików i sieci.
 */
object AssetPages {
    const val HOST = "appassets.androidplatform.net"

    fun url(dir: String, page: String = "index.html") = "https://$HOST/assets/$dir/$page"

    fun loader(context: Context, dir: String): WebViewAssetLoader {
        val assets = WebViewAssetLoader.AssetsPathHandler(context)
        return WebViewAssetLoader.Builder()
            .setDomain(HOST)
            .addPathHandler("/assets/$dir/") { path -> assets.handle("$dir/$path") }
            .addPathHandler(GmsFonts.PREFIX) { path -> GmsFonts.response(context.applicationContext, path) }
            .build()
    }

    fun isPage(url: Uri, dir: String): Boolean =
        url.scheme == "https" && url.host == HOST && (url.path ?: "").startsWith("/assets/$dir/")

    /** Odpowiedź loadera albo 404 dla adresów z katalogu; null = obsługa domyślna (inne adresy). */
    fun intercept(loader: WebViewAssetLoader, url: Uri, dir: String): WebResourceResponse? =
        loader.shouldInterceptRequest(url) ?: if (isPage(url, dir)) notFound() else null

    /** Bez plików, treści i sieci; JavaScript tylko gdy strona go wymaga. */
    fun lockDown(settings: WebSettings, javaScript: Boolean) = settings.apply {
        javaScriptEnabled = javaScript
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
