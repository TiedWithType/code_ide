package com.code.ide.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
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
 * wysuwa się zza dolnej krawędzi i tam się chowa. Pasek w kolorze wiodącym pokazuje, ile czasu zostało; po cofnięciu karta trwa dalej na poprzednim ekranie.
 * Podobne komunikaty łączą się w jeden, różne czekają na siebie ([NoticeQueue]). Wysłane tuż przed zamknięciem ekranu albo przed jego pokazaniem czeka na następny; toast systemu tylko, gdy aplikacja nie jest na wierzchu.
 */
object Notice {
    /** Karta na ekranie: [out] = 1 schowana za krawędzią, 0 wysunięta (od razu przy przenoszonej z zamkniętego ekranu). */
    private class Shown(val root: ViewGroup, val view: LinearLayout, val above: () -> View?, val margin: Int, private var out: Float) : ViewTreeObserver.OnGlobalLayoutListener {
        val seen: Boolean get() = out < 1f
        private var lift = 0f
        private var slide: ValueAnimator? = null

        override fun onGlobalLayout() {
            lift = lift(root, above())
            if (view.height > 0) view.alpha = 1f
            if (slide == null && out == 1f && view.height > 0) slide(0f) else place()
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

    /** Pasek pozostałego czasu przy dolnej krawędzi karty; przerysowuje się, dopóki czas biegnie. */
    private class TimeBar(private val view: View, color: Int) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        override fun draw(c: Canvas) {
            val part = if (shown?.view === view) queue.fraction(now()) else 0f
            if (part == 0f) return
            fun dp(v: Int) = Ui.dp(view.context, v).toFloat()
            val b = bounds; val left = b.left + dp(20); val bottom = b.bottom - dp(3)
            c.drawRoundRect(left, bottom - dp(3), left + (b.width() - dp(40)) * part, bottom, dp(2), dp(2), paint)
            view.postInvalidateOnAnimation()
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(filter: ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    const val SHORT = NoticeQueue.SHORT
    const val LONG = NoticeQueue.LONG
    private const val WAIT = 1000L
    private const val SLIDE = 220L
    private var watching = false
    private var front: Activity? = null
    private var app: Context? = null
    private val queue = NoticeQueue()
    /** Widok, nad którym staje komunikat (null = dół okna); ustawia start procesu (CodeProvider). */
    @Volatile var anchor: (Activity) -> View? = { null }
    private var shown: Shown? = null
    /** Widoczne ekrany aplikacji; 0 = aplikacja w tle. */
    private var started = 0
    val background get() = started <= 0
    /** Poprzednia karta jeszcze się chowa. */
    private var hiding = false
    private val timeout = Runnable { hide() }
    private val toasts = Runnable { while (queue.busy) queue.next(now())?.takeUnless { queue.resumed }?.let(::system); queue.done() }

    private fun now() = SystemClock.uptimeMillis()

    /** Wołane w onCreate każdego ekranu; rejestruje się raz na proces. */
    fun watch(a: Activity) {
        if (watching) return
        watching = true
        a.application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(a: Activity) {
                front = a
                if (queue.busy) leave()
                next()
            }
            override fun onActivityPaused(a: Activity) {
                if (front === a) front = null
                val s = shown ?: return
                if (a.isFinishing && s.view.context === a) { remove(again = queue.shown?.action == null); next() }
            }
            override fun onActivityDestroyed(a: Activity) { if (shown?.view?.context === a) { remove(); next() } }
            override fun onActivityCreated(a: Activity, state: Bundle?) {}
            override fun onActivityStarted(a: Activity) { started++ }
            override fun onActivityStopped(a: Activity) { started-- }
            override fun onActivitySaveInstanceState(a: Activity, out: Bundle) {}
        })
    }

    /**
     * Z dowolnego wątku. [action] – przycisk w kolorze wiodącym; [ms] = 0: czas według długości tekstu ([SHORT] – udana akcja na pliku, [LONG] – cofnięcie bez kosza); [group] i [many] – łączenie podobnych
     * ([NoticeQueue.Message]).
     */
    fun show(c: Context, text: CharSequence, title: CharSequence? = null, action: CharSequence? = null, ms: Long = 0, group: String? = null,
             many: ((Int) -> CharSequence)? = null, click: () -> Unit = {}) {
        val m = NoticeQueue.Message(text, title, action, ms, group, many, click)
        val context = c.applicationContext ?: c
        Ui.main.post {   // po bieżącym zdarzeniu: ekran, który się właśnie zamyka, ma już isFinishing
            app = context
            if (front != null) leave()
            if (queue.add(m, now())) shown?.let { fill(it.view, m) }
            schedule()
            next()
        }
    }

    /** Karta na ekranie, którego już nie widać, nie wstrzymuje następnych. */
    private fun leave() { if (shown?.view?.context.let { it != null && it !== front }) remove() }

    private fun schedule() {
        Ui.main.removeCallbacks(timeout)
        if (shown != null) Ui.main.postDelayed(timeout, queue.left(now()))
    }

    private fun next() {
        Ui.main.removeCallbacks(toasts)
        if (shown != null || hiding || !queue.busy) return
        val a = front
        if (a != null && !a.isFinishing) queue.next(now())?.let { attach(a, it) }
        else if (watching) Ui.main.postDelayed(toasts, WAIT)
        else toasts.run()
    }

    private fun system(m: NoticeQueue.Message) {
        if (m.action == null) Toast.makeText(app ?: return, listOfNotNull(m.title, m.shown).joinToString("\n"), Toast.LENGTH_LONG).show()
    }

    private fun attach(a: Activity, m: NoticeQueue.Message) {
        fun dp(v: Int) = Ui.dp(a, v)
        val root = a.findViewById<ViewGroup>(android.R.id.content) ?: return queue.done()
        val view = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(AppUi.CARD)
                setStroke(dp(1), AppUi.CARD_FRAME)   // odcina od kart w tym samym kolorze
            }
            elevation = dp(6).toFloat()
            if (!queue.resumed) accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE   // przeniesiona była już odczytana
            foreground = TimeBar(this, AppUi.fill(a))
            setOnClickListener { hide() }
        }
        fill(view, m)
        root.addView(view, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { setMargins(dp(16), dp(8), dp(16), dp(8)) })
        view.alpha = 0f   // do pierwszego układu, od niego wysuwanie
        shown = Shown(root, view, { anchor(a) }, dp(8), if (queue.resumed) 0f else 1f).also(root.viewTreeObserver::addOnGlobalLayoutListener)
        schedule()
    }

