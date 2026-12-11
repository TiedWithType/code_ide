package com.aor.droidedit.util

import android.app.Dialog
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlin.math.min

/**
 * Okno wyboru koloru: strona assets/colorpicker/index.html w WebView (sRGB, kontrast WCAG).
 * Wynik wraca nawigacją `codeide-color:ok:AARRGGBB` albo `codeide-color:cancel`.
 * API zgodne z poprzednią klasą (DroidEditActivity, edytor motywu).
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
        val web = WebView(context)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.setBackgroundColor(0)
        web.webViewClient = object : WebViewClient() {
            @Deprecated("API < 24")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = handleUrl(url)
            override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean =
                handleUrl(request.url.toString())
        }
        setContentView(web)

        val url = StringBuilder("file:///android_asset/colorpicker/index.html#c=").append(Integer.toHexString(color))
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
        const val OK = "codeide-color:ok:"
    }
}
