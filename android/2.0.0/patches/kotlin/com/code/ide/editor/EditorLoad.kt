package com.code.ide.editor

import com.code.ide.CodeActivity

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.code.ide.document.Document
import com.code.ide.compat.AppUi
import com.code.ide.compat.Ui

/**
 * Wczytanie tekstu bieżącego dokumentu do edytora (M5o).
 * - onStart: od razu (w 1.0.0 dopiero po 500 ms – przy starcie aplikacji pusty edytor przez pół sekundy);
 * - duży tekst (≥ [LARGE] znaków), także przy zmianie karty: najpierw karta „Wczytywanie pliku…” z kółkiem postępu,
 *   tekst po jej narysowaniu, potem karta znika;
 * - pozycja przewinięcia przed pierwszym rysowaniem po ułożeniu tekstu (dawniej po 500 ms – skok widoku).
 */
object EditorLoad {
    const val LARGE = 150_000
    private const val TAG = "code.ide.loading"

    /** onStart (smali): zamiast updateEditor(true) po 500 ms. */
    @JvmStatic
    fun start(a: CodeActivity) = update(a, true)

    @JvmStatic
    fun update(a: CodeActivity, keep: Boolean) {
        val d = a.compatDocument() as? Document
        val host = a.editorOuterLayout
        host?.findViewWithTag<View>(TAG)?.let { host.removeView(it) }   // poprzednie, jeszcze niewczytane
        if (d == null || host == null || d.textLength() < LARGE || a.isFinishing) { EditorController.update(a, keep); return }
        val card = overlay(a, d.getName())
        host.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        var started = false
        lateinit var listener: ViewTreeObserver.OnDrawListener
        listener = ViewTreeObserver.OnDrawListener {
            if (started) return@OnDrawListener
            started = true
            // po zakończeniu bieżącej klatki (karta już widoczna); w onDraw nie wolno zdjąć słuchacza
            card.post {
                card.viewTreeObserver.removeOnDrawListener(listener)
                if (card.parent == null || a.isFinishing) return@post   // zastąpione nowszym wywołaniem
                try { EditorController.update(a, keep) } finally { host.removeView(card) }
            }
        }
        card.viewTreeObserver.addOnDrawListener(listener)
    }

    /** Przewinięcie z dokumentu przed pierwszym rysowaniem po ułożeniu tekstu (wołane z updateEditor). */
    @JvmStatic
    fun restoreScroll(a: CodeActivity, d: Document) {
        val scroll = a.findViewById<ScrollView>(AppUi.id(a, "scrollview", "id")) ?: return
        val x = d.getScrollPositionX(); val y = d.getScrollPositionY()
        if (x == 0 && y == 0) { scroll.scrollTo(0, 0); return }
        val vto = scroll.viewTreeObserver
        vto.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (scroll.viewTreeObserver.isAlive) scroll.viewTreeObserver.removeOnPreDrawListener(this)
                scroll.scrollTo(x, y)
                return true
            }
        })
    }

    private fun overlay(a: CodeActivity, name: String): View {
        val dp = a.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        val primary = Ui.appColor(a, "text_primary", -0x1)
        val secondary = Ui.appColor(a, "text_secondary", -0x555556)
        val card = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(px(24), px(24), px(24), px(24))
            background = GradientDrawable().apply {
                cornerRadius = 28 * dp
                setColor(Ui.attrColor(a, android.R.attr.colorBackgroundFloating, Ui.appColor(a, "app_background", -0xe0e0e1)))
            }
            elevation = 6 * dp
            addView(ProgressBar(a).apply {
                isIndeterminate = true
                indeterminateTintList = ColorStateList.valueOf(Ui.appColor(a, "accent_primary", primary))
            }, LinearLayout.LayoutParams(px(40), px(40)).apply { bottomMargin = px(16) })
            addView(TextView(a).apply { text = AppUi.text(a, "loading_file"); textSize = 16f; setTextColor(primary) })
            addView(TextView(a).apply {
                text = name; textSize = 13f; setTextColor(secondary)
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(4) })
        }
        AppUi.applyFont(card)
        return FrameLayout(a).apply {
            tag = TAG
            isClickable = true   // dotyk nie trafia do edytora ze starym tekstem
            addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
                .apply { leftMargin = px(32); rightMargin = px(32) })
        }
    }
}
