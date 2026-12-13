package com.code.ide.util

import com.code.ide.CodeActivity

import android.app.Dialog
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.code.ide.compat.AssetPages
import kotlin.math.min

/**
 * Okno wyboru koloru: strona assets/colorpicker/index.html w WebView (sRGB, kontrast WCAG), serwowana przez
 * [AssetPages] (WebViewAssetLoader, https://appassets.androidplatform.net/assets/colorpicker/) – bez file:///.
 * Wynik wraca nawigacją `codeide-color:ok:AARRGGBB` albo `codeide-color:cancel`.
 * API zgodne z poprzednią klasą (CodeActivity, edytor motywu).
 */
open class ColorPickerDialog(context: Context) : Dialog(context) {

    fun interface ColorSelectedListener {
        fun colorSelected(color: Int)
    }

    private var color = -1
    private var backdrop = 0
    private var hasBackdrop = false
    private var label: String? = null
    private var showOld = true
    private var listener: ColorSelectedListener? = null

    init {
        requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
    }

    fun setColor(color: Int) { this.color = color }
    fun setOnColorListener(listener: ColorSelectedListener?) { this.listener = listener }
    fun setShowOldColor(show: Boolean) { showOld = show }
    fun setBackdrop(color: Int) { backdrop = color; hasBackdrop = true }
    fun setLabel(label: String?) { this.label = label }

    /** Obsługa adresu z WebView; zawsze zatrzymuje nawigację. */
    fun handleUrl(url: String): Boolean {
        if (url.startsWith(OK)) {
            val value = url.substring(OK.length).toLongOrNull(16)
            if (value != null) listener?.colorSelected(value.toInt())
        }
        dismiss()
        return true
    }

    override fun show() {
        val loader = AssetPages.loader(context, DIR)
        val web = WebView(context)
        AssetPages.lockDown(web.settings, javaScript = true)
        web.settings.domStorageEnabled = true
        web.setBackgroundColor(0)
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                AssetPages.intercept(loader, request.url, DIR)
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.scheme == SCHEME) return handleUrl(url.toString())
                return !AssetPages.isPage(url, DIR)   // poza stroną wyboru koloru nic się nie otwiera
            }
        }
        setContentView(web)

        val url = StringBuilder(AssetPages.url(DIR)).append("#c=").append(Integer.toHexString(color))
        if (hasBackdrop) url.append("&bg=").append(Integer.toHexString(backdrop))
        label?.let { url.append("&label=").append(Uri.encode(it)) }
        if (!showOld) url.append("&old=0")
        web.loadUrl(url.toString())

        super.show()
        window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(0))
            val m = context.resources.displayMetrics
            val height = min(m.heightPixels * 0.92f, 640f * m.density).toInt()
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, height)
        }
    }

    private companion object {
        const val SCHEME = "codeide-color"
        const val OK = "$SCHEME:ok:"
        const val DIR = "colorpicker"
    }
}
