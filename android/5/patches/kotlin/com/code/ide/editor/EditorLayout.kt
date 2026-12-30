package com.code.ide.editor

import com.code.ide.CodeActivity

import android.util.TypedValue
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout

/**
 * Układ edytora: szerokość zawijanego pola i marginesy paska informacji. Panel szukania jest paskiem nad tekstem
 * ([FindPanel]), więc nie zabiera szerokości.
 */
object EditorLayout {

    private fun params(v: View) = v.layoutParams as FrameLayout.LayoutParams

    /** Zawijanie: pole nie szersze niż obszar obok numerów linii. */
    @JvmStatic fun wrapWidth(a: CodeActivity) {
        (a.textEditor as? ObservableEditText)?.maxWidth = a.editorInnerLayout.width - a.lineNumbers.width - a.lineDivider.width
    }

    /** Marginesy 2 dp nad dolną krawędzią (po starcie, z opóźnieniem). */
    @JvmStatic fun menus(a: CodeActivity) {
        val px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 2f, a.resources.displayMetrics).toInt()
        params(a.keyboardLayout).setMargins(0, 0, 0, px)
        params(a.textInfo).setMargins(0, 0, px, px)
        a.keyboardLayout.requestLayout()
        a.textInfo.requestLayout()
    }

    /** Obrót/zmiana rozmiaru: nowa szerokość zawijania i ponowne wczytanie tekstu (po pierwszym układzie, gdy pole ma 0 px). */
    @JvmStatic fun configurationChanged(a: CodeActivity) {
        val e = a.textEditor as? ObservableEditText ?: return   // własny edytor układa się sam
        val apply = {
            if (a.textWrap) wrapWidth(a)
            EditorController.update(a, true)
        }
        if (e.width != 0) apply()
        else e.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                e.viewTreeObserver.removeOnGlobalLayoutListener(this)
                apply()
            }
        })
    }
}
