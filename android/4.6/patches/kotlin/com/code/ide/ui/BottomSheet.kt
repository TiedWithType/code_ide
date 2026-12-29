package com.code.ide.ui

import android.app.Activity
import android.app.Dialog
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.widget.LinearLayout

/** Dolny arkusz Material 3 z uchwytem: menu „Więcej”, lista problemów. Treść trafia do [content]. */
class BottomSheet(a: Activity) {
    private val dialog = Dialog(a)
    val secondary = Ui.appColor(a, "text_secondary", -0x555556)
    val content = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        val edge = Ui.dp(a, 12)
        setPadding(0, edge, 0, edge)
        background = GradientDrawable().apply {
            val r = Ui.dp(a, 28).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            setColor(Ui.attrColor(a, android.R.attr.colorBackgroundFloating, Ui.appColor(a, "app_background", -0xe0e0e1)))
        }
        // pasek nawigacji pod arkuszem: treść nad nim
        setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(0, edge, 0, edge + insets.getInsets(WindowInsets.Type.navigationBars()).bottom)
            insets
        }
        addView(View(a).apply {
            background = GradientDrawable().apply { cornerRadius = Ui.dp(a, 2).toFloat(); setColor((secondary and 0x00FFFFFF) or 0x66000000) }
        }, LinearLayout.LayoutParams(Ui.dp(a, 32), Ui.dp(a, 4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = edge })
    }

    fun dismiss() = dialog.dismiss()

    fun show() {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(content)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(0))
            setGravity(Gravity.BOTTOM)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        AppUi.applyFont(content)
        dialog.show()
    }
}
