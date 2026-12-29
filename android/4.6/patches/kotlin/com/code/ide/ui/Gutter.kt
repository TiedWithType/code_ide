package com.code.ide.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.text.Editable
import android.text.Layout
import android.text.TextWatcher
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.code.ide.CodeActivity
import com.code.ide.editor.RunAction

/**
 * Numery linii obok edytora:
 * rysowane w onDraw tylko dla widocznych linii, na wysokości linii bazowych układu edytora. Przy zawijaniu numer
 * stoi przy pierwszym wierszu ekranowym linii. Rozmiar, krój i kolor jak dotąd ustawia CodeActivity
 * (setTextSize/setTypeface/setTextColor), tło = tło motywu. W package.json obok numerów stoją strzałki uruchamiające skrypty.
 */
class Gutter @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : TextView(context, attrs), TextWatcher {
    private var editor: TextView? = null
    private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val markPaint = Paint()
    private val clip = Rect()
    private val loc = IntArray(2)
    private val relayout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> invalidate() }

    /** Liczba znaków '\n' w tekście edytora (liczona przyrostowo z TextWatchera). */
    private var newlines = 0
    private var digits = 0

    /** Pamięć ostatniego liczenia: przed [cacheOffset] jest [cacheCount] znaków '\n'. */
    private var cacheOffset = 0
    private var cacheCount = 0

    /** Numer linii → skrypt; null – do policzenia. */
    private var scripts: Map<Int, String>? = null
    private var touchY = 0f
    private val arrow = Path()

    private fun scripts(): Map<Int, String> = scripts
        ?: ((context as? CodeActivity)?.let { a -> editor?.let { RunAction.scripts(a, it.text) } } ?: emptyMap()).also { scripts = it }

    private fun arrowSpace() = if (scripts().isEmpty()) 0 else (textSize * 1.3f).toInt()

    /** Skrypt najbliżej [y], nie dalej niż pół palca: wiersze są niższe od palca. */
    private fun scriptAt(y: Float): String? {
        val layout = editor?.layout ?: return null
        val dy = shift()
        val near = scripts().minByOrNull { (line, _) -> Math.abs(rowOf(layout, line) + dy - y) } ?: return null
        return near.value.takeIf { Math.abs(rowOf(layout, near.key) + dy - y) <= 16 * resources.displayMetrics.density }
    }

    /** Środek pierwszego wiersza ekranowego linii [line]. */
    private fun rowOf(layout: Layout, line: Int): Float {
        val text = editor!!.text
        var at = 0
        repeat(line) { at = text.indexOf('\n', at) + 1 }
        val row = layout.getLineForOffset(at)
        return (layout.getLineTop(row) + layout.getLineBottom(row)) / 2f
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            touchY = e.y
            if (scriptAt(touchY) == null) return false
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean {
        super.performClick()
        val name = scriptAt(touchY) ?: return false
        RunAction.show(context as CodeActivity, name)
        return true
    }

    fun attach(e: TextView) {
        if (editor === e) return reviewScripts()
        editor?.removeTextChangedListener(this)
        editor?.removeOnLayoutChangeListener(relayout)
        editor = e
        e.addTextChangedListener(this)
        e.addOnLayoutChangeListener(relayout)
        newlines = count(e.text, 0, e.text.length)
        resetCache()
        reviewScripts()
        updateWidth()
        invalidate()
    }

    /** Numery ukryte: bez słuchacza (po ponownym włączeniu [attach] liczy linie od nowa). */
    fun detach() {
        editor?.removeTextChangedListener(this)
        editor?.removeOnLayoutChangeListener(relayout)
        editor = null
    }

    /** Strzałki pojawiły się albo zniknęły: inna szerokość i dotyk. */
    private fun reviewScripts() {
        scripts = null
        val any = scripts().isNotEmpty()
        if (any != isClickable) { isClickable = any; requestLayout() }
        invalidate()
    }

    private fun resetCache() {
        cacheOffset = 0
        cacheCount = 0
    }

    // --- licznik linii ------------------------------------------------------------------------------------------

    override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
        newlines -= count(s, start, start + count)
        if (start < cacheOffset) resetCache()
    }

    override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
        newlines += count(s, start, start + count)
    }

    override fun afterTextChanged(s: Editable) {
        reviewScripts()
        updateWidth()
        invalidate()
    }

    /** Numer (od 0) linii tekstu, w której leży [offset]: liczenie '\n' od zapamiętanego miejsca. */
    private fun lineAt(text: CharSequence, offset: Int): Int {
        if (offset < cacheOffset / 2) resetCache()
        if (offset >= cacheOffset) cacheCount += count(text, cacheOffset, offset)
        else cacheCount -= count(text, offset, cacheOffset)
        cacheOffset = offset
        return cacheCount
    }

    private fun updateWidth() {
        val d = digitsOf(newlines + 1)
        if (d != digits) {
            digits = d
            requestLayout()
        }
    }

    // --- pomiar i rysowanie -------------------------------------------------------------------------------------

    override fun setTextSize(unit: Int, size: Float) {
        super.setTextSize(unit, size)
        digits = 0
        updateWidth()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        numberPaint.set(paint)
        val w = (numberPaint.measureText("9") * digitsOf(newlines + 1)).toInt() + arrowSpace() + paddingLeft + paddingRight + (6 * resources.displayMetrics.density).toInt()
        setMeasuredDimension(w, View.getDefaultSize(suggestedMinimumHeight, heightMeasureSpec))
    }

    /** Przesunięcie układu tekstu edytora względem tego widoku. */
    private fun shift(): Int {
        val e = editor ?: return 0
        e.getLocationInWindow(loc)
        val editorY = loc[1]
        getLocationInWindow(loc)
        return editorY - loc[1] + e.totalPaddingTop - e.scrollY
    }

    private fun drawArrow(canvas: Canvas, y: Float) {
        val h = textSize * 0.36f
        val left = paddingLeft + textSize * 0.25f
        arrow.rewind(); arrow.moveTo(left, y - h); arrow.lineTo(left + h * 1.7f, y); arrow.lineTo(left, y + h); arrow.close()
        numberPaint.color = Ui.accent(context)
        canvas.drawPath(arrow, numberPaint)
    }

    override fun onDraw(canvas: Canvas) {
        val e = editor ?: return
        val layout = e.layout ?: return
        if (!canvas.getClipBounds(clip)) return
        val dy = shift()
        val text = e.text
        if (layout.lineCount == 0) return
        val first = layout.getLineForVertical(maxOf(0, clip.top - dy))
        val last = layout.getLineForVertical(maxOf(0, clip.bottom - dy))
        numberPaint.set(paint)
        numberPaint.color = currentTextColor
        numberPaint.textAlign = Paint.Align.RIGHT
        val x = (width - paddingRight).toFloat()
        var number = lineAt(text, layout.getLineStart(first))
        val marks = (context as? CodeActivity)?.problems?.lines().orEmpty()
        for (i in first..last) {
            val start = layout.getLineStart(i)
            val lineStart = start == 0 || (start <= text.length && text[start - 1] == '\n')
            if (i > first && lineStart) number++
            marks[number]?.let { error ->   // cały wiersz numeru, także zawinięte wiersze linii
                markPaint.color = (com.code.ide.editor.EditorProblems.color(error) and 0xFFFFFF) or 0x66000000
                canvas.drawRect(0f, (layout.getLineTop(i) + dy).toFloat(), width.toFloat(), (layout.getLineBottom(i) + dy).toFloat(), markPaint)
            }
            numberPaint.color = if (number in marks) e.currentTextColor else currentTextColor
            if (lineStart) canvas.drawText((number + 1).toString(), x, (layout.getLineBaseline(i) + dy).toFloat(), numberPaint)
            if (lineStart && number in scripts()) drawArrow(canvas, (layout.getLineTop(i) + layout.getLineBottom(i)) / 2f + dy)
        }
    }

    companion object {
        /** Liczba cyfr numeru, co najmniej 2. */
        @JvmStatic
        fun digitsOf(lines: Int): Int {
            var n = lines
            var d = 1
            while (n >= 10) { n /= 10; d++ }
            return maxOf(2, d)
        }

        @JvmStatic
        fun count(s: CharSequence, from: Int, to: Int): Int {
            var n = 0
            for (i in maxOf(0, from) until minOf(to, s.length)) if (s[i] == '\n') n++
            return n
        }

        private fun gutter(a: CodeActivity): Gutter? = a.findViewById(com.code.ide.ui.AppUi.id(a, "lineNumbers", "id"))

        /** Ustawienie „Numery linii” (dawne changeLineNumbers): widoczność numerów i kreski oddzielającej. */
        @JvmStatic
        fun apply(a: CodeActivity, visible: Boolean) {
            val g = gutter(a) ?: return
            val divider = a.findViewById<View>(com.code.ide.ui.AppUi.id(a, "lineDivider", "id"))
            a.updateLineCount = visible
            g.visibility = if (visible) View.VISIBLE else View.GONE
            divider?.visibility = g.visibility
            g.layoutParams?.width = if (visible) ViewGroup.LayoutParams.WRAP_CONTENT else 0
            divider?.layoutParams?.width = if (visible) 1 else 0
            if (visible) g.attach(a.textEditor) else g.detach()
            g.requestLayout()
            divider?.requestLayout()
        }

        /** Po zmianie tekstu/układu edytora (dawne zadanie UpdateLineCount). */
        @JvmStatic
        fun refresh(a: CodeActivity) {
            val g = gutter(a) ?: return
            if (g.visibility != View.VISIBLE) return
            g.attach(a.textEditor)
            g.updateWidth()
            g.invalidate()
        }
    }
}
