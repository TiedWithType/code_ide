package com.code.ide.update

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
 * Kanały aktualizacji (VERSIONING.md):
 * - stable – ostatni Release (`releases/latest`, tag vX.Y.Z), versionCode ze wzoru SemVer;
 * - daily – pre-release z tagiem `daily` (gałąź `daily`, GitHub Actions), versionCode i versionName w opisie
 *   (`versionCode: N`, `versionName: X.Y.0-daily.N`).
 * Plik: zasób `Code.IDE.apk`; SHA-256 z pola `digest` zasobu albo z opisu (`SHA-256: …`).
 * Bez Androida (testy hosta).
 */
object UpdateInfo {
    const val REPO = "TiedWithType/code_ide"
    const val ASSET = "Code.IDE.apk"
    const val STABLE = "stable"
    const val DAILY = "daily"
    const val MAX_SIZE = 32L * 1024 * 1024
    private const val DOWNLOAD = "https://github.com/$REPO/releases/download/"
    private const val NOTES_MAX = 6000

    fun apiUrl(channel: String): String =
        "https://api.github.com/repos/$REPO/releases/" + if (channel == DAILY) "tags/daily" else "latest"

    /** versionCode = 100000000 + MAJOR·1e6 + MINOR·1e3 + PATCH dla „X.Y.Z” (z „v” i bez sufiksu); inaczej null. */
    fun versionCode(name: String): Long? {
        val m = Regex("^v?(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})(?:$|[-+])").find(name.trim()) ?: return null
        val (a, b, c) = m.destructured
        return 100_000_000L + a.toLong() * 1_000_000 + b.toLong() * 1_000 + c.toLong()
    }

    /** Daily: kod wersji docelowej X.Y.0 − 500 + n (n = 1…499) – zawsze poniżej X.Y.0, powyżej X.(Y−1).PATCH ≤ 499. */
    fun dailyCode(target: String, n: Int): Long? {
        val base = versionCode(target) ?: return null
        if (n !in 1..499 || base % 1000 != 0L) return null
        return base - 500 + n
    }

    fun isDaily(code: Long): Boolean = code % 1000 >= 500

    /**
     * Odpowiedź API GitHub dla jednego wydania → [Release]; null: szkic, brak pliku, obcy adres, zły rozmiar, brak SHA-256,
     * kod niezgodny z kanałem. AUD3-1: linie techniczne opisu tylko jako całe wiersze, liczy się ostatnie wystąpienie
     * (tematy commitów w opisie daily nie podmienią wersji ani skrótu).
     */
    fun parse(json: String, channel: String = STABLE): Release? {
        val o = JSONObject(json)
        if (o.optBoolean("draft")) return null
        val body = o.optString("body", "").replace("\r", "")
        val tag = o.optString("tag_name", "")
        val code = field(body, "versionCode", "(\\d{9})")?.toLong() ?: versionCode(tag) ?: return null
        val name = field(body, "versionName", "([0-9A-Za-z.+-]+)") ?: tag.removePrefix("v")
        if (channel == DAILY) {   // AUD3-6: daily = kod −500+N i nazwa X.Y.0-daily.N zgodna z kodem
            if (!isDaily(code) || dailyCode(name.substringBefore("-daily."), name.substringAfter("-daily.", "").toIntOrNull() ?: -1) != code) return null
        } else if (isDaily(code) || versionCode(name) != code) return null
        val assets = o.optJSONArray("assets") ?: return null
        var asset: JSONObject? = null
        for (i in 0 until assets.length()) assets.optJSONObject(i)?.takeIf { it.optString("name") == ASSET }?.let { asset = it }
        val a = asset ?: return null
        val url = a.optString("browser_download_url", "")
        if (!url.startsWith(DOWNLOAD) || url.contains("..")) return null
        val size = a.optLong("size", -1)
        if (size <= 0 || size > MAX_SIZE) return null
        val sha = a.optString("digest", "").removePrefix("sha256:").lowercase().takeIf { SHA.matches(it) }
            ?: field(body, "SHA-256", "([0-9a-fA-F]{64})")?.lowercase()
            ?: return null   // AUD3-9: bez skrótu nie instalujemy
        return Release(name, code, notes(body), url, size, sha)
    }

    /** Wartość z wiersza „klucz: wartość” (cały wiersz, ostatni pasujący). */
    private fun field(body: String, key: String, value: String): String? =
        Regex("(?m)^\\s*" + Regex.escape(key) + "[:=]\\s*" + value + "\\s*$").findAll(body).lastOrNull()?.groupValues?.get(1)

    /** Dozwolone hosty pobierania po przekierowaniach (github.com → objects/release-assets.githubusercontent.com). */
    fun allowedHost(host: String?): Boolean {
        val h = host?.lowercase() ?: return false
        return h == "github.com" || h.endsWith(".githubusercontent.com")
    }

    /** Opis wydania bez wierszy technicznych i komentarzy HTML, skrócony. */
    fun notes(body: String): String {
        val text = body.replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            .lines().filterNot { Regex("^\\s*(versionCode|versionName|SHA-256)\\b", RegexOption.IGNORE_CASE).containsMatchIn(it) }
            .joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
        return if (text.length > NOTES_MAX) text.substring(0, NOTES_MAX).trimEnd() + "…" else text
    }

    fun newer(r: Release, current: Long): Boolean = r.code > current

    private val SHA = Regex("[0-9a-f]{64}")
}
