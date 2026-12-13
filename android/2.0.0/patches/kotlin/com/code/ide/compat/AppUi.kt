package com.code.ide.compat

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

/** Wspólne elementy wyglądu: czcionka aplikacji (Quicksand), okna dialogowe, napisy po nazwie zasobu. */
object AppUi {
    private var font: Typeface? = null

    /** Przycisk z nieodwracalnym skutkiem (usuń, nadpisz, odrzuć zmiany) danego buildera – czytany w [show]. */
    private val destructive = java.util.WeakHashMap<AlertDialog.Builder, Int>()

    /** Kolor przycisku destrukcyjnego: Material 3, rola „error” w ciemnym schemacie. */
    private const val ERROR = 0xFFF2B8B5.toInt()

    @JvmStatic
    fun id(context: Context, name: String, type: String): Int =
        context.resources.getIdentifier(name, type, context.packageName)

    /** Napis z zasobów po nazwie; brak zasobu = sama nazwa (zamiast wyjątku). */
    @JvmStatic
    fun text(context: Context, name: String): String {
        val id = id(context, name, "string")
        return if (id == 0) name else context.getString(id)
    }

    @JvmStatic
    fun text(context: Context, name: String, vararg args: Any?): String {
        val id = id(context, name, "string")
        return if (id == 0) name else context.getString(id, *args)
    }

    @JvmStatic
    fun font(context: Context): Typeface? {
        if (font == null) {
            val id = id(context, "app_default", "font")
            if (id != 0) font = try { context.resources.getFont(id) } catch (e: Exception) { null }
        }
        return font
    }

    @JvmStatic
    fun applyFont(dialog: AlertDialog) {
        val f = font(dialog.context) ?: return
        dialog.window?.let { fonts(it.decorView, f) }
    }

    @JvmStatic
    fun applyFont(view: View) {
        font(view.context)?.let { fonts(view, it) }
    }

    /** Tło okna w kolorze motywu edytora (M7): przy przejściach i obrocie nie mignie inne tło. */
    @JvmStatic
    fun windowBackground(activity: android.app.Activity, color: Int) {
        activity.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(color))
    }

    /** Znacznik (View.tag) widoku z własną czcionką, np. kod w czcionce edytora – [applyFont] go pomija. */
    const val KEEP_FONT = "keep-font"

    private fun fonts(view: View, typeface: Typeface) {
        if (view.tag == KEEP_FONT) return
        if (view is TextView) view.typeface = Typeface.create(typeface, view.typeface?.style ?: Typeface.NORMAL)
        if (view is ViewGroup) for (i in 0 until view.childCount) fonts(view.getChildAt(i), typeface)
    }

    /** Oznacza przycisk [which] (DialogInterface.BUTTON_*) jako destrukcyjny: kolor błędu zamiast akcentu. */
    @JvmStatic
    fun destructive(builder: AlertDialog.Builder, which: Int): AlertDialog.Builder {
        destructive[builder] = which
        return builder
    }

    /** Tytuł ostrzeżenia i przycisk „tak” jako destrukcyjny (wyjście bez zapisu, nadpisanie pliku). */
    @JvmStatic
    fun destructiveTitle(builder: AlertDialog.Builder, res: Int): AlertDialog.Builder =
        destructive(title(builder, res), DialogInterface.BUTTON_POSITIVE)

    @JvmStatic
    fun destructiveTitle(builder: AlertDialog.Builder, text: CharSequence?): AlertDialog.Builder =
        destructive(title(builder, text), DialogInterface.BUTTON_POSITIVE)

    @JvmStatic
    fun show(builder: AlertDialog.Builder): AlertDialog {
        val which = destructive.remove(builder)
        val dialog = builder.show()
        style(dialog, which)
        return dialog
    }

    /**
     * Wygląd okien jak w Material 3: tytuł (22 sp) wyraźnie większy od treści (15 sp, kolor drugorzędny),
     * przyciski tekstowe bez wersalików w kolorze akcentu, przycisk destrukcyjny w kolorze błędu.
     * Krótkie etykiety mieszczą się w jednym wierszu; dłuższe system nadal układa w kolumnie.
     */
    @JvmStatic
    fun style(dialog: AlertDialog, destructiveButton: Int?) {
        applyFont(dialog)
        val context = dialog.context
        val sp = TypedValue.COMPLEX_UNIT_SP
        val systemTitle = context.resources.getIdentifier("alertTitle", "id", "android")
        if (systemTitle != 0) dialog.findViewById<TextView>(systemTitle)?.apply {
            setTextSize(sp, 22f)
            setTextColor(context.getColor(color(context, "text_primary")))
        }
        dialog.findViewById<TextView>(android.R.id.message)?.apply {
            setTextSize(sp, 15f)
            setLineSpacing(0f, 1.2f)
            setTextColor(context.getColor(android.R.color.system_neutral2_200))
        }
        val accent = context.getColor(color(context, "accent_primary"))
        for (which in intArrayOf(DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_NEUTRAL)) {
            dialog.getButton(which)?.apply {
                isAllCaps = false
                setTextSize(sp, 14f)
                setTextColor(if (which == destructiveButton) ERROR else accent)
            }
        }
    }

    /**
     * Pole tekstowe okna w stylu Material 3 „outlined”: zaokrąglona ramka (1 dp, w fokusie 2 dp w kolorze akcentu),
     * bez podkreślenia (systemowe podkreślenie z kropką uchwytu wyglądało jak suwak), większy tekst.
     */
    @JvmStatic
    fun outlinedField(input: TextView) {
        val c = input.context
        val d = c.resources.displayMetrics.density
        fun box(stroke: Float, color: Int) = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 12 * d
            setStroke((stroke * d).toInt(), color)
        }
        input.background = android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), box(2f, c.getColor(color(c, "accent_primary"))))
            addState(intArrayOf(), box(1f, c.getColor(android.R.color.system_neutral2_400)))
        }
        val h = (16 * d).toInt(); val v = (14 * d).toInt()
        input.setPadding(h, v, h, v)
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        input.setTextColor(c.getColor(color(c, "text_primary")))
        input.setHintTextColor(c.getColor(android.R.color.system_neutral2_400))
    }

    /** Klawiatura dla pola w nowo otwartym oknie: fokus i ponowne połączenie z IME po ułożeniu okna
     *  (inaczej mogła zostać klawiatura edytora z jego typem – tekstowa zamiast numerycznej). */
    @JvmStatic
    fun showKeyboard(dialog: AlertDialog, input: View) {
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        input.requestFocus()
        input.post {
            val imm = input.context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            input.requestFocus()
            imm.restartInput(input)
            imm.showSoftInput(input, 0)
        }
    }

    private fun color(context: Context, name: String): Int =
        id(context, name, "color").takeIf { it != 0 } ?: android.R.color.white

    @JvmStatic
    fun title(builder: AlertDialog.Builder, res: Int): AlertDialog.Builder =
        title(builder, builder.context.getText(res))

    /** Tytuł ostrzeżenia: zwykły tytuł okna, bez ikony (jak w pozostałych oknach). */
    @JvmStatic
    fun title(builder: AlertDialog.Builder, title: CharSequence?): AlertDialog.Builder =
        builder.setIcon(0).setTitle(title)
}
