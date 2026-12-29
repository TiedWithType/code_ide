package com.code.ide.help

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import com.code.ide.extension.AppParts
import com.code.ide.extension.ExtensionCatalogActivity
import com.code.ide.extension.Extensions
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui
import com.code.ide.util.Config

/**
 * Pomoc offline z rozszerzenia Help, a bez niego [missing] – krótki ekran z przyciskiem pobierania:
 *  - pliki serwuje [AssetPages] pod https://appassets.androidplatform.net/assets/help/ – linki
 *    z aplikacji (HelpLink, HelpLink.action) i względne linki stron; typy MIME, ścieżki i ochrona przed wyjściem poza katalog pochodzą z biblioteki;
 *  - handler jest ograniczony do `assets/help/` – strona pomocy nie może wczytać innych zasobów aplikacji
 *    (np. silnika Emmet ani definicji składni);
 *  - JavaScript, dostęp do plików i treści, a także ładowanie z sieci są wyłączone (pomoc to czysty
 *    HTML + CSS); linki zewnętrzne otwiera przeglądarka systemowa;
 *  - tło od razu w kolorze stron (bez białego błysku), stan (historia, przewinięcie) zachowany przy
 *    zmianie konfiguracji.
 */
class HelpPageViewer : Activity() {
    private lateinit var web: WebView
    private var loaded = false
    private val back = com.code.ide.ui.BackHook(this) { if (web.canGoBack()) web.goBack() }
    private val here get() = AppParts.dir(this, AppParts.HELP) != null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this).apply {
            setBackgroundColor(BACKGROUND)
            AssetPages.lockDown(settings).apply {
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                textZoom = 100
            }
            webViewClient = Client()
        }
        com.code.ide.ui.AppUi.windowBackground(this, BACKGROUND)
        com.code.ide.ui.AppUi.applyNavigationBar(this, BACKGROUND)
        com.code.ide.ui.AppUi.fitBars(this)
        show(savedInstanceState)
        Extensions.watch(this) { show(null) }
    }

    /** Strona, gdy Pomoc jest zainstalowana (także w trakcie, po powrocie z pobierania). */
    private fun show(state: Bundle?) {
        if (!here) { loaded = false; back.set(false); setContentView(missing()); return }
        if (loaded) return
        loaded = true
        setContentView(web)
        if (state == null || web.restoreState(state) == null) web.loadUrl(HelpLink.url(intent))
    }

    /** Bez rozszerzenia: co jest w Pomocy, pobieranie i to, co musi być dostępne bez niej (projekt, licencje). */
    private fun missing(): View {
        fun t(key: String) = AppUi.text(this, key)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        list.addView(ListRows.header(this, t("pref_help")))
        list.addView(ListRows.note(this, t(if (AppParts.off(this, AppParts.HELP)) "help_off" else "help_missing")))
        list.addView(Ui.button(this, AppParts.action(this, AppParts.HELP), AppUi.BTN_PRIMARY) { AppParts.get(this, AppParts.HELP) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, Ui.dp(this@HelpPageViewer, 14), 0, 0) })
        list.addView(ListRows.gap(this))
        list.addView(ListRows.row(this, "extension", t("catalog_title"), t("welcome_hint")) { ExtensionCatalogActivity.open(this) }.view)
        list.addView(ListRows.row(this, "cloud", t("help_project"), PROJECT.removePrefix("https://")) { browse(Uri.parse(PROJECT)) }.view)
        list.addView(ListRows.row(this, "info", t("help_licenses"), t("help_licenses_summary")) { browse(Uri.parse(APACHE)) }.view)
        ListRows.cards(list)
        AppUi.applyFont(list)
        return ScrollView(this).apply { setBackgroundColor(AppUi.screenBackground(this@HelpPageViewer)); addView(list) }
    }

    private fun browse(url: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (e: ActivityNotFoundException) {
        } catch (e: SecurityException) {
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (loaded) web.loadUrl(HelpLink.url(intent))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (loaded) web.saveState(outState)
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
        Extensions.unwatch(this)
        (web.parent as? android.view.ViewGroup)?.removeView(web)
        web.destroy()
        super.onDestroy()
    }

    private inner class Client : AssetPages.Client() {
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
            AssetPages.response(this@HelpPageViewer, request.url)

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url
            if (AssetPages.isHelp(url)) return false
            browse(url)
            return true
        }
    }

    private companion object {
        private var lastGone = 0L
        val BACKGROUND = Color.rgb(0x14, 0x12, 0x18)
        const val PROJECT = "https://github.com/${Config.REPOSITORY}"
        const val APACHE = "https://www.apache.org/licenses/LICENSE-2.0"
    }
}
