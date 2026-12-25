package com.code.ide.update

import com.code.ide.util.Config
import org.json.JSONObject

/** Wydanie z GitHub Releases gotowe do pobrania (adres zawsze z repozytorium projektu). */
data class Release(
    val name: String,
    val code: Long,
    val notes: String,
    val url: String,
    val size: Long,
    val sha256: String,
)

/**
 * Kanał stable: ostatni Release (`releases/latest`), versionCode ze wzoru SemVer. Od 4 numer jest bez zer na końcu („4”, „4.1”);
 * tag i wiersz versionName w opisie mają zawsze trzy liczby (v4.0.0), bo innych aplikacja do 3.5.0 nie przyjmuje.
 * Plik: zasób `Code.IDE.apk`; SHA-256 z pola `digest` zasobu albo z opisu (`SHA-256: …`).
 * Bez Androida (testy hosta).
 */
object UpdateInfo {
    const val REPO = Config.REPOSITORY
    const val ASSET = Config.APK
    const val MAX_SIZE = 32L * 1024 * 1024
    private const val DOWNLOAD = "https://github.com/$REPO/releases/download/"
    private val ASSET_PATH = Regex("v[0-9]+\\.[0-9]+\\.[0-9]+/" + Regex.escape(ASSET))
    private const val NOTES_MAX = 6000

    fun apiUrl(): String =
        "https://api.github.com/repos/$REPO/releases/latest"

    fun tagApiUrl(name: String): String =
        "https://api.github.com/repos/$REPO/releases/tags/v" + full(name.removePrefix("v").substringBefore('_'))   // bez „_revision-…” buildu testowego

    /** UPD-FILE: te same dane z pliku wydania (od 4.1.1) – zwykłe pobieranie, bez limitu zapytań API. */
    fun fileUrl(): String = "https://github.com/$REPO/releases/latest/download/${Config.UPDATE}"
    fun tagFileUrl(name: String): String = DOWNLOAD + tagApiUrl(name).substringAfterLast('/') + "/" + Config.UPDATE

    /**
     * JSON wydania z API, a gdy ono odmówi (limit na adres IP, 403/429) albo nie odpowie – z pliku wydania. [get] zwraca null przy 404:
     * z API = brak wydania, z pliku = wydanie bez niego, więc zostaje błąd API.
     */
    fun read(api: String, file: String, get: (String) -> String?): String? =
        try { get(api) } catch (e: java.io.IOException) { (try { get(file) } catch (e2: java.io.IOException) { null }) ?: throw e }

    /** „4” → „4.0.0” (tag); [short] odwrotnie. */
    fun full(name: String): String = (name.split('.') + listOf("0", "0")).take(3).joinToString(".")
    fun short(name: String): String = if (versionCode(name)?.let { it >= 104_000_000 } == true) name.removeSuffix(".0").removeSuffix(".0") else name

    /** versionCode = 100000000 + MAJOR·1e6 + MINOR·1e3 + PATCH dla „X”, „X.Y” i „X.Y.Z” (z „v” i bez sufiksu); inaczej null. */
    fun versionCode(name: String): Long? {
        val m = Regex("^v?(\\d{1,3})(?:\\.(\\d{1,3}))?(?:\\.(\\d{1,3}))?(?:$|[-+])").find(name.trim()) ?: return null
        val (a, b, c) = m.destructured
        return 100_000_000L + a.toLong() * 1_000_000 + (b.toLongOrNull() ?: 0) * 1_000 + (c.toLongOrNull() ?: 0)
    }

    /**
     * Odpowiedź API GitHub dla jednego wydania → [Release]; null: szkic, brak pliku, obcy adres, zły rozmiar, brak SHA-256,
     * kod niezgodny z wydaniem stable. Linie techniczne opisu są całymi wierszami; liczy się ostatnie wystąpienie.
     */
    fun parse(json: String): Release? {
        val o = JSONObject(json)
        if (o.optBoolean("draft")) return null
        val body = o.optString("body", "").replace("\r", "")
        val tag = o.optString("tag_name", "")
        val code = field(body, "versionCode", "(\\d{9})")?.toLong() ?: versionCode(tag) ?: return null
        val name = field(body, "versionName", "([0-9A-Za-z.+-]+)") ?: tag.removePrefix("v")
        if (versionCode(name) != code) return null
        val assets = o.optJSONArray("assets") ?: return null
        var asset: JSONObject? = null
        for (i in 0 until assets.length()) assets.optJSONObject(i)?.takeIf { it.optString("name") == ASSET }?.let { asset = it }
        val a = asset ?: return null
        val url = a.optString("browser_download_url", "")
        if (!url.startsWith(DOWNLOAD) || !ASSET_PATH.matches(url.removePrefix(DOWNLOAD))) return null   // AUD4: tylko <tag>/Code.IDE.apk
        val size = a.optLong("size", -1)
        if (size <= 0 || size > MAX_SIZE) return null
        val sha = a.optString("digest", "").removePrefix("sha256:").lowercase().takeIf { SHA.matches(it) }
            ?: field(body, "SHA-256", "([0-9a-fA-F]{64})")?.lowercase()
            ?: return null   // AUD3-9: bez skrótu nie instalujemy
        return Release(short(name), code, notes(body), url, size, sha)
    }

    /** Wartość z wiersza „klucz: wartość” (cały wiersz, ostatni pasujący). */
    private fun field(body: String, key: String, value: String): String? =
        Regex("(?m)^\\s*" + Regex.escape(key) + "[:=]\\s*" + value + "\\s*$").findAll(body).lastOrNull()?.groupValues?.get(1)

    /** Dozwolone hosty pobierania po przekierowaniach (github.com → objects/release-assets.githubusercontent.com). */
    fun allowedHost(host: String?): Boolean {
        val h = host?.lowercase() ?: return false
        return h == "github.com" || h == "objects.githubusercontent.com" || h == "release-assets.githubusercontent.com"
    }

    /** Opis wydania bez wierszy technicznych i komentarzy HTML, skrócony. */
    fun notes(body: String): String {
        val text = body.replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            .lines().filterNot { Regex("^\\s*(versionCode|versionName|SHA-256)\\b", RegexOption.IGNORE_CASE).containsMatchIn(it) }
            .joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
        return if (text.length > NOTES_MAX) text.substring(0, NOTES_MAX).trimEnd() + "…" else text
    }

    fun newer(r: Release, current: Long): Boolean = r.code > current

    /**
     * UPD2: oferta aktualizacji. Nowsza wersja albo ta sama wersja, ale inny plik (build testowy → wydanie stable):
     * SHA-256 zainstalowanego APK różni się od SHA-256 wydania. Bez SHA zainstalowanego (błąd odczytu) – tylko nowsza wersja.
     */
    fun offer(r: Release, current: Long, installedSha: String?): Boolean =
        newer(r, current) || (r.code == current && installedSha != null && !installedSha.equals(r.sha256, ignoreCase = true))

    private val SHA = Regex("[0-9a-f]{64}")
}
