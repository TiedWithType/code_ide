package com.code.ide.tools

import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import com.code.ide.extension.ExtensionTool
import com.code.ide.emmet.SnippetText
import com.code.ide.ui.AppUi
import com.code.ide.ui.ListRows

/** Co robi narzędzie i do czego ma dostęp: okno instalacji, zgoda na skrypty, szczegóły rozszerzenia. */
object ToolViews {
    private const val WARN_FILL = 0xFF43340F.toInt()
    private const val WARN_TEXT = 0xFFF7DE9C.toInt()

    private fun t(c: Context, key: String, vararg args: Any?) = AppUi.text(c, key, *args)
    private fun languages(c: Context, modes: Set<String>) = SnippetText.languages(c, modes.toList()).joinToString { it.second }

    /** Dostęp skryptów; pliki ustawień projektu tylko wtedy, gdy narzędzie o nie prosi. */
    private fun access(c: Context, tools: Collection<ExtensionTool>): String {
        if (tools.any { it.program != null }) return t(c, "tool_program_note")
        val files = tools.mapNotNull { it.projectFile }
        return if (files.isEmpty()) t(c, "tool_scripts_note") else t(c, "tool_scripts_project", files.joinToString())
    }

    /** „Formatowanie”, „Sprawdzanie składni” albo oba naraz – opis przełącznika narzędzia. */
    fun summary(c: Context, tool: ExtensionTool): String =
        t(c, if (tool.check.isEmpty() && tool.format.isEmpty()) "tool_program_off" else if (tool.check.isEmpty()) "tool_format" else if (tool.format.isEmpty()) "tool_check" else "tool_both")

    /** Karty narzędzi w oknie; zwraca kartę ostrzeżenia dla [warn] (po ułożeniu okna). */
    fun add(list: LinearLayout, tools: Collection<ExtensionTool>): View {
        val c = list.context
        val warning = ListRows.row(c, "info", t(c, if (tools.any { it.program != null }) "tool_program" else "tool_scripts"), access(c, tools))
        list.addView(warning.view)
        for (tool in tools) {
            val prefix = if (tools.size > 1) tool.name + ": " else ""
            tool.program?.let { list.addView(ListRows.row(c, "download", prefix + t(c, "program_size", it.version, Programs.size(c, it.size)), it.url.substringAfter("https://").substringBefore("/releases/")).view) }
            if (tool.format.isNotEmpty()) list.addView(ListRows.row(c, "indent", prefix + t(c, "tool_format"), languages(c, tool.format)).view)
            if (tool.check.isNotEmpty()) list.addView(ListRows.row(c, "spell", prefix + t(c, "tool_check"),
                when {
                    tool.check == tool.format -> t(c, "tool_same_languages")
                    tool.check.isNotEmpty() && tool.format.containsAll(tool.check) -> t(c, "tool_same_except", languages(c, tool.format - tool.check))
                    else -> languages(c, tool.check)
                }).view)
        }
        warning.title.setTextColor(WARN_TEXT)
        warning.sub.setTextColor(WARN_TEXT)
        ((warning.view as LinearLayout).getChildAt(0) as? ImageView)?.imageTintList = ColorStateList.valueOf(ListRows.color(c, "accent_primary", android.R.attr.colorAccent))
        return warning.view
    }

    /** Bursztynowe tło karty ostrzeżenia, pierwszej w grupie; po [ListRows.dialog], które nadaje tła. */
    fun warn(view: View) = ListRows.card(view, true, false, fill = WARN_FILL)

    /** Zgoda na skrypty narzędzia, które nie pochodzi z podpisanego repozytorium albo zmieniło się od poprzedniej zgody. */
    fun ask(c: Context, tool: ExtensionTool, extension: String, author: String, changed: Boolean, yes: () -> Unit) {
        lateinit var warning: View
        val view = ListRows.dialog(c) {
            addView(ListRows.row(c, "extension", extension, author).view)
            addView(ListRows.note(c, t(c, if (changed) "tool_ask_changed" else "tool_ask_unknown")))
            warning = add(this, listOf(tool))
        }
        warn(warning)
        AppUi.confirm(c, t(c, "tool_ask", tool.name), null, t(c, "tool_enable"), danger = false, view = view, click = yes)
    }

    /** Zgoda na pobranie programu: rozmiar, źródło i uprawnienia. */
    fun askProgram(c: Context, tool: ExtensionTool, unknown: Boolean, yes: () -> Unit) {
        lateinit var warning: View
        val view = ListRows.dialog(c) {
            if (unknown) addView(ListRows.note(c, t(c, "tool_ask_unknown")))
            warning = add(this, listOf(tool))
        }
        warn(warning)
        AppUi.confirm(c, t(c, "program_ask", tool.name), null, t(c, "program_download"), danger = false, view = view, click = yes)
    }

    /** Lista z przełącznikami; [done] dostaje włączone id. */
    fun pickMany(c: Context, title: String, setting: ExtensionTool.Setting, language: String, on: Collection<String>, done: (List<String>) -> Unit) {
        val chosen = LinkedHashSet(on)
        val list = ListRows.dialogList(c, object : ListRows.DialogAdapter(c) {
            override fun getCount() = setting.values.size
            override fun item(i: Int): View {
                val (id, name) = setting.values[i]
                val sw = AppUi.switch(c).apply { isChecked = id in chosen; isClickable = false; isFocusable = false; tag = id }
                return ListRows.row(c, null, name[language], id, sw).view.also(AppUi::applyFont)
            }
        })
        val b = android.app.AlertDialog.Builder(c).setTitle(title).setView(list).setNegativeButton(t(c, "generic_cancel"), null)
            .setPositiveButton(t(c, "generic_save")) { _, _ -> done(chosen.toList()) }
        AppUi.show(b)
        list.setOnItemClickListener { _, row, i, _ ->
            val id = setting.values[i].first
            if (!chosen.remove(id)) chosen.add(id)
            row.findViewWithTag<android.widget.Switch>(id)?.isChecked = id in chosen   // ten sam widok, więc z animacją
        }
    }
}
