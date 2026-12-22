package com.code.ide.emmet

import android.content.Context
import com.code.ide.plugin.Plugins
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

    /** Zapis zmienionej kopii [SnippetLayers.effective]: własne osobno, zmiany w pluginach w ich stanie. Zwraca cofnięte wpisy readonly. */
    @Synchronized
    @Throws(IOException::class)
    fun saveEdited(context: Context, edited: SnippetData): Set<String> {
        val s = layers(context).split(edited)
        if (s.plugins.values.any { it.count() > SnippetData.MAX_SNIPPETS }) throw IOException("err_limit")
        save(context, s.own)
        for ((id, data) in s.plugins) Plugins.store(context).setSnippets(id, data)
        return s.rejected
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
        if (data.count() > SnippetData.MAX_SNIPPETS) throw IOException("err_limit")
        if (data.totalChars() > SnippetData.MAX_TOTAL_CHARS) throw IOException("err_total")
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
