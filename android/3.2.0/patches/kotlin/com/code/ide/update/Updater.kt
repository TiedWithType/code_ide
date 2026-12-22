package com.code.ide.update

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.preference.PreferenceManager
import android.provider.Settings
import android.widget.Toast
import com.code.ide.preview.PreviewActivity
import com.code.ide.ui.AppUi
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Aktualizacje z GitHub Releases (ekran Ustawienia → Aktualizacje, arkusz „Więcej”, sprawdzenie przy starcie raz na dobę).
 * Kanał stable, tryb „pytaj” (ekran ze zmianami i przyciskiem „Aktualizuj”) albo „automatycznie” (pobranie i instalacja
 * w tle bez pytania – Android 12+ pozwala aplikacji aktualizować samą siebie po jednorazowej zgodzie na instalowanie
 * aplikacji z tego źródła). Przed instalacją: rozmiar, SHA-256 (wymagany), pakiet, versionCode i certyfikat podpisu
 * pobranego APK = zainstalowanej aplikacji. Po aktualizacji system zamyka aplikację; [UpdateReceiver] pokazuje
 * powiadomienie „Zaktualizowano – otwórz” (Android nie pozwala uruchomić aktywności z tła).
 */
object Updater {
    const val KEY_MODE = "updateMode"
    const val KEY_ON_START = "updateOnStart"
    const val MODE_ASK = "ask"
    const val MODE_AUTO = "auto"
    private const val KEY_LAST = "updateLastCheck"
    private const val KEY_SKIPPED = "updateSkipped"
    private const val KEY_PENDING = "updatePending"
    private const val DAY = 24L * 60 * 60 * 1000
    private const val TAG = "CodeIDE"
    private const val API_MAX = 1 shl 20
    /** AUD3-7: jedna instalacja naraz (start + „Aktualizuj”). */
    private val installing = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Trwa pobieranie lub instalacja (cache/update w użyciu). */
    val busy: Boolean get() = installing.get()

    sealed class Result {
        class UpToDate(val name: String) : Result()
        class Available(val release: Release) : Result()
        class Failed(val message: String) : Result()
    }

    private fun prefs(c: Context) = PreferenceManager.getDefaultSharedPreferences(c)
    fun mode(c: Context): String = prefs(c).getString(KEY_MODE, MODE_ASK) ?: MODE_ASK
    fun lastCheck(c: Context): Long = prefs(c).getLong(KEY_LAST, 0)

    fun currentCode(c: Context): Long = c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode
    fun currentName(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "?"

    private fun t(c: Context, name: String, vararg args: Any?) = AppUi.text(c, name, *args)

    /** Sprawdzenie w tle (wątek sieciowy), wynik na wątku UI. */
    fun check(c: Context, done: (Result) -> Unit) {
        val app = c.applicationContext
        Thread({
            val r = try {
                val json = fetch(UpdateInfo.apiUrl())
                prefs(app).edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()
                val rel = json?.let { UpdateInfo.parse(it) }
                val cur = currentCode(app)
                val installed = if (rel != null && rel.code == cur) installedSha(app) else null   // UPD2: skrót liczony tylko przy tej samej wersji
                when {
                    json == null -> Result.Failed(t(app, "update_no_release"))
                    rel == null -> Result.Failed(t(app, "update_bad_release"))
                    UpdateInfo.offer(rel, cur, installed) -> Result.Available(rel)
                    else -> Result.UpToDate(currentName(app))
                }
            } catch (e: Exception) {
                AppLog.w(TAG, "update check", e)
                Result.Failed(t(app, "update_network_error"))
            }
            Ui.main.post { done(r) }
        }, "update-check").start()
    }

    /** Stały opis wydania dla bieżąco zainstalowanej wersji (pobierany z jego taga stable). */
    fun currentNotes(c: Context, done: (String) -> Unit) {
        val app = c.applicationContext
        val name = currentName(app)
        Thread({
            val notes = try {
                fetch(UpdateInfo.tagApiUrl(name))?.let { UpdateInfo.parse(it)?.notes }
                    ?: t(app, "update_no_notes")
            } catch (e: Exception) {
                t(app, "update_network_error")
            }
            Ui.main.post { done(notes) }
        }, "release-notes").start()
    }

    /** JSON wydania; null przy 404 (kanał bez wydania). */
    private fun fetch(url: String): String? {
        val conn = open(url, 15000, "application/vnd.github+json") { it.equals("api.github.com", true) } ?: throw IOException("host")
        try {
            if (conn.responseCode == 404) return null
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
            return conn.inputStream.use { input ->   // AUD3-12: odpowiedź API najwyżej 1 MB
                val b = java.io.ByteArrayOutputStream(); val buf = ByteArray(16384)
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    b.write(buf, 0, n); if (b.size() > API_MAX) throw IOException("response too large")
                }
                b.toString("UTF-8")
            }
        } finally {
            conn.disconnect()
        }
    }

