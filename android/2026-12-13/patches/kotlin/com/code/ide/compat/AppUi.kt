package com.code.ide.compat

import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

/** Wspólne elementy wyglądu: czcionka aplikacji (Quicksand), tytuły okien, napisy po nazwie zasobu. */
object AppUi {
    private var font: Typeface? = null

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

    private fun fonts(view: View, typeface: Typeface) {
        if (view is TextView) view.typeface = Typeface.create(typeface, view.typeface?.style ?: Typeface.NORMAL)
        if (view is ViewGroup) for (i in 0 until view.childCount) fonts(view.getChildAt(i), typeface)
    }

    @JvmStatic
    fun show(builder: AlertDialog.Builder): AlertDialog {
        val dialog = builder.show()
        applyFont(dialog)
        return dialog
    }

    @JvmStatic
    fun title(builder: AlertDialog.Builder, res: Int): AlertDialog.Builder =
        title(builder, builder.context.getText(res))

    @JvmStatic
    fun title(builder: AlertDialog.Builder, title: CharSequence?): AlertDialog.Builder {
        val view = LayoutInflater.from(builder.context)
            .inflate(id(builder.context, "warning_dialog_title", "layout"), null)
        view.findViewById<TextView>(android.R.id.title).text = title
        builder.setIcon(0)
        return builder.setCustomTitle(view)
    }
}
