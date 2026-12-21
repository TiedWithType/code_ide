package com.code.ide.update

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.code.ide.help.AssetPages
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui

/**
 * REL1: opis wydania jako podgląd Markdown ([Markdown.page]) w WebView – bez JavaScriptu, bez sieci i plików (CSP
 * `default-src 'none'`). Kotwice (#polski) przewijają stronę, linki https otwiera przeglądarka systemowa.
 */
object ReleaseNotes {
    private const val BASE = "https://appassets.androidplatform.net/release-notes/"

    @JvmStatic
    fun view(a: Activity, markdown: String): WebView = WebView(a).apply {
        AssetPages.lockDown(settings, javaScript = false)
        setBackgroundColor(0)
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.toString().substringBefore('#') == BASE) return false   // kotwica na tej stronie
                if (url.scheme == "https" || url.scheme == "http") {
                    try { a.startActivity(Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE)) }
                    catch (e: ActivityNotFoundException) { }
                }
                return true
            }
        }
        val colors = AppUi.dialogColors(a)
        loadDataWithBaseURL(BASE, Markdown.page(markdown, intArrayOf(colors[0], colors[1], colors[3], colors[4])), "text/html", "UTF-8", null)
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (a.resources.displayMetrics.heightPixels * 0.6).toInt())
    }

    /** Okno z opisem wydania i przyciskiem OK. */
    @JvmStatic
    fun show(a: Activity, title: String, markdown: String) {
        AppUi.show(AppUi.title(AlertDialog.Builder(a), title)
            .setView(view(a, markdown))
            .setPositiveButton(android.R.string.ok, null))
    }
}