    /** Przy starcie edytora: po aktualizacji krótka informacja; sprawdzenie raz na dobę (gdy włączone). */
    @JvmStatic
    fun startup(a: Activity) {
        val p = prefs(a)
        val pending = p.getLong(KEY_PENDING, 0)
        if (pending != 0L) {
            p.edit().remove(KEY_PENDING).apply()
            if (currentCode(a) == pending) Toast.makeText(a, t(a, "update_done", currentName(a)), Toast.LENGTH_LONG).show()
        }
        if (!p.getBoolean(KEY_ON_START, true) || System.currentTimeMillis() - lastCheck(a) < DAY) return
        check(a) { r ->
            if (a.isFinishing || a.isDestroyed || r !is Result.Available) return@check
            if (p.getLong(KEY_SKIPPED, 0) == r.release.code) return@check
            if (mode(a) == MODE_AUTO && a.packageManager.canRequestPackageInstalls()) install(a, r.release, auto = true)
            else offer(a, r.release)
        }
    }

    /**
     * MD-VIEW: ekran „Dostępna wersja” ze zmianami z opisu wydania i przyciskiem „Aktualizuj”. Wyjście bez aktualizacji = odrzucenie
     * (ta wersja nie wraca przy starcie, „Sprawdź teraz” pokazuje ją nadal). Bez zgody na instalowanie ekran zostaje pod oknem z prośbą.
     */
    fun offer(a: Activity, r: Release) {
        val app = a.applicationContext
        PreviewActivity.notes(a, t(a, "update_available", r.name), r.notes.ifEmpty { t(a, "update_no_notes") },
            PreviewActivity.Button(t(a, "update_install"), left = { prefs(app).edit().putLong(KEY_SKIPPED, r.code).apply() }) { screen ->
                install(screen, r, auto = false)
                screen.packageManager.canRequestPackageInstalls()
            })
    }