    /** Treść karty, także podmieniana w widocznej. */
    private fun fill(view: LinearLayout, m: NoticeQueue.Message) {
        val a = view.context
        fun dp(v: Int) = Ui.dp(a, v)
        val primary = Ui.color(a, "text_primary")
        val texts = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            m.title?.let { addView(Ui.text(a, it, 15f, true, primary)) }
            addView(Ui.text(a, m.shown, if (m.title == null) 15f else 13f, false,
                if (m.title == null) primary else Ui.color(a, "text_secondary")).apply {
                maxLines = 5
                ellipsize = TextUtils.TruncateAt.END
            })
        }
        view.removeAllViews()
        view.setPadding(dp(16), dp(8), dp(if (m.action == null) 16 else 8), dp(10))
        view.addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))   // długi tekst zostawia miejsce na przycisk
        m.action?.let { label ->
            view.addView(Ui.button(a, label, AppUi.BTN_PRIMARY) { hide(); m.click() }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(12) })
        }
        AppUi.applyFont(view)
    }

    /** Przesunięcie w górę ponad klawiaturę ekranową, wiersz dodatkowych klawiszy i pasek problemów. */
    private fun lift(root: View, keys: View?): Float {
        val frame = Rect().also(root::getWindowVisibleDisplayFrame)
        val at = IntArray(2)
        root.getLocationOnScreen(at)
        val end = at[1] + root.height - root.paddingBottom   // odstęp od paska nawigacji i klawiatury ([AppUi.fitBars])
        var limit = minOf(frame.bottom, end)
        if (keys != null && keys.isShown && keys.height > 0) { keys.getLocationOnScreen(at); limit = minOf(limit, at[1]) }
        return (limit - end).toFloat()
    }

    /** Chowa widoczną kartę; po niej wysuwa się następna. */
    fun hide() {
        val s = shown ?: return
        shown = null
        queue.done()
        Ui.main.removeCallbacks(timeout)
        hiding = true
        s.slide(1f) { if (hiding) { hiding = false; s.remove(); next() } }
    }

    /** Komunikat grupy [group] nieaktualny: znika z ekranu i z kolejki. */
    fun drop(group: String) {
        queue.drop(group)
        if (queue.shown?.group == group) hide()
    }

    private fun remove(again: Boolean = false) {
        val s = shown ?: return
        shown = null
        queue.done(again, s.seen)
        Ui.main.removeCallbacks(timeout)
        s.remove()
    }
}
