package com.code.ide.editor

import com.code.ide.CodeActivity

import android.util.TypedValue
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import com.code.ide.compat.AppUi

/**
 * Układ edytora (M5v; dawniej adjustOpenedDrawer/adjustClosedDrawer/adjustWrappedTextEditor/adjustMargins/
 * adjustMenus i onConfigurationChanged z $52/$53): szerokość zawijanego pola, marginesy pod prawą szufladą panelu
 * szukania i miejsce paska dodatkowych znaków.
 */
object EditorLayout {

    private fun params(v: View) = v.layoutParams as FrameLayout.LayoutParams

    /** Szuflada otwarta: pasek dodatkowych znaków odsunięty od szuflady i schowany, przycisk „zamknij”. */
    @JvmStatic fun opened(a: CodeActivity) {
        val k = a.keyboardLayout
        params(k).let { it.setMargins(0, 0, a.documentListDrawer.width, it.bottomMargin) }
        k.requestLayout()
        try { if (a.extraKeys && a.keyboard.parent === k) k.removeView(a.keyboard) } catch (_: Exception) {}
        if (a.textWrap) wrapWidth(a, true)
        a.documentListButton.setImageResource(AppUi.id(a, "close_drawer", "drawable"))
    }

    /** Szuflada zamknięta: ukryta, pasek dodatkowych znaków na całą szerokość, panel wraca do listy. */
    @JvmStatic fun closed(a: CodeActivity) {
        a.documentListDrawer.visibility = View.GONE
        val k = a.keyboardLayout
        params(k).let { it.setMargins(0, 0, 0, it.bottomMargin) }
        k.requestLayout()
        if (a.textWrap) wrapWidth(a, false)
        a.documentListButton.setImageResource(AppUi.id(a, "open_drawer", "drawable"))
        a.docFindAnim.displayedChild = 0
        try { if (a.extraKeys && a.keyboard.parent == null) k.addView(a.keyboard) } catch (_: Exception) {}
    }

    /** Zawijanie: pole nie szersze niż obszar obok numerów linii i przycisku albo otwartej szuflady. */
    @JvmStatic fun wrapWidth(a: CodeActivity, drawerOpen: Boolean) {
        val side = if (drawerOpen) a.documentListButton.width else a.documentListDrawer.width
        a.textEditor.maxWidth = a.editorInnerLayout.width - a.lineNumbers.width - a.lineDivider.width - side
    }

    /** Marginesy 2 dp nad dolną krawędzią, potem układ zależny od stanu szuflady (po starcie, z opóźnieniem). */
    @JvmStatic fun menus(a: CodeActivity) {
        val px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 2f, a.resources.displayMetrics).toInt()
        params(a.documentListDrawer).let { it.setMargins(0, 0, it.rightMargin, px) }
        params(a.keyboardLayout).setMargins(0, 0, 0, px)
        params(a.textInfo).setMargins(0, 0, px, px)
        a.documentListDrawer.requestLayout()
        a.keyboardLayout.requestLayout()
        a.textInfo.requestLayout()
        if (a.documentListDrawer.isOpened) opened(a) else closed(a)
    }

    /** Obrót/zmiana rozmiaru: nowa szerokość zawijania i ponowne wczytanie tekstu (po pierwszym układzie, gdy pole ma 0 px). */
    @JvmStatic fun configurationChanged(a: CodeActivity) {
        val apply = {
            if (a.textWrap) wrapWidth(a, a.documentListDrawer.isOpened)
            EditorController.update(a, true)
        }
        if (a.textEditor.width != 0) apply()
        else a.textEditor.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                a.textEditor.viewTreeObserver.removeOnGlobalLayoutListener(this)
                apply()
            }
        })
    }
}
