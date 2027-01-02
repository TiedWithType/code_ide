package com.code.ide.extension

import android.content.Context
import com.code.ide.fonts.GoogleFonts
import com.code.ide.snippets.SnippetText
import com.code.ide.ui.AppUi

/** [ExtensionError] jako tekst dla użytkownika. */
internal object ExtensionErrors {
    /** Powód odrzucenia: plik (gdy znany) i opis. */
    fun message(c: Context, e: ExtensionError): String = reason(c, e).let { if (e.file.isEmpty()) it else e.file + "\n" + it }

    fun reason(c: Context, e: ExtensionError): String {
        val d = e.detail
        val detail = when {
            e.key == "limit" -> AppUi.text(c, "extension_limit_" + if (d in LIMITS) d else "size")
            e.key == "mode_bad" && (d == "root" || d == "no_rules") -> AppUi.text(c, "custom_modes_err_$d")
            e.key == "snippets_bad" && d.startsWith("import_fail_") -> SnippetText.t(c, d)
            e.key == "snippets_bad" && '|' in d -> SnippetText.problem(c, d)
            else -> d
        }
        val font = e.key.removePrefix("font_").takeIf { e.file.isEmpty() && it != "google" && it != e.key }?.let { r -> GoogleFonts.parse(d)?.let { GoogleFonts.reason(c, it, r) } }
        return font ?: AppUi.text(c, "extension_err_" + e.key, detail).trim()
    }

    private val LIMITS = setOf("zip", "unpacked", "entries", "themes", "syntax", "fonts", "font_size", "snippets", "snippets_total", "tools", "tool_size")
}
