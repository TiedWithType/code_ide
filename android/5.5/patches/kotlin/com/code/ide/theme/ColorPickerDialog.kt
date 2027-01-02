package com.code.ide.theme

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.code.ide.ui.AppUi
import com.code.ide.ui.Buttons
import com.code.ide.ui.Dialogs
import com.code.ide.ui.Ui
import com.code.ide.util.CssColor
import org.json.JSONArray

/** Okno „Kolor”: podgląd (przed/po), kontrast na białym i czarnym, [ColorPanel], zapis HEX/RGB/HSL i ostatnio użyte. */
object ColorPickerDialog {
    /** [text] – kolor startowy jako tekst CSS (ustala też zapis wyniku); [done] dostaje wynik w wybranym zapisie. */
    fun show(c: Context, text: String?, done: (String) -> Unit) {
        val prefs = c.getSharedPreferences("color_picker", 0)
        val given = text?.let(CssColor::parse)
        val start = given?.first ?: Color.WHITE
        val gap = Ui.dp(c, 12)
        val body = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(2 * gap, gap, 2 * gap, gap) }
        fun line() = LinearLayout(c).also { body.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = gap }) }

        fun sample(color: Int) = TextView(c).apply { gravity = Gravity.CENTER; typeface = android.graphics.Typeface.MONOSPACE; paint(this, color) }
        val now = sample(start)
        line().apply {
            if (given != null) addView(sample(start), LinearLayout.LayoutParams(0, Ui.dp(c, 48), 1f).apply { marginEnd = gap / 2 })
            addView(now, LinearLayout.LayoutParams(0, Ui.dp(c, 48), 1f))
        }
        val contrast = TextView(c).apply { textSize = 13f }
        line().addView(contrast)
        fun changed(color: Int) {
            paint(now, color)
            contrast.text = AppUi.text(c, "color_contrast", CssColor.contrast(color, Color.WHITE), CssColor.contrast(color, Color.BLACK))
        }
        val panel = ColorPanel(c, start, true, ::changed)
        val formats = line()
        val chips = CssColor.FORMATS.mapIndexed { i, name -> TextView(c).apply {
            this.text = name
            gravity = Gravity.CENTER
            formats.addView(this, LinearLayout.LayoutParams(0, Ui.dp(c, 48), 1f).apply { if (i > 0) marginStart = gap / 2 })
        } }
        fun format(f: Int) { panel.format = f; chips.forEachIndexed { i, v -> Buttons.styleChip(v, i == f); v.isSelected = i == f } }
        chips.forEachIndexed { i, v -> v.setOnClickListener { format(i); prefs.edit().putInt("format", i).apply() } }
        format(given?.second ?: prefs.getInt("format", 0))
        changed(start)
        body.addView(panel)

        val recent = JSONArray(prefs.getString("recent", "[]")).let { a -> List(a.length()) { a.getString(it) } }
        if (recent.isNotEmpty()) LinearLayout(c).also { row ->
            for (r in recent) row.addView(View(c).apply {
                val color = CssColor.parse(r)?.first ?: 0
                background = android.graphics.drawable.InsetDrawable(ColorPanel.swatch(c, color, 16), Ui.dp(c, 8), Ui.dp(c, 8), 0, Ui.dp(c, 8))   // koło 32 dp
                contentDescription = r
                setOnClickListener { panel.show(color) }
            }, LinearLayout.LayoutParams(Ui.dp(c, 40), Ui.dp(c, 48)))
            body.addView(android.widget.HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; addView(row) },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = gap })
        }
        Dialogs.show(AlertDialog.Builder(c).setTitle(AppUi.text(c, "color_title")).setView(ScrollView(c).apply { addView(body) })
            .setNegativeButton(AppUi.text(c, "generic_cancel"), null)
            .setPositiveButton(AppUi.text(c, "color_insert")) { _, _ ->
                // bez zmian zostaje dokładnie tekst użytkownika
                val css = if (text != null && given == panel.color to panel.format) text.trim() else CssColor.format(panel.color, panel.format)
                prefs.edit().putString("recent", JSONArray((listOf(css) + recent.filter { !it.equals(css, true) }).take(10)).toString()).apply()
                done(css)
            })
    }

    private fun paint(v: TextView, color: Int) {
        v.text = CssColor.format(color, 0)
        v.background = ColorPanel.swatch(v.context, color, 12)
        v.setTextColor(if (CssColor.luminance(CssColor.over(color, Color.WHITE)) > 0.18) Color.BLACK else Color.WHITE)
    }
}
