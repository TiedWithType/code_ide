package com.code.ide.plugin

import android.content.Context
import android.content.SharedPreferences
import android.preference.PreferenceManager
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.Https
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/**
 * Repozytoria pluginów: [PluginCatalog.DEFAULT] i dodane przez użytkownika. Ostatnio pobrany spis każdego jest w pamięci podręcznej,
 * więc lista i aktualizacje są widoczne także bez internetu; sieć tylko w [refresh], [certificate], [catalog] i [download].
 * Pliki spisów czyta, zapisuje i usuwa jeden wątek ([disk]), w kolejności zleceń z wątku interfejsu; ekrany czekają na nie w [load].
 * SIGN-SERIAL: spis o numerze mniejszym niż już widziany jest odrzucany – stary, poprawnie podpisany spis nie przywróci starych pluginów.
 * PLUG-SIGN: kolejność jest stała – certyfikat, zgoda (odcisk zapisany przy adresie, oficjalny wbudowany), podpis, dopiero potem treść spisu.
 */
object PluginRepos {
    private const val KEY = "pluginRepositories"
    /** Adres → odcisk zaakceptowanego certyfikatu; z [BLOCKED] na początku = repozytorium ma teraz inny i czeka na nową zgodę. */
    private const val KEY_CERTS = "pluginRepositoryCerts"
    /** Adres → najwyższy przyjęty numer spisu ([PluginCatalog.serial]). */
    private const val KEY_SERIALS = "pluginRepositorySerials"
    /** Adresy wyłączone przełącznikiem: bez pobierania, wpisów i aktualizacji; certyfikat i spis zostają. */
    private const val KEY_OFF = "pluginRepositoriesOff"
    private const val BLOCKED = "!"
    /** Adresy przeniesione z folderu plugins/ do extensions/ (3.5.0). */
    private const val KEY_MOVED = "pluginRepositoriesMoved"
    const val MAX = 20
    /** Tylko wątek interfejsu; null = spisu nie ma albo jest zły. */
    private val loaded = HashMap<String, PluginCatalog?>()
    private val disk = Executors.newSingleThreadExecutor { r -> Thread(r, "PluginCatalogFiles").apply { isDaemon = true } }

    private var moved = false

    private fun prefs(c: Context): SharedPreferences {
        val p = PreferenceManager.getDefaultSharedPreferences(c)
        if (!moved) { moved = true; if (!p.getBoolean(KEY_MOVED, false)) move(c.applicationContext) }
        return p
    }

    /** Raz, przed pierwszym użyciem: zapisane adresy z certyfikatami, numerami spisów i wyłącznikami dostają nowy folder, spisy nową nazwę pliku. */
    private fun move(c: Context) {
        val old = custom(c); val e = prefs(c).edit()
        e.putString(KEY, JSONArray(old.map(PluginCatalog::moved).distinct()).toString())
        val addresses = old.toMutableSet()
        for (key in listOf(KEY_CERTS, KEY_SERIALS, KEY_OFF)) {
            val m = map(c, key); val out = JSONObject()
            for (a in m.keys()) { addresses.add(a); out.put(PluginCatalog.moved(a), m.get(a)) }
            e.putString(key, out.toString())
        }
        e.putBoolean(KEY_MOVED, true).apply()
        val files = addresses.filter { PluginCatalog.moved(it) != it }.map { file(c, it) to file(c, PluginCatalog.moved(it)) }
        disk.execute { for ((from, to) in files) from.renameTo(to) }
    }

    /** Dodane przez użytkownika. */
    fun custom(c: Context): List<String> = try {
        val a = JSONArray(prefs(c).getString(KEY, "[]"))
        (0 until a.length()).mapNotNull { a.opt(it) as? String }
    } catch (e: JSONException) { emptyList() }

    fun all(c: Context): List<String> = listOf(PluginCatalog.DEFAULT) + custom(c)

    fun isEnabled(c: Context, address: String) = !map(c, KEY_OFF).has(address)
    fun setEnabled(c: Context, address: String, on: Boolean) = put(c, KEY_OFF, address, if (on) null else true)
    fun enabled(c: Context): List<String> = map(c, KEY_OFF).let { off -> all(c).filterNot { off.has(it) } }

    private fun save(c: Context, list: List<String>) = prefs(c).edit().putString(KEY, JSONArray(list).toString()).apply()

    private fun map(c: Context, key: String): JSONObject = try { JSONObject(prefs(c).getString(key, "{}")!!) } catch (e: JSONException) { JSONObject() }
    private fun put(c: Context, key: String, address: String, value: Any?) = prefs(c).edit().putString(key, map(c, key).put(address, value).toString()).apply()   // null usuwa wpis

