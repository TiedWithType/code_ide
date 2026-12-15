package com.code.ide.util

import android.app.Dialog
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.code.ide.help.AssetPages
import com.code.ide.ui.AppUi

/**
 * Okno wyboru koloru: strona assets/colorpicker/index.html w WebView (sRGB, kontrast WCAG), serwowana przez
 * [AssetPages] (WebViewAssetLoader, https://appassets.androidplatform.net/assets/colorpicker/) – bez file:///.
 * Wynik wraca nawigacją `codeide-color:ok:AARRGGBB:<tekst CSS, zakodowany>` (używany jest tekst) albo `codeide-color:cancel`.
 * Kolory strony (powierzchnia, tekst, ramka, akcent, błąd) przychodzą z motywu aplikacji – okno wygląda jak pozostałe.
 */
open class ColorPickerDialog(context: Context) : Dialog(context) {

    /** Wynik jako tekst CSS w formacie wybranym w oknie (#RRGGBB[AA], rgb()/rgba(), hsl()/hsla()). */
    fun interface TextListener {
        fun textSelected(text: String)
    }

    private var showOld = true
    private var textListener: TextListener? = null
    private var text: String? = null

    init {
        requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }

    fun setShowOldColor(show: Boolean) { showOld = show }
    /** Kolor startowy jako tekst CSS (np. kolor pod kursorem); ustala też format wyniku. */
    fun setText(text: String?) { this.text = text }
    fun setOnTextListener(listener: TextListener?) { textListener = listener }

    /** Obsługa adresu z WebView; zawsze zatrzymuje nawigację. */
    fun handleUrl(url: String): Boolean {
        if (url.startsWith(OK)) {
            val css = Uri.decode(url.substring(OK.length).substringAfter(':', ""))
            // wstawiany tekst pochodzi ze strony: tylko krótka jedna linia
            if (css.isNotEmpty() && css.length <= MAX_TEXT && css.none { it == '\n' || it == '\r' }) textListener?.textSelected(css)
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

        val url = StringBuilder(AssetPages.url(DIR)).append("#c=ffffffff")
        if (!showOld) url.append("&old=0")
        text?.let { url.append("&t=").append(Uri.encode(it)) }
        url.append("&ui=").append(uiColors().joinToString(",") { Integer.toHexString(it) })
        web.loadUrl(url.toString())

        super.show()
        window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(0))
            // okno na cały ekran i adjustResize: gdy wyskoczy klawiatura, WebView się zmniejsza, a strona przewija pole na widok
            w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }

    /** Kolory okien aplikacji: powierzchnia okna, tekst, tekst drugorzędny, ramka pola, akcent, błąd (jak „Nie zapisuj”). */
    private fun uiColors(): List<Int> {
        val c = context
        fun app(name: String, def: Int) = AppUi.id(c, name, "color").takeIf { it != 0 }?.let { c.getColor(it) } ?: def
        val surface = android.util.TypedValue().let { tv ->
            if (c.theme.resolveAttribute(android.R.attr.colorBackgroundFloating, tv, true) && tv.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                && tv.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT) tv.data else app("app_background", 0xFF2B2930.toInt())
        }
        return listOf(surface, app("text_primary", 0xFFE6E0E9.toInt()), c.getColor(android.R.color.system_neutral2_200),
            app("text_secondary", 0xFF938F99.toInt()), app("accent_primary", 0xFFD0BCFF.toInt()), AppUi.ERROR)
    }

    private companion object {
        const val SCHEME = "codeide-color"
        const val OK = "$SCHEME:ok:"
        const val DIR = "colorpicker"
        const val MAX_TEXT = 100
    }
}