    /** Pobranie, weryfikacja i instalacja; bez zgody na instalowanie – ekran systemowy z przełącznikiem. */
    fun install(a: Activity, r: Release, auto: Boolean) {
        if (!a.packageManager.canRequestPackageInstalls()) {
            AppUi.show(AppUi.title(AlertDialog.Builder(a), t(a, "update_permission_title"))
                .setMessage(t(a, "update_permission"))
                .setPositiveButton(t(a, "update_open_settings")) { _, _ ->
                    a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.packageName)))
                }
                .setNegativeButton(android.R.string.cancel, null))
            return
        }
        val app = a.applicationContext
        if (!installing.compareAndSet(false, true)) {
            Toast.makeText(a, t(a, "update_in_progress"), Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(a, t(a, "update_downloading", r.name), Toast.LENGTH_SHORT).show()
        Thread({
            val error = try {
                val apk = download(app, r)
                verify(app, apk, r)
                commit(app, apk, auto, r.code)
                null
            } catch (e: Exception) {
                AppLog.w(TAG, "update install", e)
                e as? UpdateError ?: UpdateError(t(app, "update_network_error"))
            } finally {
                installing.set(false)
            }
            if (error != null) Ui.main.post { Toast.makeText(app, error.message, Toast.LENGTH_LONG).show() }
        }, "update-install").start()
    }

    private class UpdateError(message: String) : Exception(message)

    /**
     * AUD4: połączenie z ręczną obsługą przekierowań (najwyżej 5) – każdy adres (https, host dozwolony przez [host]) sprawdzany
     * przed połączeniem. Null = adres niedozwolony.
     */
    private fun open(address: String, timeout: Int, accept: String? = null, host: (String?) -> Boolean): HttpURLConnection? {
        var url = URL(address)
        for (hop in 0..5) {
            if (url.protocol != "https" || !host(url.host)) return null
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000; readTimeout = timeout
                accept?.let { setRequestProperty("Accept", it) }
                setRequestProperty("User-Agent", "CodeIDE-updater")
                instanceFollowRedirects = false
            }
            val code = try { conn.responseCode } catch (e: IOException) { conn.disconnect(); throw e }
            if (code !in 300..399) return conn
            val next = conn.getHeaderField("Location")
            conn.disconnect()
            url = URL(url, next ?: throw IOException("HTTP $code"))
        }
        throw IOException("too many redirects")
    }

    private fun download(c: Context, r: Release): File {
        val dir = File(c.cacheDir, "update").apply { deleteRecursively(); mkdirs() }
        val out = File(dir, UpdateInfo.ASSET)
        val conn = open(r.url, 30000) { UpdateInfo.allowedHost(it) } ?: throw UpdateError(t(c, "update_verify_failed"))
        try {
            if (conn.responseCode != 200) throw UpdateError(t(c, "update_network_error"))
            var total = 0L
            conn.inputStream.use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(65536)
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        total += n
                        if (total > UpdateInfo.MAX_SIZE) throw UpdateError(t(c, "update_verify_failed"))
                        o.write(buf, 0, n)
                    }
                }
            }
            if (total != r.size) throw UpdateError(t(c, "update_verify_failed"))
        } finally {
            conn.disconnect()
        }
        return out
    }

    /** SHA-256 pliku (małe litery szesnastkowo). */
    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val buf = ByteArray(65536); while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** UPD2: SHA-256 zainstalowanego APK (pakiet bazowy) albo null, gdy nie da się odczytać – wtedy bez oferty tej samej wersji. */
    private fun installedSha(c: Context): String? = try { sha256(File(c.applicationInfo.sourceDir)) } catch (e: Exception) { AppLog.w(TAG, "installed sha", e); null }

    private fun verify(c: Context, apk: File, r: Release) {
        if (sha256(apk) != r.sha256) throw UpdateError(t(c, "update_verify_failed"))
        val pm = c.packageManager
        val info = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: throw UpdateError(t(c, "update_verify_failed"))
        val mine = pm.getPackageInfo(c.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        fun certs(i: android.content.pm.PackageInfo) = i.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet().orEmpty()
        if (info.packageName != c.packageName || info.longVersionCode != r.code || info.longVersionCode < mine.longVersionCode ||
            sameFile(c, info.longVersionCode, mine.longVersionCode, r) || certs(info).isEmpty() || certs(info) != certs(mine)) throw UpdateError(t(c, "update_verify_failed"))
    }

    /** UPD2: ta sama wersja jest dozwolona tylko dla innego pliku niż zainstalowany (nieczytelny zainstalowany = odrzucone). */
    private fun sameFile(c: Context, code: Long, mine: Long, r: Release): Boolean =
        code == mine && installedSha(c)?.equals(r.sha256, ignoreCase = true) != false

    private fun commit(c: Context, apk: File, auto: Boolean, code: Long) {
        val installer = c.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(c.packageName)
            setSize(apk.length())
            if (auto) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            if (Build.VERSION.SDK_INT >= 34) setPackageSource(PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
        }
        val id = installer.createSession(params)
        // przed commit: instalacja bez pytania może zamknąć proces zaraz po commit (informacja po aktualizacji)
        prefs(c).edit().putLong(KEY_PENDING, code).commit()
        try {   // AUD3-8: sesja porzucona i „oczekująca” wersja usunięta przy błędzie
            installer.openSession(id).use { s ->
                s.openWrite("base.apk", 0, apk.length()).use { o -> apk.inputStream().use { it.copyTo(o, 65536) }; s.fsync(o) }
                val status = Intent(c, UpdateReceiver::class.java).setAction(UpdateReceiver.ACTION_STATUS)
                val pi = PendingIntent.getBroadcast(c, id, status, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                s.commit(pi.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            prefs(c).edit().remove(KEY_PENDING).commit()
            throw e
        }
    }
}