    private fun certs(c: Context) = map(c, KEY_CERTS)
    private fun pin(c: Context, address: String, value: String?) = put(c, KEY_CERTS, address, value)

    /** Odcisk zaakceptowanego certyfikatu; null = repozytorium zablokowane do zgody użytkownika. */
    fun trusted(c: Context, address: String): String? =
        if (address == PluginCatalog.DEFAULT) PluginCert.OFFICIAL else certs(c).optString(address).takeIf { it.isNotEmpty() && !it.startsWith(BLOCKED) }

    /** Był zaakceptowany inny certyfikat niż obecny. */
    fun changed(c: Context, address: String) = certs(c).optString(address).startsWith(BLOCKED)

    private fun block(c: Context, address: String) {
        trusted(c, address)?.let { pin(c, address, BLOCKED + it) }
        forget(c, address)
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
        put(c, KEY_SERIALS, address, null)
        put(c, KEY_OFF, address, null)
        forget(c, address)
    }

    private fun forget(c: Context, address: String) {
        loaded.remove(address)
        val f = file(c, address)
        disk.execute { f.delete() }
    }

    /** Pełny skrót adresu w nazwie: przy skróconym obce repozytorium mogłoby dobrać adres tak, by nadpisać spis oficjalnego. */
    private fun file(c: Context, address: String) = File(File(c.cacheDir, "catalogs"), PluginCert.sha256(address.toByteArray()) + ".json")

    /** Ostatnio pobrany spis, o ile jest już w pamięci ([load]). */
    fun cached(c: Context, address: String): PluginCatalog? = if (trusted(c, address) == null) null else loaded[address]

    /** true = spisy są w pamięci; false = są czytane z plików, a [done] zostanie wywołane na wątku interfejsu (potem [load] zwraca true). */
    fun load(c: Context, done: () -> Unit): Boolean {
        val app = c.applicationContext
        val files = all(app).filter { it !in loaded && trusted(app, it) != null }.map { it to file(app, it) }
        if (files.isEmpty()) return true
        disk.execute {
            val read = files.map { (address, f) ->
                address to try { f.takeIf { it.isFile }?.let { PluginCatalog.parse(it.readText(), address) } } catch (e: Exception) { null }
            }
            Ui.main.post {   // nowszy spis z sieci i cofnięta w tym czasie zgoda mają pierwszeństwo
                for ((address, catalog) in read) if (address !in loaded && trusted(app, address) != null) loaded[address] = catalog
                done()
            }
        }
        return false
    }

    private fun store(c: Context, catalog: PluginCatalog, text: String) {
        loaded[catalog.address] = catalog
        put(c, KEY_SERIALS, catalog.address, catalog.serial)
        val f = file(c, catalog.address)
        disk.execute {
            try { f.parentFile?.mkdirs(); f.writeText(text) } catch (e: IOException) { AppLog.w("CodeIDE", "spis pluginów", e) }
        }
    }

    /** Nowsze wersje zainstalowanych pluginów według ostatnio pobranych spisów (pierwsze repozytorium z danym pluginem). */
    fun updates(c: Context): Map<String, PluginCatalog.Entry> {
        val installed = Plugins.store(c).list().filterNot { it.flags.builtin }.associate { it.id to it.manifest.version }
        return entries(c, enabled(c)).map { it.second }.filter { it.updates(installed[it.id]) }.associateBy { it.id }
    }

    /**
     * Pluginy z podanych repozytoriów bez powtórzeń – przy tym samym autorze i nazwie wygrywa wcześniejsze repozytorium. Autora „Code IDE” może
     * podać tylko repozytorium z oficjalnym certyfikatem, inaczej obce podsunęłoby własną „aktualizację” rozszerzeń Code IDE.
     */
    fun entries(c: Context, addresses: List<String>): List<Pair<PluginCatalog, PluginCatalog.Entry>> =
        addresses.mapNotNull { cached(c, it) }.flatMap { r -> r.entries.filter { !it.official || trusted(c, r.address) == PluginCert.OFFICIAL }.map { r to it } }.distinctBy { it.second.id }

    /** Treść pliku (wątek w tle); null = nie ma go pod tym adresem. Połączenie zostaje otwarte dla kolejnych plików z tego samego hosta. */
    private fun get(address: String, max: Long, cancelled: () -> Boolean): ByteArray? {
        val conn = Https.open(address, 20000) { !it.isNullOrEmpty() } ?: throw IOException("address")
        try {
            if (conn.responseCode != 200) { conn.disconnect(); if (conn.responseCode == 404) return null; throw IOException("HTTP ${conn.responseCode}") }
            val b = java.io.ByteArrayOutputStream()
            conn.inputStream.use { Https.copy(it, b, max, cancelled) }
            return b.toByteArray()
        } catch (e: IOException) { conn.disconnect(); throw e }
    }

