package com.aor.droidedit.theme

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.aor.droidedit.util.ColorPickerDialog

/**
 * Edytor motywu (2026.12.12): podgląd kodu na żywo, tokeny w grupach, eksport i przywracanie
 * kolorów motywu wbudowanego, z którego powstała kopia. Zmienia przekazany obiekt [Theme];
 * zapis/usunięcie/anulowanie zgłasza przez [ActionListener] (jak poprzednia wersja).
 */
class EditTheme(context: Context, private val theme: Theme) : Dialog(context) {

    interface ActionListener {
        fun cancel()
        fun deleteTheme()
        fun saveTheme(theme: Theme)
    }

    /** Dodatkowe akcje (eksport, przywracanie) – obsługuje ekran motywów. */
    interface ExtraActions {
        fun exportTheme(theme: Theme)
        fun builtinBase(): Int
        fun builtinName(index: Int): String?
    }

    private var listener: ActionListener? = null
    var extra: ExtraActions? = null
    private val swatches = HashMap<Int, View>()   // -1 = tło
    private val hexes = HashMap<Int, TextView>()
    private lateinit var preview: TextView
    private lateinit var previewBox: LinearLayout
    private var built = false

    fun setOnEditThemeListener(l: ActionListener?) { listener = l }

    override fun show() {
        if (!built) build()
        super.show()
        window?.let {
            val m = context.resources.displayMetrics
            it.setLayout(MATCH_PARENT, (m.heightPixels * 0.9f).toInt())
        }
    }

