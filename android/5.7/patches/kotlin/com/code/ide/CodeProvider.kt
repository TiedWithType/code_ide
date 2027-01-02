package com.code.ide

import android.content.Intent
import com.code.ide.editor.EditorProblems
import com.code.ide.extension.ExtensionsEngine
import com.code.ide.files.FileShare
import com.code.ide.settings.Preferences
import com.code.ide.syntax.SyntaxEngine
import com.code.ide.tools.ToolViews
import com.code.ide.ui.Notice

/** Start procesu (dostawca treści działa przed ekranami i odbiornikami): łączy moduły niższych warstw z wyższymi. */
class CodeProvider : FileShare() {
    override fun onCreate(): Boolean {
        Notice.anchor = EditorProblems::bottom
        ToolViews.settings = { it.startActivity(Intent(it, Preferences::class.java).putExtra(Preferences.EXTRA_PAGE, Preferences.TOOLS)) }
        SyntaxEngine.added = { ExtensionsEngine.store(it) }
        ExtensionsEngine.start(context!!)
        return super.onCreate()
    }
}
