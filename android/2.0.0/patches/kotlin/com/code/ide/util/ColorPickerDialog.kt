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
import kotlin.math.min

/**
 * Okno wyboru koloru: strona assets/colorpicker/index.html w WebView (sRGB, kontrast WCAG), serwowana przez
 * [AssetPages] (WebViewAssetLoader, https://appassets.androidplatform.net/assets/colorpicker/) – bez file:///.
 * Wynik wraca nawigacją `codeide-color:ok:AARRGGBB:<tekst CSS, zakodowany>` albo `codeide-color:cancel`.
 * Kolory strony (powierzchnia, tekst, ramka, akcent, błąd) przychodzą z motywu aplikacji – okno wygląda jak pozostałe.
 * API zgodne z poprzednią klasą (CodeActivity, edytor motywu).
 */
open class ColorPickerDialog(context: Context) : Dialog(context) {

    fun interface ColorSelectedListener {
        fun colorSelected(color: Int)
    }

    /** Wynik jako tekst CSS w formacie wybranym w oknie (#RRGGBB[AA], rgb()/rgba(), hsl()/hsla()). */
    fun interface TextListener {
        fun textSelected(text: String)
    }

    private var color = -1
    private var backdrop = 0
    private var hasBackdrop = false
    private var label: String? = null
    private var showOld = true
    private var listener: ColorSelectedListener? = null
    private var textListener: TextListener? = null
    private var text: String? = null

    init {
        requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
    }

    fun setColor(color: Int) { this.color = color }
    fun setOnColorListener(listener: ColorSelectedListener?) { this.listener = listener }
    fun setShowOldColor(show: Boolean) { showOld = show }
    fun setBackdrop(color: Int) { backdrop = color; hasBackdrop = true }
    fun setLabel(label: String?) { this.label = label }
    /** Kolor startowy jako tekst CSS (np. kolor pod kursorem); ma pierwszeństwo przed [setColor], ustala też format. */
    fun setText(text: String?) { this.text = text }
    fun setOnTextListener(listener: TextListener?) { textListener = listener }

    /** Obsługa adresu z WebView; zawsze zatrzymuje nawigację. */
    fun handleUrl(url: String): Boolean {
        if (url.startsWith(OK)) {
            val rest = url.substring(OK.length)
            val value = rest.substringBefore(':').toLongOrNull(16)
            if (value != null) listener?.colorSelected(value.toInt())
            val css = rest.substringAfter(':', "").let { Uri.decode(it) }
            if (css.isNotEmpty()) textListener?.textSelected(css)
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
        text?.let { url.append("&t=").append(Uri.encode(it)) }
        url.append("&ui=").append(uiColors().joinToString(",") { Integer.toHexString(it) })
        web.loadUrl(url.toString())

        super.show()
        window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(0))
            w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            val m = context.resources.displayMetrics
            val height = min(m.heightPixels * 0.92f, 640f * m.density).toInt()
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, height)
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
    }
}