    private fun str(name: String, fallback: String): String {
        val id = context.resources.getIdentifier(name, "string", context.packageName)
        return if (id != 0) context.getString(id) else fallback
    }

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, context.resources.displayMetrics).toInt()

    private fun build() {
        built = true
        setTitle(str("theme_edit", "Edit Theme"))
        val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(context)
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        // podgląd
        body.addView(header(str("theme_preview", "Preview")))
        previewBox = LinearLayout(context).apply {
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            background = GradientDrawable().apply { cornerRadius = dp(10f).toFloat() }
        }
        preview = TextView(context).apply {
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setLineSpacing(0f, 1.15f)
        }
        previewBox.addView(preview)
        body.addView(previewBox, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        // grupy tokenów
        for ((title, slots) in GROUPS) {
            body.addView(header(str(title.first, title.second)))
            for (slot in slots) body.addView(row(slot))
        }

        // akcje dodatkowe
        val tools = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        extra?.let { ex ->
            tools.addView(Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                text = str("theme_export", "Export")
                setOnClickListener { ex.exportTheme(theme) }
            })
            val base = ex.builtinBase()
            if (base >= 0) tools.addView(Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                text = str("theme_restore", "Restore colors")
                setOnClickListener { restore(base) }
            })
        }
        body.addView(tools, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        // przyciski główne
        val buttons = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8f), 0, dp(8f), dp(4f)) }
        fun button(label: String, close: Boolean = true, action: () -> Unit) = Button(context, null, android.R.attr.borderlessButtonStyle).apply {
            text = label
            setOnClickListener { action(); if (close) dismiss() }
        }
        // 2026.12.13: usunięcie motywu wymaga potwierdzenia (wcześniej jedno dotknięcie kasowało motyw bez cofania)
        buttons.addView(button(str("generic_delete", "Delete"), close = false) {
            com.code.ide.compat.AppUi.show(com.code.ide.compat.AppUi.destructive(android.app.AlertDialog.Builder(context),
                    android.content.DialogInterface.BUTTON_POSITIVE)
                .setMessage(str("theme_delete_confirm", "Delete this theme?"))
                .setNegativeButton(str("generic_cancel", "Cancel"), null)
                .setPositiveButton(str("generic_delete", "Delete")) { _, _ -> listener?.deleteTheme(); dismiss() })
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        buttons.addView(button(str("generic_cancel", "Cancel")) { listener?.cancel() }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        buttons.addView(button(str("generic_ok", "OK")) { listener?.saveTheme(theme) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        root.addView(buttons, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        setContentView(root)
        refresh()
    }

    private fun header(text: String) = TextView(context).apply {
        this.text = text
        setTypeface(typeface, Typeface.BOLD)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setPadding(0, dp(14f), 0, dp(6f))
    }

    private fun label(slot: Int): String =
        if (slot < 0) str("token_background", "Background")
        else str("token_" + ThemeIO.tokenName(slot).lowercase(java.util.Locale.ROOT), ThemeIO.tokenName(slot))

    private fun row(slot: Int): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6f), 0, dp(6f))
            isClickable = true
            setBackgroundResource(android.R.drawable.list_selector_background)
        }
        val swatch = View(context)
        swatches[slot] = swatch
        row.addView(swatch, LinearLayout.LayoutParams(dp(28f), dp(28f)).apply { marginEnd = dp(12f) })
        val name = TextView(context).apply { text = label(slot); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f) }
        row.addView(name, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val hex = TextView(context).apply { typeface = Typeface.MONOSPACE; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); alpha = 0.7f }
        hexes[slot] = hex
        row.addView(hex)
        row.setOnClickListener { pick(slot) }
        return row
    }

    private fun color(slot: Int) = if (slot < 0) theme.getBackground() else theme.getColor(slot)

    private fun pick(slot: Int) {
        val picker = ColorPickerDialog(context)
        picker.setColor(color(slot))
        picker.setLabel(if (slot < 0) label(slot) else ThemeIO.tokenName(slot))
        if (slot >= 0) picker.setBackdrop(theme.getBackground())
        picker.setOnColorListener { c ->
            if (slot < 0) theme.setBackground(c) else theme.setColor(slot, c)
            refresh()
        }
        picker.show()
    }

    private fun restore(base: Int) {
        val source = Theme.getTheme(base, context)
        theme.setBackground(source.getBackground())
        for (slot in 0 until ThemeIO.SLOTS) theme.setColor(slot, source.getColor(slot))
        refresh()
    }

    private fun refresh() {
        for ((slot, v) in swatches) {
            v.background = GradientDrawable().apply {
                cornerRadius = dp(6f).toFloat()
                setColor(color(slot))
                setStroke(dp(1f), Color.argb(90, 128, 128, 128))
            }
            hexes[slot]?.text = ThemeIO.hex(color(slot))
        }
        (previewBox.background as GradientDrawable).setColor(theme.getBackground())
        val text = SpannableStringBuilder()
        for ((part, slot) in SAMPLE) {
            val start = text.length
            text.append(part)
            text.setSpan(ForegroundColorSpan(theme.getColor(slot)), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        preview.text = text
    }

    private companion object {
        // id tokenów jEdit: 0 NULL, 1–4 COMMENT1–4, 5 DIGIT, 6 FUNCTION, 7 INVALID, 8–11 KEYWORD1–4,
        // 12 LABEL, 13–16 LITERAL1–4, 17 MARKUP, 18 OPERATOR
        val GROUPS = listOf(
            ("theme_group_base" to "Background & text") to listOf(-1, 0),
            ("theme_group_keywords" to "Keywords") to listOf(8, 9, 10, 11),
            ("theme_group_literals" to "Literals & numbers") to listOf(13, 14, 15, 16, 5),
            ("theme_group_comments" to "Comments") to listOf(1, 2, 3, 4),
            ("theme_group_other" to "Other") to listOf(6, 18, 12, 17, 7),
        )
        val SAMPLE = listOf(
            "/** " to 3, "@param" to 4, " name */\n" to 3,
            "@Inject" to 12, "\n" to 0,
            "export" to 8, " " to 0, "function" to 8, " " to 0, "greet" to 6, "(" to 18, "name" to 0, ": " to 18,
            "string" to 10, ") {\n" to 18,
            "  " to 0, "const" to 8, " re " to 0, "= " to 18, "/\\w+/g" to 15, ";\n" to 18,
            "  " to 0, "if" to 8, " (" to 18, "name" to 0, " === " to 18, "null" to 11, ") " to 18,
            "return" to 8, " " to 0, "false" to 14, ";\n" to 18,
            "  " to 0, "return" to 8, " " to 0, "Math" to 9, "." to 18, "max" to 6, "(" to 18, "42" to 5, ", " to 18,
            "3.5" to 5, ") + " to 18, "\"Hi " to 13, "\\n" to 16, "\"" to 13, ";" to 18, " // " to 1, "done\n" to 1,
            "}" to 18, " /* block */\n" to 2,
            "<div" to 17, " class=" to 17, "\"card\"" to 13, ">" to 17, "text" to 0, "</div>" to 17, "\n" to 0,
            "@@ broken" to 7,
        )
    }
}
