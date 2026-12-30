package com.code.ide.extension

import com.code.ide.emmet.SnippetData
import com.code.ide.theme.ThemeJson
import org.json.JSONArray
import org.json.JSONObject

/** `state.json` rozszerzenia: [replaces] – klucze snippetów „Zastąp”; [snippets] i [themes] – zmiany użytkownika (motyw null = usunięty). */
class ExtensionState(val enabled: Boolean = true, val order: Int = 0, val replaces: Set<String> = emptySet(), val snippets: SnippetData? = null,
                     val themes: Map<String, ThemeJson.Data?> = emptyMap(), val tools: Map<String, Tool> = emptyMap(),
                     /** zainstalowane z podpisanego repozytorium Code IDE */ val signed: Boolean = false) {
    /** TOOL-TRUST: skrypty narzędzia działają tylko, gdy użytkownik (albo podpis Code IDE) zgodził się na tę treść ([approved] = [ExtensionContent.hashes]). */
    class Tool(val approved: String = "", val on: Boolean = false, /** klucz ustawienia → Boolean, id albo lista id */ val values: Map<String, Any> = emptyMap()) {
        fun copy(approved: String = this.approved, on: Boolean = this.on, values: Map<String, Any> = this.values) = Tool(approved, on, values)
    }

    val edited: Boolean get() = snippets != null || themes.isNotEmpty()

    fun copy(enabled: Boolean = this.enabled, order: Int = this.order, replaces: Set<String> = this.replaces, snippets: SnippetData? = this.snippets,
             themes: Map<String, ThemeJson.Data?> = this.themes, tools: Map<String, Tool> = this.tools) = ExtensionState(enabled, order, replaces, snippets, themes, tools, signed)

    fun toJson(): String = JSONObject().put("enabled", enabled).put("order", order).put("replaces", JSONArray(replaces.toList())).put("signed", signed).apply {
        snippets?.let { put("snippets", JSONObject(it.toJson())) }
        if (themes.isNotEmpty()) put("themes", JSONObject().also { t ->
            for ((k, d) in themes) t.put(k, if (d == null) JSONObject.NULL else JSONObject(ThemeJson.toJson(d)))
        })
        if (tools.isNotEmpty()) put("tools", JSONObject().also { o ->
            for ((k, t) in tools) o.put(k, JSONObject().put("approved", t.approved).put("on", t.on)
                .put("values", JSONObject().also { v -> t.values.forEach { (key, x) -> v.put(key, if (x is Collection<*>) JSONArray(x) else x) } }))
        })
    }.toString()

    companion object {
        /** Uszkodzony plik – wyjątek. */
        fun parse(json: String, id: String): ExtensionState {
            val o = JSONObject(json)
            val r = o.optJSONArray("replaces") ?: JSONArray()
            val themes = LinkedHashMap<String, ThemeJson.Data?>()
            o.optJSONObject("themes")?.let { t ->
                for (k in t.keys()) if (t.isNull(k)) themes[k] = null else ThemeJson.parse(t.getJSONObject(k).toString())?.let { themes[k] = it }
            }
            return ExtensionState(o.optBoolean("enabled", true), o.optInt("order"), (0 until r.length()).mapTo(LinkedHashSet()) { r.getString(it) },
                o.optJSONObject("snippets")?.let { SnippetData.fromStored(it.toString()) }, themes,
                o.optJSONObject("tools")?.let { t -> t.keys().asSequence().associateWith { tool(t.getJSONObject(it)) } }.orEmpty(),
                o.optBoolean("signed", id.startsWith("code-ide-"))   /* stan z 4.5 nie ma pola: decyduje autor */)
        }

        private fun tool(o: JSONObject): Tool {
            val v = o.optJSONObject("values") ?: JSONObject()
            return Tool(o.optString("approved"), o.optBoolean("on"), v.keys().asSequence().associateWith { k ->
                v.get(k).let { if (it is JSONArray) (0 until it.length()).map(it::getString) else it }
            })
        }
    }
}