    /** Certyfikat i spis to małe pliki – serwer wysyłający po bajcie nie może zatrzymać odświeżania pozostałych repozytoriów. */
    private fun small(address: String, max: Long): ByteArray? {
        val start = System.nanoTime()
        return get(address, max) { System.nanoTime() - start > 45_000_000_000L }
    }

    private fun attempt(tooLarge: String, work: () -> Any): Any = try { work() } catch (e: Https.TooLarge) { tooLarge } catch (e: Exception) {
        AppLog.w("CodeIDE", "spis pluginów", e); "catalog_err_offline"
    }

    /** Krok 1 (wątek w tle): [PluginCert] repozytorium albo klucz napisu z powodem; spis nie jest jeszcze pobierany. */
    fun certificate(address: String): Any = attempt("catalog_err_cert_bad") {
        small(PluginCatalog.certificate(address), PluginCert.MAX_SIZE)?.let { PluginCert.parse(it) } ?: "catalog_err_cert_missing"
    }

    /** Krok 2, po akceptacji [cert]: spis i jego treść albo klucz napisu z powodem; treść jest czytana dopiero po sprawdzeniu podpisu. */
    fun catalog(address: String, cert: PluginCert): Any = attempt("catalog_err_bad") {
        val list = PluginCatalog.list(address)
        val data = small(list, PluginCatalog.MAX_SIZE)
        val signature = try { small("$list.sig", PluginCert.MAX_SIGNATURE) } catch (e: Https.TooLarge) { null }
        if (data == null) "catalog_err_missing"
        else if (signature == null || !cert.signed(data, signature)) "catalog_err_signature"
        else { val text = String(data, Charsets.UTF_8); PluginCatalog.parse(text, address)?.let { it to text } ?: "catalog_err_bad" }
    }

    private fun fetch(address: String, trusted: String?): Any {
        if (trusted == null) return "catalog_err_untrusted"
        val cert = certificate(address)
        return if (cert !is PluginCert) cert else if (cert.fingerprint != trusted) "catalog_err_changed" else catalog(address, cert)
    }

    /** Trwające odświeżanie (wątek interfejsu); wynik dostaje ostatni ekran, który o niego poprosił – także po obrocie. */
    private var waiting: ((Map<String, String>) -> Unit)? = null
    val refreshing get() = waiting != null

    /** Odświeża spisy; [done] na wątku interfejsu: adres → klucz błędu. Drugie wywołanie w trakcie tylko podmienia [done]. */
    fun refresh(c: Context, addresses: List<String>, done: (Map<String, String>) -> Unit) {
        val running = refreshing
        waiting = done
        if (running) return
        val app = c.applicationContext
        val pins = addresses.map { it to trusted(app, it) }
        Thread({
            val results = pins.map { (address, pin) -> address to fetch(address, pin) }
            Ui.main.post {
                val errors = LinkedHashMap<String, String>()
                for ((address, result) in results) {
                    val r = if (result is Pair<*, *> && (result.first as PluginCatalog).serial < map(app, KEY_SERIALS).optLong(address)) "catalog_err_old" else result
                    if (trusted(app, address) != pins.first { it.first == address }.second) continue   // w trakcie zmieniono zgodę albo usunięto repozytorium
                    if (r is String) {
                        errors[address] = r
                        // oficjalne zostaje przy spisie sprawdzonym wcześniej; w obcym nowy certyfikat wymaga nowej zgody
                        if (r == "catalog_err_changed" && address != PluginCatalog.DEFAULT) block(app, address)
                    } else if (address in all(app)) { val (catalog, text) = r as Pair<*, *>; store(app, catalog as PluginCatalog, text as String) }
                }
                waiting?.let { waiting = null; it(errors) }
            }
        }, "PluginCatalogs").start()
    }

    /** Pliki pluginu zgodne z podpisanym spisem, złożone w ZIP [out] (wątek w tle); rzuca [PluginError]. */
    fun download(e: PluginCatalog.Entry, out: File, cancelled: () -> Boolean) {
        try {
            out.outputStream().use { o -> e.zip(o) { address, max ->
                try { get(address, max, cancelled) ?: throw IOException("404") }
                catch (x: Https.TooLarge) { throw PluginError("limit", detail = "zip") } catch (x: IOException) {
                    AppLog.w("CodeIDE", "pobieranie pluginu", x)
                    throw PluginError("download")
                }
            } }
        } catch (x: PluginError) { throw x }   // suma, limit, sieć – z własnym powodem; reszta to zapis pliku
        catch (x: IOException) { AppLog.w("CodeIDE", "pobieranie pluginu", x); throw PluginError("save") }
    }
}
