package com.aor.droidedit.custom

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import com.code.ide.compat.HelpLink

/**
 * Pomoc offline (assets/help) – 2026.12.13: Kotlin + androidx.webkit.WebViewAssetLoader.
 *
 * Wcześniej (smali) własny `shouldInterceptRequest` zgadywał typ MIME po rozszerzeniu (6 typów),
 * nie obsługiwał zapytań `?`, kodowania `%2e` ani błędów (brakujący plik kończył się pustą odpowiedzią),
 * a każdy obrót ekranu przeładowywał stronę od początku.
 *
 * Teraz:
 *  - pliki serwuje [WebViewAssetLoader] pod https://appassets.androidplatform.net/assets/help/ – ta sama
 *    domena co dotąd, więc linki z aplikacji (HelpLink, EmmetSnippets.openHelp) i względne linki stron
 *    działają bez zmian; typy MIME, ścieżki i ochrona przed wyjściem poza katalog pochodzą z biblioteki;
 *  - handler jest ograniczony do `assets/help/` – strona pomocy nie może wczytać innych zasobów aplikacji
 *    (np. silnika Emmet ani definicji składni);
 *  - JavaScript, dostęp do plików i treści, a także ładowanie z sieci są wyłączone (pomoc to czysty
 *    HTML + CSS); linki zewnętrzne otwiera przeglądarka systemowa;
 *  - tło od razu w kolorze stron (bez białego błysku), stan (historia, przewinięcie) zachowany przy
 *    zmianie konfiguracji.
 */
class HelpPageViewer : Activity() {
    private lateinit var web: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val assets = WebViewAssetLoader.AssetsPathHandler(this)
        val loader = WebViewAssetLoader.Builder()
            .setDomain(HOST)
            .addPathHandler(PATH) { path -> assets.handle(ROOT + path) }
            .build()
        web = WebView(this).apply {
            setBackgroundColor(BACKGROUND)
            settings.apply {
                javaScriptEnabled = false
                allowFileAccess = false
                allowContentAccess = false
                blockNetworkLoads = true
                cacheMode = WebSettings.LOAD_NO_CACHE
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                textZoom = 100
            }
            webViewClient = Client(loader)
        }
        setContentView(web)
        if (savedInstanceState == null || web.restoreState(savedInstanceState) == null) {
            web.loadUrl(HelpLink.url(intent))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        web.loadUrl(HelpLink.url(intent))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
    }

    override fun onPause() {
        web.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        (web.parent as? android.view.ViewGroup)?.removeView(web)
        web.destroy()
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_DOWN && web.canGoBack()) {
            web.goBack()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private inner class Client(private val loader: WebViewAssetLoader) : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            loader.shouldInterceptRequest(request.url) ?: if (isHelp(request.url)) NOT_FOUND() else null

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url
            if (isHelp(url)) return false
            try {
                startActivity(Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE))
            } catch (e: ActivityNotFoundException) {
            } catch (e: SecurityException) {
            }
            return true
        }
    }

    private companion object {
        const val HOST = "appassets.androidplatform.net"
        const val PATH = "/assets/help/"
        const val ROOT = "help/"
        val BACKGROUND = Color.rgb(0x14, 0x12, 0x18)

        fun isHelp(url: Uri): Boolean =
            url.scheme == "https" && url.host == HOST && (url.path ?: "").startsWith(PATH)

        @Suppress("FunctionName")
        fun NOT_FOUND() = WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", emptyMap(), null)
    }
}
