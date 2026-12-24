package com.code.ide.help

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.webkit.WebViewAssetLoader
import com.code.ide.help.AssetPages
import com.code.ide.help.HelpLink

/**
 * Pomoc offline (assets/help):
 *  - pliki serwuje [WebViewAssetLoader] pod https://appassets.androidplatform.net/assets/help/ – linki
 *    z aplikacji (HelpLink, EmmetSnippets.openHelp) i względne linki stron; typy MIME, ścieżki i ochrona przed wyjściem poza katalog pochodzą z biblioteki;
 *  - handler jest ograniczony do `assets/help/` – strona pomocy nie może wczytać innych zasobów aplikacji
 *    (np. silnika Emmet ani definicji składni);
 *  - JavaScript, dostęp do plików i treści, a także ładowanie z sieci są wyłączone (pomoc to czysty
 *    HTML + CSS); linki zewnętrzne otwiera przeglądarka systemowa;
 *  - tło od razu w kolorze stron (bez białego błysku), stan (historia, przewinięcie) zachowany przy
 *    zmianie konfiguracji.
 */
class HelpPageViewer : Activity() {
    private lateinit var web: WebView
    private val back = com.code.ide.ui.BackHook(this) { if (web.canGoBack()) web.goBack() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val loader = AssetPages.loader(this, DIR)
        web = WebView(this).apply {
            setBackgroundColor(BACKGROUND)
            AssetPages.lockDown(settings).apply {
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                textZoom = 100
            }
            webViewClient = Client(loader)
        }
        setContentView(web)
        com.code.ide.ui.AppUi.windowBackground(this, BACKGROUND)
        com.code.ide.ui.AppUi.applyNavigationBar(this, BACKGROUND)
        com.code.ide.ui.AppUi.fitBars(this)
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

    private inner class Client(private val loader: WebViewAssetLoader) : AssetPages.Client() {
        /** Proces WebView zakończony (brak pamięci, zawieszony skrypt): strona wczytana od nowa. */
        override fun onGone(view: WebView) {   // AUD5: drugi raz z rzędu = zamknięcie zamiast pętli
            val now = android.os.SystemClock.elapsedRealtime()
            val again = lastGone != 0L && now - lastGone < 15_000
            lastGone = now
            if (again) finish() else recreate()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            back.set(view.canGoBack())   // wstecz = poprzednia strona Pomocy, na pierwszej – zamknięcie
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            AssetPages.intercept(loader, request.url, DIR)

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url
            if (AssetPages.isPage(url, DIR)) return false
            try {
                startActivity(Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE))
            } catch (e: ActivityNotFoundException) {
            } catch (e: SecurityException) {
            }
            return true
        }
    }

    private companion object {
        private var lastGone = 0L
        const val DIR = "help"
        val BACKGROUND = Color.rgb(0x14, 0x12, 0x18)
    }
}
