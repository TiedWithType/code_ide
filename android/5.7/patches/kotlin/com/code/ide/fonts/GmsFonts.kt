package com.code.ide.fonts

import android.content.Context
import android.net.Uri
import android.provider.FontRequest
import android.provider.FontsContract
import android.util.Base64
import android.webkit.WebResourceResponse
import com.code.ide.ui.AppUi
import com.code.ide.util.AppLog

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

    /**
     * Czcionki od Usług Google Play dla [query]: grubość i adres; pusto bez Usług, sieci albo czcionki. Blokuje wątek.
     * Android oznaczył [FontsContract] jako przestarzały na rzecz AndroidX; sam system nie ma zamiennika, a aplikacja nie ma bibliotek.
     */
    @Suppress("DEPRECATION")
    internal fun provided(context: Context, query: String, italic: Boolean): List<Pair<Int, Uri>> {
        val r = FontsContract.fetchFonts(context, null, FontRequest(AUTHORITY, PACKAGE, query, certs(context)))
        if (r.statusCode != FontsContract.FontFamilyResult.STATUS_OK) return emptyList()
        return r.fonts.filter { it.resultCode == FontsContract.Columns.RESULT_CODE_OK && it.isItalic == italic }.map { it.weight to it.uri }
    }

    private fun fetch(context: Context, query: String): Uri? = try {
        provided(context, query, false).firstOrNull()?.second
    } catch (e: Exception) {
        AppLog.w(TAG, "czcionka niedostępna", e); null
    }

    /** Certyfikaty dostawcy z @array/gms_certs (Base64). */
    private fun certs(context: Context): List<List<ByteArray>> {
        return listOf(context.resources.getStringArray(AppUi.id(context, "gms_certs", "array")).map { Base64.decode(it, Base64.DEFAULT) })
    }
}
