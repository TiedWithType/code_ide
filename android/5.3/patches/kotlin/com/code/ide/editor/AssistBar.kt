package com.code.ide.editor

import android.app.Activity
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import com.code.ide.syntax.Words
import com.code.ide.ui.AppUi
import com.code.ide.ui.Icons
import com.code.ide.ui.ListRows
import com.code.ide.ui.Ui

/** Pasek nad klawiaturą dla [EditorAssist]: podpowiedzi przesuwane w bok i parametry wywołania; pokazuje, zaznacza i trzyma się klawiatury. */
internal class AssistBar(private val activity: Activity, private val editor: CodeView, private val dismiss: () -> Unit, private val snooze: () -> Unit,
    /** Lista przestała być aktualna; true = policz ją od nowa. */
    private val stale: (Boolean) -> Unit) {
    /** Podpowiedź: blok, Emmet albo słowo ([word]; [kind] – rodzaj z typów); [apply] zwraca false, gdy tekst zmienił się od pokazania. */
    class Suggestion(val name: String, val preview: String, val block: Boolean, val word: Words.Item? = null, val kind: String? = null, val apply: () -> Boolean) {
        fun echo() = !block && word == null && preview.startsWith(name) && preview.drop(name.length).all { it in ": ;" }
    }

    /** Parametry wywołania, w którym stoi kursor: [now] – bieżący, [at] – początek argumentów. */
    class Sign(val at: Int, val before: String, val now: String, val after: String, val note: String)

    private var popup: PopupWindow? = null
    val isOpen: Boolean get() = popup != null
    /** Wywołanie, dla którego użytkownik zamknął parametry. */
    var signOff = -1
    /** Pozycja kursora, dla której pokazano obecną listę (ruch kursora w tym miejscu jej nie odświeża). */
    var cursor = -1; private set
    /** Dolna granica i szerokość okna edytora, dla których ustawiono listę. */
    private var limit = 0
    private var screen = 0
    private val follow = ViewTreeObserver.OnGlobalLayoutListener { followKeyboard() }

    /** Pokazane podpowiedzi z widokami; [selected] zatwierdza Tab, [chosen] = wybrana strzałkami. */
    var shown = emptyList<Suggestion>(); private set
    private var views = emptyList<View>()
    private var selected = 0
    var chosen = false; private set
    /** Początek słowa, którego dotyczy lista. */
    var start = -1; private set
    val current: Suggestion? get() = shown.getOrNull(selected)

    fun move(by: Int) {
        chosen = true
        select((selected + by + shown.size) % shown.size)
    }

    private fun select(index: Int) {
        selected = index
        for ((i, v) in views.withIndex()) v.isSelected = i == index
        val v = views.getOrNull(index) ?: return
        if (index > 0 || chosen) v.post { v.requestRectangleOnScreen(Rect(0, 0, v.width, v.height), false) }
    }

    fun hide() {
        if (popup != null) editor.viewTreeObserver.removeOnGlobalLayoutListener(follow)
        popup?.dismiss()
        popup = null
        cursor = -1
        shown = emptyList(); views = emptyList(); chosen = false
    }

    private fun dp(v: Int) = Ui.dp(activity, v)

    fun show(list: List<Suggestion>, wordStart: Int, at: Int, sign: Sign? = null) {
        if (sign?.at != signOff) signOff = -1
        val call = sign?.takeIf { signOff < 0 }
        if (list.isEmpty() && call == null || activity.isFinishing) { hide(); return }
        val primary = Ui.appColor(activity, "text_primary", Ui.primary(activity))
        val secondary = Ui.appColor(activity, "text_secondary", Ui.secondary(activity))

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(INSET), 0, dp(INSET), dp(INSET))
        }
        val keep = if (chosen) shown.getOrNull(selected)?.name else null
        val items = list.map { s -> chip(s, primary, secondary).also { ListRows.card(it, true, true, s === list.first(), s === list.last(), selected = accent()) } }
        if (call != null) card.addView(parameters(call, primary, secondary))
        if (items.isNotEmpty()) {
            val strip = LinearLayout(activity)
            for ((i, v) in items.withIndex()) strip.addView(v,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT).apply { if (i > 0) marginStart = dp(2) })
            strip.addView(iconButton("snooze", "assist_hide") { snooze() })
            val bar = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
            bar.addView(HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                addView(strip)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            bar.addView(iconButton("close", "assist_close") { dismiss() })
            card.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(INSET) })
        }
        AppUi.applyFont(card)
        val frame = Rect()
        editor.getWindowVisibleDisplayFrame(frame)
        val width = minOf(frame.width() - dp(16), dp(560))
        limit = bottomLimit(frame); screen = frame.width()
        shown = list
        views = items
        start = wordStart
        val same = shown.indexOfFirst { it.name == keep }
        chosen = same >= 0
        select(maxOf(same, 0))
        card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val x = frame.left + (frame.width() - width) / 2
        val room = card.measuredHeight + dp(8)
        // pasek nie zasłania wiersza z kursorem: gdy pod nim brakuje miejsca, stoi nad nim
        val caret = editor.caretLine()
        val y = maxOf(frame.top, (if (caret != null && caret.last > limit - room && caret.first - room > frame.top) minOf(caret.first, limit) else limit) - room)
        cursor = at
        popup?.let { open ->
            if (open.isShowing) {   // to samo okno, nowa zawartość – bez znikania i animacji
                // setContentView nie działa na widocznym oknie – podmieniamy zawartość ramki
                (open.contentView as? FrameLayout)?.run { removeAllViews(); addView(card) }
                open.update(x, y, width, card.measuredHeight)
                return
            }
        }
        popup?.dismiss()
        val corner = dp(20 + INSET).toFloat()   // współśrodkowo z rogami skrajnych kart
        val holder = FrameLayout(activity).apply {
            addView(card)
            // okno nie przyjmuje klawiszy, ale po naciśnięciu klawisza system i tak zaznaczałby w nim pierwszy przycisk („Ukryj”)
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, corner)
            }
            clipToOutline = true
        }
        val window = PopupWindow(holder, width, card.measuredHeight, false).apply {
            setBackgroundDrawable(GradientDrawable().apply {
                cornerRadius = corner
                setColor(AppUi.BACK)   // jak listy wyboru: ciemniejsze od kart
                setStroke(dp(1), AppUi.CARD_FRAME)
            })
            elevation = dp(8).toFloat()
            inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
            animationStyle = android.R.style.Animation_Toast
            isOutsideTouchable = false
        }
        popup = window
        try {
            window.showAtLocation(editor, Gravity.TOP or Gravity.START, x, y)
            editor.viewTreeObserver.run { removeOnGlobalLayoutListener(follow); addOnGlobalLayoutListener(follow) }
        } catch (e: RuntimeException) {
            popup = null
            cursor = -1
        }
    }

    /** Lista trzyma się klawiatury: zamknięcie klawiatury albo obrót ekranu ją chowa, inna wysokość klawiatury przesuwa. */
    private fun followKeyboard() {
        val open = popup ?: return
        val frame = Rect().also(editor::getWindowVisibleDisplayFrame)
        val now = bottomLimit(frame)
        if (now == limit && frame.width() == screen) return
        if (frame.width() != screen || now - limit > dp(KEYBOARD)) {
            stale(false)
            hide()
            return
        }
        limit = now
        open.update(frame.left + (frame.width() - open.width) / 2, maxOf(frame.top, now - open.height - dp(8)), open.width, open.height)
    }

    /** Dolna granica paska: nad widocznym wierszem dodatkowych klawiszy i paskiem problemów. */
    private fun bottomLimit(frame: Rect): Int {
        val keys = EditorProblems.bottom(activity) ?: return frame.bottom
        if (!keys.isShown || keys.height == 0) return frame.bottom
        val at = IntArray(2)
        keys.getLocationOnScreen(at)
        return minOf(frame.bottom, at[1])
    }

    /** Przycisk nagłówka 40 dp; fala dotyku w kole tej wielkości, żeby nie wychodziła poza kartę. */
    private fun iconButton(icon: String, label: String, click: () -> Unit) =
        ListRows.iconButton(activity, icon, AppUi.text(activity, label)) { click() }.apply {
            (background as? RippleDrawable)?.radius = dp(20)
            scaleType = ImageView.ScaleType.CENTER
            tooltipText = contentDescription
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        }

    /** Podpowiedź na pasku: ikona rodzaju, nazwa i podgląd rozwinięcia albo miejsce, z którego przyjdzie import. */
    private fun chip(s: Suggestion, primary: Int, secondary: Int): View {
        val (label, icon) = when {
            s.word == null -> if (s.block) "assist_snippet" to "blocks" else "assist_emmet" to "emmet"
            s.word.keyword -> "assist_keyword" to "code"
            s.kind == null -> "assist_word" to "notes"
            s.kind == "string" -> "assist_value" to "notes"
            s.kind in FILES -> "assist_file" to "file"
            else -> "assist_typed" to "pairs"
        }
        return LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(44)
            setPadding(dp(12), 0, dp(14), 0)
            contentDescription = AppUi.text(activity, label) + ": " + s.name
            setOnClickListener { s.apply() }
            addView(ImageView(activity).apply {
                setImageDrawable(Icons.get(activity, icon))
                imageTintList = AppUi.tint(activity)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(8) })
            addView(TextView(activity).apply {
                text = if (s.preview.isEmpty()) s.name else SpannableStringBuilder(s.name + "  " + s.preview).apply {
                    setSpan(ForegroundColorSpan(secondary), s.name.length, length, 0)
                }
                textSize = 14f
                setTextColor(primary)
                maxLines = 1
                maxWidth = dp(240)
                ellipsize = TextUtils.TruncateAt.END
            })
        }
    }

    /** Kolor podpowiedzi, którą zatwierdzi Tab: karta z domieszką koloru wiodącego. */
    private fun accent(): Int {
        val base = AppUi.CARD
        val tint = AppUi.fill(activity)
        fun mix(shift: Int) = ((base shr shift and 0xFF) * 7 + (tint shr shift and 0xFF) * 3) / 10 shl shift
        return 0xFF shl 24 or mix(16) or mix(8) or mix(0)
    }

    /** Parametry wywołania, bieżący wyróżniony; dotknięcie chowa je do następnego wywołania. */
    private fun parameters(s: Sign, primary: Int, secondary: Int) = TextView(activity).apply {
        // długa lista: nazwa funkcji i to, co tuż przed bieżącym
        val before = if (s.before.length > MAX_BEFORE) s.before.substringBefore('(') + "(… " + s.before.takeLast(MAX_BEFORE / 3).substringAfter(' ') else s.before
        text = SpannableStringBuilder(before).append(s.now).append(s.after).apply {
            for (span in listOf(StyleSpan(Typeface.BOLD), ForegroundColorSpan(AppUi.fill(activity)))) setSpan(span, before.length, before.length + s.now.length, 0)
            if (s.note.isNotEmpty()) append("\n" + s.note).setSpan(ForegroundColorSpan(secondary), length - s.note.length, length, 0)
        }
        textSize = 13f
        setTextColor(primary)
        maxLines = 4
        ellipsize = TextUtils.TruncateAt.END
        setPadding(dp(8), dp(INSET + 2), dp(8), dp(2))
        setOnClickListener { signOff = s.at; stale(shown.isNotEmpty()); if (shown.isEmpty()) hide() }
    }

    private companion object {
        const val MAX_BEFORE = 90
        const val INSET = 8
        val FILES = setOf("script", "directory", "external module name")
        /** O ile dp musi się odsłonić, żeby uznać to za zamknięcie klawiatury. */
        const val KEYBOARD = 150
    }
}
