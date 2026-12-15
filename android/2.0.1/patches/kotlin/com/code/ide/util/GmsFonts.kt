package com.code.ide.util

import android.content.Context
import android.net.Uri
import android.provider.FontRequest
import android.provider.FontsContract
import android.util.Base64
import android.util.Log
import android.webkit.WebResourceResponse
import com.code.ide.ui.AppUi

/**
 * Czcionki do stron WebView z dostawcy Google Fonts (Usługi Google Play) – tak samo jak czcionka aplikacji
 * (res/font/google_sans.xml: ten sam dostawca, zapytanie i certyfikaty), bez plików czcionek w APK.
 * Adres: https://appassets.androidplatform.net/gms-fonts/<rodzina>-<grubość>, np. google-sans-700 → "name=Google Sans&weight=700".
 * Brak Usług Google Play lub sieci przy pierwszym pobraniu → 404, CSS spada na czcionkę systemową.
 */
object GmsFonts {
    const val PREFIX = "/gms-fonts/"
    private const val TAG = "GmsFonts"
    private const val AUTHORITY = "com.google.android.gms.fonts"
    private const val PACKAGE = "com.google.android.gms"
    private val NAME = Regex("([a-z]+(?:-[a-z]+)*)-([1-9]00)")
    private val cache = HashMap<String, Uri?>()

    /** "google-sans-500" → "name=Google Sans&weight=500"; null dla innych nazw. */
    fun query(path: String): String? {
        val m = NAME.matchEntire(path) ?: return null
        val family = m.groupValues[1].split('-').joinToString(" ") { it.replaceFirstChar(Char::titlecase) }
        return "name=$family&weight=${m.groupValues[2]}"
    }

    /** Odpowiedź dla ścieżki pod [PREFIX] (wywoływane poza wątkiem UI – fetchFonts blokuje). */
    fun response(context: Context, path: String): WebResourceResponse? {
        val q = query(path) ?: return null
        // pobranie poza blokadą: WebView prosi o kilka czcionek naraz, fetchFonts może czekać na sieć
        val uri = synchronized(cache) { cache[q] } ?: fetch(context, q)?.also { synchronized(cache) { cache[q] = it } } ?: return null
        val input = try { context.contentResolver.openInputStream(uri) } catch (e: Exception) { null } ?: return null
        return WebResourceResponse("font/ttf", null, 200, "OK", mapOf("Cache-Control" to "max-age=86400"), input)
    }

    private fun fetch(context: Context, query: String): Uri? = try {
        val r = FontsContract.fetchFonts(context, null, FontRequest(AUTHORITY, PACKAGE, query, certs(context)))
        if (r.statusCode != FontsContract.FontFamilyResult.STATUS_OK) null
        else r.fonts.firstOrNull { it.resultCode == FontsContract.Columns.RESULT_CODE_OK && !it.isItalic }?.uri
    } catch (e: Exception) {
        Log.w(TAG, "czcionka $query niedostępna", e); null
    }

    /** Certyfikaty dostawcy z @array/com_google_android_gms_fonts_certs (dev i prod, Base64). */
    private fun certs(context: Context): List<List<ByteArray>> {
        val res = context.resources
        val arr = res.obtainTypedArray(AppUi.id(context, "com_google_android_gms_fonts_certs", "array"))
        try {
            return (0 until arr.length()).map { i -> res.getStringArray(arr.getResourceId(i, 0)).map { Base64.decode(it, Base64.DEFAULT) } }
        } finally { arr.recycle() }
    }

}
