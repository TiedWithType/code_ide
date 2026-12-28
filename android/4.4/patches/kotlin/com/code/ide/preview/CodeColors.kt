package com.code.ide.preview

import android.content.Context
import com.code.ide.syntax.Mode
import com.code.ide.syntax.ModeProvider
import com.code.ide.syntax.SyntaxPreview
import com.code.ide.theme.Theme
import com.code.ide.theme.ThemeIO
import com.code.ide.update.Markdown
import com.code.ide.util.AppLog

/** MD-VIEW: bloki kodu podglądu Markdown w barwach motywu edytora, tym samym silnikiem składni. Działa poza wątkiem głównym. */
class CodeColors(private val context: Context, private val theme: Theme) {
    private var left = MAX_TOTAL

    /** HTML bloku [code] w języku [lang] (nazwa po ```); null = nieznany język, za długi blok lub błąd – kod zostaje bez kolorów. */
    fun html(lang: String, code: String): String? {
        if (code.length > minOf(MAX_BLOCK, left)) return null
        return try {
            if (ModeProvider.instance.getModes().isEmpty()) Theme.loadModeCatalog(context)
            val marker = mode(lang)?.getTokenMarker(context) ?: return null
            left -= code.length
            render(code, SyntaxPreview.spans(marker, code)) { if (it in 1 until ThemeIO.SLOTS) theme.getColor(it) else null }
        } catch (e: Exception) {
            AppLog.w("CodeIDE", "preview colors", e)
            null
        }
    }

    companion object {
        private const val MAX_BLOCK = 50_000
        private const val MAX_TOTAL = 200_000
        private val ALIAS = mapOf("shell" to "sh", "console" to "sh", "zsh" to "sh", "golang" to "go", "csharp" to "cs", "c++" to "cpp",
            "objc" to "m", "node" to "js", "docker" to "dockerfile", "make" to "makefile", "plaintext" to "txt")

        /** Tryb po nazwie, rozszerzeniu (`js`, `yml`) albo nazwie pliku (`dockerfile`). */
        fun mode(lang: String): Mode? {
            val name = lang.lowercase().let { ALIAS[it] ?: it }
            if (name.isEmpty()) return null
            val modes = ModeProvider.instance
            return modes.getModes().firstOrNull { it.getName().equals(name, ignoreCase = true) }
                ?: modes.getModeForFile("x.$name", null) ?: modes.getModeForFile(name, null)
        }

        /** [spans] = trójki [id, od, do] rosnąco; wszystko między nimi tylko escapowane. */
        fun render(code: String, spans: List<IntArray>, color: (Int) -> Int?): String {
            val out = StringBuilder(code.length * 2)
            var at = 0
            for ((id, from, to) in spans) {
                val c = color(id)
                if (c == null || from < at || to <= from) continue
                out.append(Markdown.escape(code.substring(at, from))).append("<span style=\"color:").append(Markdown.css(c)).append("\">")
                    .append(Markdown.escape(code.substring(from, to))).append("</span>")
                at = to
            }
            return out.append(Markdown.escape(code.substring(at))).toString()
        }
    }
}
