package com.code.ide.snippets

/** Ustawienia → Snippety Emmet: własne skróty rozwijane przez silnik Emmet (tylko tryby Emmet). */
class EmmetSnippetsActivity : SnippetListActivity() {
    override val kind = SnippetData.KIND_EMMET
    override val editor = EmmetSnippetEditActivity::class.java
    override val titleKey = "section_emmet"
    override val addKey = "add_emmet"
    override val defaultMode = "html"
}
