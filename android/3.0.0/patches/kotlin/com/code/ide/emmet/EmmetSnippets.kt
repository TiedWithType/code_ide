package com.code.ide.emmet

import android.content.Context
import com.code.ide.plugin.Plugins
import com.code.ide.util.AppLog
import org.json.JSONObject
import java.io.IOException

/** Snippety: własne (prefs „emmet”) złożone z warstwami pluginów ([layers]). */
object EmmetSnippets {
    const val PREFS = "emmet"
    private const val KEY_DATA = "snippets_v2" // nazwa historyczna; zawartość w formacie v3
    private const val KEY_ENGINE = "snippets"         // 1.x–2.x; już nieużywane
    private const val KEY_SCHEMA = "snippets_schema"

    private var cachedSource: String? = null
    private var cached: SnippetData? = null

    private var view: SnippetLayers? = null
    private var viewAt = -1
    private var engine: JSONObject? = null

    /** Własne + działające pluginy; złożone na nowo po zmianie którejkolwiek warstwy. Nie modyfikować. */
    @Synchronized
    fun layers(context: Context): SnippetLayers {
        val own = load(context)
        val store = Plugins.store(context)
        val generation = store.generation
        view?.let { if (it.own === own && viewAt == generation) return it }
        return SnippetLayers(own, store.layers()).also { view = it; viewAt = generation; engine = null }
    }

    /** Mapa dla silnika Emmet. */
    @JvmStatic
    @Synchronized
    fun get(context: Context): JSONObject {
        val effective = layers(context).effective
        return engine ?: effective.toEngine().also { engine = it }
    }

    /** Zapisana zmiana: [rejected] – cofnięte wpisy readonly; reszta służy do [undo]. */
    class Edit internal constructor(val rejected: Set<String>, internal val before: SnippetLayers.Split, internal val after: SnippetLayers)

    /**
     * Zmiana na świeżej kopii [SnippetLayers.effective] (ekran mógł być otwarty, gdy plugin włączono, wyłączono albo usunięto) i zapis:
     * własne osobno, zmiany w pluginach w ich stanie. Komunikat wyjątku to klucz napisu; po błędzie nic nie jest zmienione.
     */
    @Synchronized
    @Throws(IOException::class)
    fun edit(context: Context, moved: SnippetLayers.Move? = null, change: (SnippetData) -> Unit): Edit {
        val now = layers(context)
        val s = now.split(now.effective.copy().also(change), moved)
        val before = now.before(s)
        write(context, s, before)
        return Edit(s.rejected, before, layers(context))
    }

    /** Cofnąć można tylko ostatnią zmianę: późniejszy zapis albo zmiana pluginów zostałyby nadpisane. */
    fun canUndo(context: Context, e: Edit): Boolean = layers(context) === e.after

    @Synchronized
    @Throws(IOException::class)
    fun undo(context: Context, e: Edit): Boolean {
        if (!canUndo(context, e)) return false
        write(context, e.before, e.before)
        return true
    }

    private fun write(context: Context, s: SnippetLayers.Split, before: SnippetLayers.Split) {
        s.plugins.values.forEach { d -> d.limitError()?.let { throw IOException(it) } }
        val was = load(context)
        val own = s.own.toJson() != was.toJson()
        val store = Plugins.store(context)
        if (own) save(context, s.own)
        try {
            for ((id, data) in s.plugins) store.setSnippets(id, data)
        } catch (e: IOException) {
            AppLog.e("CodeIDE", "snippets", e)
            // zapis w połowie: z powrotem do stanu sprzed zmiany
            for ((id, data) in before.plugins) try { store.setSnippets(id, data) } catch (ignored: IOException) {}
            if (own) save(context, was)
            throw IOException("err_save")
        }
    }

    /** Własne wpisy (z pamięci podręcznej, gdy zapis się nie zmienił). Nie modyfikować – do zmian copy(). */
    @JvmStatic
    @Synchronized
    fun load(context: Context): SnippetData {
        val p = context.getSharedPreferences(PREFS, 0)
        val source = p.getString(KEY_DATA, null)
        cached?.let { if (source == cachedSource) return it }
        val data = SnippetData.fromStored(source)
        cachedSource = source
        cached = data
        return data
    }

    @JvmStatic
    @Synchronized
    @Throws(IOException::class)
    fun save(context: Context, data: SnippetData) {
        data.limitError()?.let { throw IOException(it) }
        val json = data.toJson()
        if (!context.getSharedPreferences(PREFS, 0).edit()
                .putString(KEY_DATA, json).remove(KEY_ENGINE).remove(KEY_SCHEMA).commit()
        ) throw IOException("err_save")
        cachedSource = json
        cached = SnippetData.fromStored(json)
    }

    /** Bloki kodu dostępne w składni dokumentu. */
    @JvmStatic
    fun blocks(context: Context, syntax: String?): Map<String, SnippetData.Entry> =
        layers(context).effective.textBlocks(CodeBlocks.languages(syntax))

    @JvmStatic
    fun enabled(context: Context, key: String): Boolean = context.getSharedPreferences(PREFS, 0).getBoolean(key, true)
}
