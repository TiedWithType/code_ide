package com.code.ide.editor

import com.code.ide.CodeActivity

import android.app.Dialog
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.preference.PreferenceManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.code.ide.document.Document
import com.code.ide.preview.ContentPreview
import com.code.ide.ui.AppUi
import com.code.ide.ui.Icons
import com.code.ide.editor.ReadOnlyGuard
import com.code.ide.ui.Ui

/**
 * „Więcej” (przycisk ⋯ nagłówka i klawisz Menu; M5n): dolny arkusz w stylu Material 3 zamiast listy menu opcji.
 * Pozycje, których nie ma w nagłówku [EditorToolbar]: zapisz jako, udostępnij, przełączniki (przeglądanie,
 * dodatkowe znaki, tryb pisania – zostają otwarte, preferencje jak w 1.0.0) i wyjście. Akcje przez [EditorActions].
 */
object EditorMenu {

    /** Przełącznik arkusza: preferencja + skutek po zmianie. */
    private class Toggle(val icon: String, val label: String, val key: String, val apply: (CodeActivity, Boolean) -> Unit)

    private val TOGGLES = listOf(
        Toggle("ic_sheet_read_only", "action_bar_read_only", "readOnly") { a, _ -> ReadOnlyGuard.apply(a) },
        Toggle("ic_sheet_keys", "action_bar_extra_keys", "extraKeys") { a, on -> a.extraKeys = on; ExtraKeys.update(a) },
        Toggle("ic_sheet_spell", "action_bar_writer_mode", "spellCheck") { a, _ -> EditorLook.spellAndFont(a) },
    )

    @Suppress("DEPRECATION")
    private fun prefs(a: CodeActivity) = PreferenceManager.getDefaultSharedPreferences(a.baseContext)

    /** Podgląd: Markdown, SVG, JSON i CSV zawsze (ekran w aplikacji), HTML po zapisaniu (przeglądarka czyta plik). */
    fun canPreview(a: CodeActivity, d: Document): Boolean = when (d.previewKind(a)) {
        null -> false
        ContentPreview.Kind.HTML -> d.getPath() != null && !d.changed()
        else -> true
    }

    /** Udostępnienie: zapisany plik lokalny. */
    fun canShare(d: Document?): Boolean = d != null && !d.changed() && d.isLocal() && d.getPath() != null

    @JvmStatic
    fun show(a: CodeActivity) {
        if (a.isFinishing) return
        val dp = a.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        val primary = Ui.appColor(a, "text_primary", -0x1)
        val secondary = Ui.appColor(a, "text_secondary", -0x555556)
        val dialog = Dialog(a)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val sheet = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, px(12), 0, px(12))
            background = GradientDrawable().apply {
                val r = 28 * dp
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                setColor(Ui.attrColor(a, android.R.attr.colorBackgroundFloating, Ui.appColor(a, "app_background", -0xe0e0e1)))
            }
            // pasek nawigacji pod arkuszem: treść nad nim
            setOnApplyWindowInsetsListener { v, insets ->
                v.setPadding(0, px(12), 0, px(12) + insets.getInsets(WindowInsets.Type.navigationBars()).bottom)
                insets
            }
        }
        // uchwyt arkusza
        sheet.addView(View(a).apply {
            background = GradientDrawable().apply { cornerRadius = 2 * dp; setColor((secondary and 0x00FFFFFF) or 0x66000000) }
        }, LinearLayout.LayoutParams(px(32), px(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = px(12) })

        fun row(icon: String, label: String, enabled: Boolean = true, widget: View? = null, click: () -> Unit): LinearLayout {
            val line = LinearLayout(a).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = px(56)
                setPadding(px(24), 0, px(24), 0)
                val ta = a.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
                background = ta.getDrawable(0); ta.recycle()
                isEnabled = enabled
                alpha = if (enabled) 1f else 0.4f
                setOnClickListener { if (isEnabled) click() }
            }
            line.addView(ImageView(a).apply {
                setImageDrawable(Icons.get(a, icon))
                imageTintList = AppUi.tint(a)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(px(24), px(24)).apply { marginEnd = px(16) })
            line.addView(TextView(a).apply {
                text = AppUi.text(a, label); textSize = 16f; setTextColor(primary)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (widget != null) line.addView(widget)
            sheet.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return line
        }
        fun action(id: String) { dialog.dismiss(); EditorActions.run(a, id) }
        fun divider() = sheet.addView(View(a).apply { setBackgroundColor((secondary and 0x00FFFFFF) or 0x33000000) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(1)).apply { setMargins(px(24), px(8), px(24), px(8)) })

        val d = a.compatDocument() as? Document
        row("save_as", "action_bar_save_as", d != null) { action("action_save_as") }
        row("share_action", "external_send_file", canShare(d)) { action("action_share") }
        row("ic_set_pairs", "format_json_title") { action("action_format_json") }
        row("ic_set_outline", "symbols_title") { action("action_symbols") }   // NAV1
        divider()
        val p = prefs(a)
        for (t in TOGGLES) {
            val sw = AppUi.switch(a).apply { isChecked = p.getBoolean(t.key, false); isClickable = false; isFocusable = false }
            row(t.icon, t.label, widget = sw) {
                sw.isChecked = !sw.isChecked
                p.edit().putBoolean(t.key, sw.isChecked).apply()
                t.apply(a, sw.isChecked)
            }
        }
        divider()
        row("ic_sheet_update", "update_title") {   // ekran Aktualizacje (kanał, tryb, sprawdź teraz)
            dialog.dismiss()
            a.startActivity(android.content.Intent(a, com.code.ide.settings.Preferences::class.java)
                .putExtra(com.code.ide.settings.Preferences.EXTRA_PAGE, com.code.ide.settings.Preferences.UPDATES))
        }
        row("ic_sheet_exit", "action_bar_exit") { action("action_exit") }

        dialog.setContentView(sheet)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(0))
            setGravity(Gravity.BOTTOM)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        AppUi.applyFont(sheet)
        dialog.show()
    }
}
