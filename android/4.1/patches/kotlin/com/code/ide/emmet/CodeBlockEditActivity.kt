package com.code.ide.emmet

import com.code.ide.textops.Indents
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
        (Theme.syntaxChoices(this).map { it.first }.filter { SnippetData.isLanguage(it) } + SnippetData.MODES + data.snippets.keys + current)
            .filter { it != SnippetData.ALL }   // „-” usuwa z listy tylko jedno wystąpienie

    override fun howtoKey(mode: String) = "howto_block"

    override fun refreshPreview(mode: String) {
        val raw = bodyEdit.text.toString()
        // zmienne ze skrótu (<nazwa>) oznaczone jak w podglądzie skrótu Emmet – ten sam wygląd w obu formularzach
        val p = CodeBlocks.pattern(keyEdit.text.toString().trim())
        if (raw.isEmpty()) { hidePreview(); return }
        // przykład użycia: wartości z prawdziwego dopasowania, niewpisane zostają polami; bez przykładu – nazwy zmiennych
        val typed = p?.let { example(it) }
        val body = if (p == null) raw else CodeBlocks.bind(raw, p, (typed ?: p.defaults).map { it?.let { v -> BlockSyntax.VAR_OPEN + v + BlockSyntax.VAR_CLOSE } })
        val unit = Indents.unitFor(mode, indent)
        val r = CodeBlocks.render(CodeBlocks.tabs(body, mode, unit), "", unit)
        showPreview(r.text, mode, r.fields + r.mirrors.flatten())
    }
}
