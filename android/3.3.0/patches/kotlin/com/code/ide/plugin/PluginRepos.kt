package com.code.ide.plugin

import android.content.Context
import android.preference.PreferenceManager
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.Https
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Repozytoria pluginów: [PluginCatalog.DEFAULT] i dodane przez użytkownika. Ostatnio pobrany spis każdego jest w pamięci podręcznej,
 * więc lista i aktualizacje są widoczne także bez internetu; sieć tylko w [refresh], [certificate], [catalog] i [download].
 * PLUG-SIGN: kolejność jest stała – certyfikat, zgoda (odcisk zapisany przy adresie, oficjalny wbudowany), podpis, dopiero potem treść spisu.
 */
object PluginRepos {
    private const val KEY = "pluginRepositories"
    /** Adres → odcisk zaakceptowanego certyfikatu; z [BLOCKED] na początku = repozytorium ma teraz inny i czeka na nową zgodę. */
    private const val KEY_CERTS = "pluginRepositoryCerts"
    private const val BLOCKED = "!"
    const val MAX = 20
    private val loaded = HashMap<String, PluginCatalog?>()

    private fun prefs(c: Context) = PreferenceManager.getDefaultSharedPreferences(c)

    /** Dodane przez użytkownika. */
    fun custom(c: Context): List<String> = try {
        val a = JSONArray(prefs(c).getString(KEY, "[]"))
        (0 until a.length()).mapNotNull { a.opt(it) as? String }
    } catch (e: JSONException) { emptyList() }

    fun all(c: Context): List<String> = listOf(PluginCatalog.DEFAULT) + custom(c)

    private fun save(c: Context, list: List<String>) = prefs(c).edit().putString(KEY, JSONArray(list).toString()).apply()

    private fun certs(c: Context): JSONObject = try { JSONObject(prefs(c).getString(KEY_CERTS, "{}")!!) } catch (e: JSONException) { JSONObject() }

    private fun pin(c: Context, address: String, value: String?) =
        prefs(c).edit().putString(KEY_CERTS, certs(c).put(address, value).toString()).apply()   // null usuwa wpis

    /** Odcisk zaakceptowanego certyfikatu; null = repozytorium zablokowane do zgody użytkownika. */
    fun trusted(c: Context, address: String): String? =
        if (address == PluginCatalog.DEFAULT) PluginCert.OFFICIAL else certs(c).optString(address).takeIf { it.isNotEmpty() && !it.startsWith(BLOCKED) }

    /** Był zaakceptowany inny certyfikat niż obecny. */
    fun changed(c: Context, address: String) = certs(c).optString(address).startsWith(BLOCKED)

    private fun block(c: Context, address: String) {
        trusted(c, address)?.let { pin(c, address, BLOCKED + it) }
        loaded.remove(address); file(c, address).delete()
    }

    /** Po akceptacji [cert] i sprawdzeniu podpisu spisu. */
    fun add(c: Context, cert: PluginCert, catalog: PluginCatalog, text: String) {
        pin(c, catalog.address, cert.fingerprint)
        store(c, catalog, text)
        if (catalog.address !in all(c)) save(c, custom(c) + catalog.address)
    }

    fun remove(c: Context, address: String) {
        save(c, custom(c) - address)
        pin(c, address, null)
        loaded.remove(address); file(c, address).delete()
    }

    private fun file(c: Context, address: String) = File(File(c.cacheDir, "catalogs"), PluginManifest.idOf("", address) + ".json")

    /** Ostatnio pobrany spis (wątek interfejsu). */
    fun cached(c: Context, address: String): PluginCatalog? = if (trusted(c, address) == null) null else loaded.getOrPut(address) {
        try { file(c, address).takeIf { it.isFile }?.let { PluginCatalog.parse(it.readText(), address) } } catch (e: IOException) { null }
    }

    private fun store(c: Context, catalog: PluginCatalog, text: String) {
        loaded[catalog.address] = catalog
        try {
            val f = file(c, catalog.address); f.parentFile?.mkdirs(); f.writeText(text)
        } catch (e: IOException) { AppLog.w("CodeIDE", "spis pluginów", e) }
    }

    /** Nowsze wersje zainstalowanych pluginów według ostatnio pobranych spisów (pierwsze repozytorium z danym pluginem). */
    fun updates(c: Context): Map<String, PluginCatalog.Entry> {
        val installed = Plugins.store(c).list().filterNot { it.manifest.integrated }.associate { it.id to it.manifest.version }
        return entries(c, all(c)).map { it.second }.filter { it.updates(installed[it.id]) }.associateBy { it.id }
    }

