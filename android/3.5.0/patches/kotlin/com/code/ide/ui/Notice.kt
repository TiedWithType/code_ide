package com.code.ide.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewTreeObserver
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast

/**
 * Wspólne powiadomienie: karta szerokości treści u dołu widocznego ekranu (nad klawiaturą i dodatkowymi klawiszami), opcjonalnie z przyciskiem;
 * wysuwa się zza dolnej krawędzi i tam się chowa.
 * Wysłane tuż przed zamknięciem ekranu albo przed jego pokazaniem czeka na następny; toast systemu tylko, gdy aplikacja nie jest na wierzchu.
 */
object Notice {
    private class Message(val context: Context, val text: CharSequence, val title: CharSequence?, val action: CharSequence?, val ms: Long, val click: () -> Unit)
    /** Karta na ekranie: [out] = 1 schowana za krawędzią, 0 wysunięta. */
    private class Shown(val message: Message, val root: ViewGroup, val view: View, val keys: View?, val margin: Int) : ViewTreeObserver.OnGlobalLayoutListener {
        private var out = 1f
        private var lift = 0f
        private var slide: ValueAnimator? = null

        override fun onGlobalLayout() {
            lift = lift(root, keys)
            if (slide == null && view.height > 0) { view.alpha = 1f; slide(0f) } else place()
        }

        /** Część poniżej krawędzi (klawiatury, dodatkowych klawiszy) jest obcięta, żeby karta ich nie zasłaniała. */
        private fun place() {
            val shift = out * (view.height + margin)
            view.translationY = lift + shift
            view.clipBounds = if (out == 0f) null else Rect(-margin, -margin, view.width + margin, (view.height + margin - shift).toInt())
        }

        fun slide(to: Float, end: () -> Unit = {}) {
            slide?.cancel()
            slide = ValueAnimator.ofFloat(out, to).apply {
                duration = SLIDE
                interpolator = if (to == 0f) DecelerateInterpolator() else AccelerateInterpolator()
                addUpdateListener { out = it.animatedValue as Float; place() }
                addListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(a: Animator) = end() })
                start()
            }
        }
        fun remove() { slide?.cancel(); root.viewTreeObserver.removeOnGlobalLayoutListener(this); root.removeView(view) }
    }

    private const val WAIT = 1000L
    private const val SLIDE = 220L
    private var watching = false
    private var front: Activity? = null
    private var waiting: Message? = null
    private var shown: Shown? = null
    private val timeout = Runnable { hide() }

    /** Wołane w onCreate każdego ekranu; rejestruje się raz na proces. */
    fun watch(a: Activity) {
        if (watching) return
        watching = true
        a.application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(a: Activity) {
                front = a
                waiting?.let { waiting = null; deliver(it) }
            }
            override fun onActivityPaused(a: Activity) {
                if (front === a) front = null
                val s = shown ?: return
                if (a.isFinishing && s.view.context === a) { hide(false); if (s.message.action == null) deliver(s.message) }
            }
            override fun onActivityDestroyed(a: Activity) { if (shown?.view?.context === a) hide(false) }
            override fun onActivityCreated(a: Activity, state: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, out: Bundle) {}
        })
    }

    /** Z dowolnego wątku; nowe zastępuje poprzednie. [action] – przycisk w kolorze wiodącym; [ms] = 0: czas według długości tekstu. */
    fun show(c: Context, text: CharSequence, title: CharSequence? = null, action: CharSequence? = null, ms: Long = 0, click: () -> Unit = {}) {
        val m = Message(c.applicationContext ?: c, text, title, action, if (ms > 0) ms else (2500L + 40 * text.length).coerceAtMost(6000), click)
        Ui.main.post { deliver(m) }   // po bieżącym zdarzeniu: ekran, który się właśnie zamyka, ma już isFinishing
    }

    private fun deliver(m: Message) {
        val a = front
        if (a != null && !a.isFinishing) return attach(a, m)
        if (!watching) return system(m)
        waiting = m
        Ui.main.postDelayed({ if (waiting === m) { waiting = null; system(m) } }, WAIT)
    }

    private fun system(m: Message) {
        if (m.action == null) Toast.makeText(m.context, listOfNotNull(m.title, m.text).joinToString("\n"), Toast.LENGTH_LONG).show()
    }

    private fun attach(a: Activity, m: Message) {
        hide(false)
        fun dp(v: Int) = Ui.dp(a, v)
        val root = a.findViewById<ViewGroup>(android.R.id.content) ?: return system(m)
        val primary = Ui.appColor(a, "text_primary", Ui.primary(a))
        val texts = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            m.title?.let { addView(Ui.text(a, it, 15f, true, primary)) }
            addView(Ui.text(a, m.text, if (m.title == null) 15f else 13f, false,
                if (m.title == null) primary else Ui.appColor(a, "text_secondary", Ui.secondary(a))).apply {
                maxLines = 5
                ellipsize = TextUtils.TruncateAt.END
            })
        }
        val view = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            setPadding(dp(16), dp(8), dp(if (m.action == null) 16 else 8), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(a.getColor(android.R.color.system_neutral1_800))
                setStroke(dp(1), AppUi.CARD_FRAME)   // odcina od kart w tym samym kolorze
            }
            elevation = dp(6).toFloat()
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setOnClickListener { hide() }
            addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))   // długi tekst zostawia miejsce na przycisk
            m.action?.let { label ->
                addView(Ui.button(a, label, AppUi.BTN_PRIMARY) { hide(); m.click() }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(12) })
            }
        }
        AppUi.applyFont(view)
        root.addView(view, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { setMargins(dp(16), dp(8), dp(16), dp(8)) })
        view.alpha = 0f   // do pierwszego układu, od niego wysuwanie
        shown = Shown(m, root, view, a.findViewById(AppUi.id(a, "keyboard", "id")), dp(8)).also(root.viewTreeObserver::addOnGlobalLayoutListener)
        Ui.main.postDelayed(timeout, m.ms)
    }

    /** Przesunięcie w górę ponad klawiaturę ekranową i wiersz dodatkowych klawiszy. */
    private fun lift(root: View, keys: View?): Float {
        val frame = Rect().also(root::getWindowVisibleDisplayFrame)
        val at = IntArray(2)
        root.getLocationOnScreen(at)
        val end = at[1] + root.height - root.paddingBottom   // odstęp od paska nawigacji i klawiatury ([AppUi.fitBars])
        var limit = minOf(frame.bottom, end)
        if (keys != null && keys.isShown && keys.height > 0) { keys.getLocationOnScreen(at); limit = minOf(limit, at[1]) }
        return (limit - end).toFloat()
    }

    fun hide(animate: Boolean = true) {
        val s = shown ?: return
        shown = null
        Ui.main.removeCallbacks(timeout)
        if (animate) s.slide(1f, s::remove) else s.remove()
    }
}
