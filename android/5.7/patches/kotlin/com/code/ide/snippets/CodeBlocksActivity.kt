package com.code.ide.snippets

/** Ustawienia → Bloki kodu: fragmenty wstawiane po skrócie w dowolnym języku („*” = każdy). */
class CodeBlocksActivity : SnippetListActivity() {
    override val kind = SnippetData.KIND_TEXT
    override val editor = CodeBlockEditActivity::class.java
    override val titleKey = "section_blocks"
    override val addKey = "add_block"
    override val defaultMode = SnippetData.ALL
}
