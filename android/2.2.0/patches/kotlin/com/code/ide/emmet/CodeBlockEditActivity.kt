package com.code.ide.emmet

import com.code.ide.syntax.CompiledXml
import java.util.Locale

/**
 * Edycja bloku kodu: języki to „*”, tryby Emmet i dowolny tryb składni z katalogu edytora; podgląd to treść z polami
 * wyrenderowana jak w edytorze i pokolorowana językiem snippetu. Formularz, zapis i kolorowanie: [SnippetEditActivity].
 */
class CodeBlockEditActivity : SnippetEditActivity() {
    override val isBlock = true
    override val addTitleKey = "add_block"
    override val editTitleKey = "edit_block"
    override val deleteKey = "delete_block"

    /** „*”, tryby Emmet, potem tryby składni z katalogu edytora (małymi literami). */
    override fun languageList(current: String): List<String> {
        val out = ArrayList<String>()
        out.add(SnippetData.ALL)
        out.addAll(SnippetData.MODES)
        val others = sortedSetOf<String>()
        try {
            val catalog = CompiledXml.assetText(com.code.ide.syntax.ModePack.open(assets, "modes/catalog"))
            Regex("<MODE\\s+NAME=\"([^\"]+)\"").findAll(catalog).forEach {
                val name = it.groupValues[1].lowercase(Locale.ROOT)
                if (!name.startsWith("common") && SnippetData.isLanguage(name) && !SnippetData.isMode(name)) others.add(name)
            }
        } catch (e: Exception) {
        }
        others.addAll(data.snippets.keys.filter { it != SnippetData.ALL && !SnippetData.isMode(it) })
        if (current != SnippetData.ALL && !SnippetData.isMode(current)) others.add(current)
        out.addAll(others)
        return out
    }

    override fun inserts(mode: String): List<Pair<String, String>> = listOf(t("chip_tab") to "\t")

    override fun howtoKey(mode: String) = "howto_block"

    override fun refreshPreview(mode: String) {
        val raw = bodyEdit.text.toString()
        // zmienne ze skrótu (<nazwa>) oznaczone jak w podglądzie skrótu Emmet – ten sam wygląd w obu formularzach
        val body = CodeBlocks.pattern(keyEdit.text.toString().trim())
            ?.let { p -> CodeBlocks.bind(raw, p.names, p.names.map { BlockSyntax.VAR_OPEN + it + BlockSyntax.VAR_CLOSE }) } ?: raw
        if (body.isEmpty()) { hidePreview(); return }
        val r = CodeBlocks.render(body, "", "    ")
        showPreview(r.text, mode, r.fields + r.mirrors.flatten())
    }
}
