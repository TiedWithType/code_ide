package com.code.ide.emmet

import com.code.ide.theme.Theme

/**
 * Edycja bloku kodu: języki to „*”, tryby Emmet i dowolny tryb składni edytora (także z rozszerzenia); podgląd to treść z polami
 * wyrenderowana jak w edytorze i pokolorowana językiem snippetu. Formularz, zapis i kolorowanie: [SnippetEditActivity].
 */
class CodeBlockEditActivity : SnippetEditActivity() {
    override val isBlock = true
    override val addTitleKey = "add_block"
    override val editTitleKey = "edit_block"
    override val deleteKey = "delete_block"

    /** Tryby z okna składni (także z rozszerzeń) i języki, które mają już wpisy. */
    override fun languageList(current: String): List<String> =
        (Theme.syntaxChoices(this).map { it.first }.filter { SnippetData.isLanguage(it) } + SnippetData.MODES + data.snippets.keys + current) - SnippetData.ALL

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