    /** Pluginy z podanych repozytoriów bez powtórzeń – przy tym samym autorze i nazwie wygrywa wcześniejsze repozytorium. */
    fun entries(c: Context, addresses: List<String>): List<Pair<PluginCatalog, PluginCatalog.Entry>> =
        addresses.mapNotNull { cached(c, it) }.flatMap { r -> r.entries.map { r to it } }.distinctBy { it.second.id }

    /** Treść pliku (wątek w tle); null = nie ma go pod tym adresem. */
    private fun get(address: String, max: Long): ByteArray? {
        val conn = Https.open(address, 20000) { !it.isNullOrEmpty() } ?: throw IOException("address")
        try {
            if (conn.responseCode == 404) return null
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
            val b = java.io.ByteArrayOutputStream()
            conn.inputStream.use { Https.copy(it, b, max) }
            return b.toByteArray()
        } finally { conn.disconnect() }
    }

    private fun attempt(tooLarge: String, work: () -> Any): Any = try { work() } catch (e: Https.TooLarge) { tooLarge } catch (e: Exception) {
        AppLog.w("CodeIDE", "spis pluginów", e); "catalog_err_offline"
    }

    /** Krok 1 (wątek w tle): [PluginCert] repozytorium albo klucz napisu z powodem; config.json nie jest jeszcze pobierany. */
    fun certificate(address: String): Any = attempt("catalog_err_cert_bad") {
        get(PluginCatalog.certificate(address), PluginCert.MAX_SIZE)?.let { PluginCert.parse(it) } ?: "catalog_err_cert_missing"
    }

    /** Krok 2, po akceptacji [cert]: spis i jego treść albo klucz napisu z powodem; treść jest czytana dopiero po sprawdzeniu podpisu. */
    fun catalog(address: String, cert: PluginCert): Any = attempt("catalog_err_bad") {
        val data = get(address, PluginCatalog.MAX_SIZE)
        val signature = try { get("$address.sig", PluginCert.MAX_SIGNATURE) } catch (e: Https.TooLarge) { null }
        if (data == null) "catalog_err_missing"
        else if (signature == null || !cert.signed(data, signature)) "catalog_err_signature"
        else { val text = String(data, Charsets.UTF_8); PluginCatalog.parse(text, address)?.let { it to text } ?: "catalog_err_bad" }
    }

    private fun fetch(address: String, trusted: String?): Any {
        if (trusted == null) return "catalog_err_untrusted"
        val cert = certificate(address)
        return if (cert !is PluginCert) cert else if (cert.fingerprint != trusted) "catalog_err_changed" else catalog(address, cert)
    }

    /** Odświeża spisy; [done] na wątku interfejsu: adres → klucz błędu. */
    fun refresh(c: Context, addresses: List<String>, done: (Map<String, String>) -> Unit) {
        val app = c.applicationContext
        val pins = addresses.map { it to trusted(app, it) }
        Thread({
            val results = pins.map { (address, pin) -> address to fetch(address, pin) }
            Ui.main.post {
                val errors = LinkedHashMap<String, String>()
                for ((address, r) in results) {
                    if (r is String) {
                        errors[address] = r
                        // oficjalne zostaje przy spisie sprawdzonym wcześniej; w obcym nowy certyfikat wymaga nowej zgody
                        if (r == "catalog_err_changed" && address != PluginCatalog.DEFAULT) block(app, address)
                    } else if (address in all(app)) { val (catalog, text) = r as Pair<*, *>; store(app, catalog as PluginCatalog, text as String) }
                }
                done(errors)
            }
        }, "PluginCatalogs").start()
    }

    /** ZIP pluginu do pliku (wątek w tle), zgodny z SHA-256 z podpisanego spisu; rzuca [PluginError]. */
    fun download(e: PluginCatalog.Entry, out: File, cancelled: () -> Boolean) {
        try {
            val conn = Https.open(e.url, 30000) { !it.isNullOrEmpty() } ?: throw IOException("address")
            try {
                if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
                val md = java.security.MessageDigest.getInstance("SHA-256")
                conn.inputStream.use { i -> java.security.DigestOutputStream(out.outputStream(), md).use { Https.copy(i, it, PluginArchive.MAX_ZIP, cancelled) } }
                if (PluginCert.hex(md.digest()) != e.sha256) throw PluginError("checksum")
            } finally { conn.disconnect() }
        } catch (x: Https.TooLarge) { throw PluginError("limit", detail = "zip") } catch (x: PluginError) { throw x } catch (x: IOException) {
            AppLog.w("CodeIDE", "pobieranie pluginu", x)
            throw PluginError("download")
        }
    }
}
