package com.code.ide.compat

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.preference.Preference
import org.json.JSONObject
import java.io.IOException

/** Przechowywanie snippetów (prefs „emmet”) i wejście do ekranu ustawień. */
object EmmetSnippets {
    const val PREFS = "emmet"
    private const val KEY_DATA = "snippets_v2" // nazwa historyczna; zawartość w formacie v3
    private const val KEY_ENGINE = "snippets"
    private const val KEY_SCHEMA = "snippets_schema"

    private var cachedSource: String? = null
    private var cached: SnippetData? = null

    /** Mapa dla silnika Emmet. */
    @JvmStatic
    fun get(context: Context): JSONObject = try {
        JSONObject(context.getSharedPreferences(PREFS, 0).getString(KEY_ENGINE, "{}") ?: "{}")
    } catch (e: Exception) {
        JSONObject()
    }

    /** Dane (z pamięci podręcznej, gdy zapis się nie zmienił). Nie modyfikować – do zmian copy(). */
    @JvmStatic
    @Synchronized
    fun load(context: Context): SnippetData {
        val p = context.getSharedPreferences(PREFS, 0)
        val source = p.getString(KEY_DATA, null)
        cached?.let { if (source == cachedSource) return it }
        val data = SnippetData.fromStored(source, p.getString(KEY_ENGINE, null))
        cachedSource = source
        cached = data
        return data
    }

    @JvmStatic
    @Synchronized
    @Throws(IOException::class)
    fun save(context: Context, data: SnippetData) {
        if (data.count() > SnippetData.MAX_SNIPPETS) throw IOException("err_limit")
        val engine = data.toEngine().toString()
        if (engine.length > SnippetData.MAX_TOTAL_CHARS || data.totalChars() > SnippetData.MAX_TOTAL_CHARS) throw IOException("err_total")
        val json = data.toJson()
        if (!context.getSharedPreferences(PREFS, 0).edit()
                .putString(KEY_DATA, json).putString(KEY_ENGINE, engine).putInt(KEY_SCHEMA, 3).commit()
        ) throw IOException("err_save")
        cachedSource = json
        cached = SnippetData.fromStored(json, null)
    }

    /** Bloki kodu dostępne w składni dokumentu. */
    @JvmStatic
    fun blocks(context: Context, syntax: String?): Map<String, SnippetData.Entry> =
        load(context).textBlocks(CodeBlocks.languages(syntax))

    @JvmStatic
    fun enabled(context: Context, key: String): Boolean = context.getSharedPreferences(PREFS, 0).getBoolean(key, true)

    /** Pozycja w ustawieniach (wołane ze smali Preferences). */
    @JvmStatic
    fun preference(activity: Activity): Preference = Preference(activity).apply {
        title = AppUi.text(activity, "emmet_snippets_title")
        summary = AppUi.text(activity, "emmet_snippets_help")
        val icon = AppUi.id(activity, "preferences", "drawable")
        if (icon != 0) setIcon(icon)
        intent = Intent(activity, EmmetSnippetsActivity::class.java)
    }

    @JvmStatic
    fun openHelp(activity: Activity, anchor: String = "custom") {
        try {
            activity.startActivity(Intent().setClassName(activity.packageName, "com.aor.droidedit.custom.HelpPageViewer")
                .putExtra("help_url", "https://appassets.androidplatform.net/assets/help/pages/languages.html#$anchor"))
        } catch (e: Exception) {
        }
    }
}
