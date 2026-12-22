package com.code.ide.plugin

import android.content.Context
import android.preference.PreferenceManager
import com.code.ide.ui.Ui
import com.code.ide.util.AppLog
import com.code.ide.util.Https
import org.json.JSONArray
import org.json.JSONException
import java.io.File
import java.io.IOException

/**
 * Repozytoria pluginów: [PluginCatalog.DEFAULT] i dodane przez użytkownika. Ostatnio pobrany spis każdego jest w pamięci podręcznej,
 * więc lista i aktualizacje są widoczne także bez internetu; sieć tylko w [refresh] i [fetch].
 */
object PluginRepos {
    private const val KEY = "pluginRepositories"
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

    fun add(c: Context, catalog: PluginCatalog, text: String) {
        store(c, catalog, text)
        if (catalog.address !in all(c)) save(c, custom(c) + catalog.address)
    }

    fun remove(c: Context, address: String) {
        save(c, custom(c) - address)
        loaded.remove(address); file(c, address).delete()
    }

    private fun file(c: Context, address: String) = File(File(c.cacheDir, "catalogs"), PluginManifest.idOf("", address) + ".json")

    /** Ostatnio pobrany spis (wątek interfejsu). */
    fun cached(c: Context, address: String): PluginCatalog? = loaded.getOrPut(address) {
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

    /** Pobranie spisu (wątek w tle): spis i jego treść albo klucz napisu z powodem. */
    fun fetch(address: String): Any = try {
        val conn = Https.open(address, 20000) { !it.isNullOrEmpty() }
        if (conn == null) "catalog_err_offline" else try {
            if (conn.responseCode == 404) "catalog_err_missing"
            else if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
            else {
                val b = java.io.ByteArrayOutputStream()
                conn.inputStream.use { Https.copy(it, b, PluginCatalog.MAX_SIZE) }
                val text = b.toString("UTF-8")
                PluginCatalog.parse(text, address)?.let { it to text } ?: "catalog_err_bad"
            }
        } finally { conn.disconnect() }
    } catch (e: Https.TooLarge) { "catalog_err_bad" } catch (e: Exception) {
        AppLog.w("CodeIDE", "spis pluginów", e); "catalog_err_offline"
    }

    /** Odświeża spisy; [done] na wątku interfejsu: adres → klucz błędu. */
    fun refresh(c: Context, addresses: List<String>, done: (Map<String, String>) -> Unit) {
        val app = c.applicationContext
        Thread({
            val results = addresses.map { it to fetch(it) }
            Ui.main.post {
                val errors = LinkedHashMap<String, String>()
                for ((address, r) in results) {
                    if (r is String) errors[address] = r
                    else if (address in all(app)) { val (catalog, text) = r as Pair<*, *>; store(app, catalog as PluginCatalog, text as String) }
                }
                done(errors)
            }
        }, "PluginCatalogs").start()
    }

    /** ZIP pluginu do pliku (wątek w tle); rzuca [PluginError]. */
    fun download(e: PluginCatalog.Entry, out: File, cancelled: () -> Boolean) {
        try {
            val conn = Https.open(e.url, 30000) { !it.isNullOrEmpty() } ?: throw IOException("address")
            try {
                if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
                conn.inputStream.use { i -> out.outputStream().use { Https.copy(i, it, PluginArchive.MAX_ZIP, cancelled) } }
            } finally { conn.disconnect() }
        } catch (x: Https.TooLarge) { throw PluginError("limit", detail = "zip") } catch (x: IOException) {
            AppLog.w("CodeIDE", "pobieranie pluginu", x)
            throw PluginError("download")
        }
    }
}
