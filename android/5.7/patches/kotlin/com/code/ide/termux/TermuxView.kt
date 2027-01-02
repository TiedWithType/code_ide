package com.code.ide.termux

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.Typeface
import android.text.InputType
import android.util.TypedValue
import android.view.ActionMode
import android.view.GestureDetector
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.OverScroller
import com.code.ide.ui.Ui
import com.termux.terminal.KeyHandler
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TextStyle
import com.termux.view.TerminalRenderer

/** Ekran terminala Termuksa: rysuje emulator [TermuxSession], przyjmuje klawiaturę, przewijanie i zaznaczanie. */
class TermuxView(context: Context) : View(context) {
    var session: TermuxSession? = null
        set(value) { field = value; top = 0; clearSelection(); resize() }
    /** Skrót aplikacji wciśnięty na klawiaturze; true – obsłużony. */
    var shortcut: (Int, KeyEvent) -> Boolean = { _, _ -> false }
    /** Dotknięty wiersz i znak w nim; true – był tam odnośnik. */
    var tapped: (String, Int) -> Boolean = { _, _ -> false }
    /** Ctrl z paska klawiszy: działa na następny znak. */
    var control = false
        set(value) { field = value; controlChanged(value) }
    var controlChanged: (Boolean) -> Unit = {}

    private val pad = Ui.dp(context, 8)
    private var renderer: TerminalRenderer? = null
    private var top = 0   // pierwszy widoczny wiersz: 0 – bieżący ekran, ujemne – historia
    private val scroller = OverScroller(context)
    private var flung = 0
    private var rest = 0f
    private var from: Pair<Int, Int>? = null   // zaznaczenie: kolumna i wiersz obu końców
    private var to: Pair<Int, Int>? = null
    private var selecting = false
    private var mode: ActionMode? = null
    private var input: Input? = null
    private var accent = 0
    private val manager get() = context.getSystemService(InputMethodManager::class.java)
    private val emulator get() = session?.emulator

    init { isFocusable = true; isFocusableInTouchMode = true; isLongClickable = true }

    fun font(face: Typeface, sp: Float) {
        renderer = TerminalRenderer(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics).toInt(), face)
        resize()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = resize()

    private fun resize() {
        val r = renderer ?: return
        if (width > 0 && height > 0) session?.resize(maxOf(4, ((width - 2 * pad) / r.fontWidth).toInt()), maxOf(4, (height - 2 * pad) / r.fontLineSpacing), r.fontWidth.toInt(), r.fontLineSpacing)
        top = 0
        invalidate()
    }

    /** Nowe wyjście: przewinięta historia i zaznaczenie zostają w miejscu. */
    fun changed() {
        val e = emulator ?: return
        val moved = e.scrollCounter
        e.clearScrollCounter()
        if (top != 0) top = (top - moved).coerceIn(-e.screen.activeTranscriptRows, 0)
        if (moved != 0 && from != null) {
            from = from?.let { it.first to it.second - moved }; to = to?.let { it.first to it.second - moved }
            if (minOf(from!!.second, to!!.second) < -e.screen.activeTranscriptRows) clearSelection()
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val e = emulator ?: return
        canvas.drawColor(e.mColors.mCurrentColors[TextStyle.COLOR_INDEX_BACKGROUND])
        canvas.translate(pad.toFloat(), pad.toFloat())
        val (a, b) = selection() ?: (NONE to NONE)
        renderer?.render(e, canvas, top, a.second, b.second, a.first, b.first)
    }

    // --- przewijanie, dotyk i zaznaczanie ---------------------------------------------------------------------

    private fun cell(e: MotionEvent): Pair<Int, Int> {
        val r = renderer ?: return 0 to 0
        val t = emulator ?: return 0 to 0
        return ((e.x - pad) / r.fontWidth).toInt().coerceIn(0, t.mColumns - 1) to ((e.y - pad) / r.fontLineSpacing).toInt().coerceIn(0, t.mRows - 1) + top
    }

    private fun scroll(rows: Int, at: MotionEvent?) {
        val e = emulator ?: return
        val up = rows < 0
        when {
            e.isMouseTrackingActive -> { val (x, y) = at?.let(::cell) ?: (0 to 0); repeat(Math.abs(rows)) { e.sendMouseEvent(if (up) TerminalEmulator.MOUSE_WHEELUP_BUTTON else TerminalEmulator.MOUSE_WHEELDOWN_BUTTON, x + 1, y + 1, true) } }
            e.isAlternateBufferActive -> repeat(Math.abs(rows)) { key(if (up) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN) }   // less, nano, vim
            else -> { top = (top + rows).coerceIn(-e.screen.activeTranscriptRows, 0); invalidate() }
        }
    }

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean { scroller.forceFinished(true); rest = 0f; return true }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (selecting) return true
            val line = renderer?.fontLineSpacing ?: return true
            rest += dy
            val rows = (rest / line).toInt()
            rest -= rows * line
            if (rows != 0) scroll(rows, e2)
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            if (selecting || emulator?.run { isAlternateBufferActive || isMouseTrackingActive } != false) return true   // programom pełnoekranowym wystarczy przewijanie palcem
            flung = 0
            scroller.fling(0, 0, 0, -vy.toInt(), 0, 0, -FAR, FAR)
            postInvalidateOnAnimation()
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val t = emulator ?: return true
            if (from != null) { clearSelection(); return true }
            val (x, y) = cell(e)
            if (t.isMouseTrackingActive && top == 0) for (down in listOf(true, false)) t.sendMouseEvent(TerminalEmulator.MOUSE_LEFT_BUTTON, x + 1, y + 1, down)
            else if (tapped(t.getSelectedText(0, y, t.mColumns, y), x)) return true
            performClick()
            keyboard()
            return true
        }

        override fun onLongPress(e: MotionEvent) { select(cell(e)) }
    })

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.isFromSource(InputDevice.SOURCE_MOUSE) && e.actionMasked == MotionEvent.ACTION_DOWN && e.isButtonPressed(MotionEvent.BUTTON_SECONDARY)) { select(cell(e)); selecting = false; return true }
        gestures.onTouchEvent(e)
        if (selecting) when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> { to = cell(e); invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { selecting = false; mode?.invalidateContentRect() }
        }
        return true
    }

    /** Kółko myszy. */
    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_SCROLL || !e.isFromSource(InputDevice.SOURCE_CLASS_POINTER)) return super.onGenericMotionEvent(e)
        scroll(if (e.getAxisValue(MotionEvent.AXIS_VSCROLL) > 0) -WHEEL else WHEEL, e)
        return true
    }

    override fun computeScroll() {
        if (!scroller.computeScrollOffset()) return
        val line = renderer?.fontLineSpacing ?: return
        val rows = scroller.currY / line - flung
        if (rows != 0) { flung += rows; scroll(rows, null) }
        postInvalidateOnAnimation()
    }

    /** Końce zaznaczenia po kolei. */
    private fun selection(): Pair<Pair<Int, Int>, Pair<Int, Int>>? {
        val a = from ?: return null
        val b = to ?: return null
        return if (a.second < b.second || a.second == b.second && a.first <= b.first) a to b else b to a
    }

    /** Słowo pod palcem; przeciągnięcie bez puszczania rozszerza zaznaczenie. */
    private fun select(at: Pair<Int, Int>) {
        val e = emulator ?: return
        val line = e.getSelectedText(0, at.second, e.mColumns, at.second)
        fun word(i: Int) = line.getOrNull(i)?.isWhitespace() == false
        var a = at.first; var b = at.first
        if (word(a)) { while (word(a - 1)) a--; while (word(b + 1)) b++ }
        from = a to at.second; to = b to at.second
        selecting = true
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        if (mode == null) mode = startActionMode(actions, ActionMode.TYPE_FLOATING) else mode?.invalidateContentRect()
        invalidate()
    }

    private fun clearSelection() {
        from = null; to = null; selecting = false
        mode?.also { mode = null }?.finish()
        invalidate()
    }

    private val actions = object : ActionMode.Callback2() {
        override fun onCreateActionMode(m: ActionMode, menu: Menu): Boolean {
            menu.add(0, android.R.id.copy, 0, android.R.string.copy)
            if (clipboard().hasPrimaryClip()) menu.add(0, android.R.id.paste, 1, android.R.string.paste)
            return true
        }
        override fun onPrepareActionMode(m: ActionMode, menu: Menu) = false
        override fun onActionItemClicked(m: ActionMode, item: MenuItem): Boolean {
            if (item.itemId == android.R.id.copy) copy() else paste()
            clearSelection()
            return true
        }
        override fun onDestroyActionMode(m: ActionMode) { if (mode === m) { mode = null; clearSelection() } }
        override fun onGetContentRect(m: ActionMode, v: View, out: Rect) {
            val (a, b) = selection() ?: return super.onGetContentRect(m, v, out)
            val line = renderer?.fontLineSpacing ?: return
            out.set(pad, (pad + (a.second - top) * line).coerceIn(0, height), width - pad, (pad + (b.second - top + 1) * line).coerceIn(0, height))
        }
    }

    private fun clipboard() = context.getSystemService(ClipboardManager::class.java)
    private fun copy() {
        val (a, b) = selection() ?: return
        clipboard().setPrimaryClip(ClipData.newPlainText(null, emulator?.getSelectedText(a.first, a.second, b.first, b.second)?.trimEnd() ?: return))
    }
    private fun paste() {
        val text = clipboard().primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString() ?: return
        typed()
        emulator?.paste(text)
    }

    // --- klawiatura -------------------------------------------------------------------------------------------

    fun keyboard() { requestFocus(); post { manager.showSoftInput(this, 0) } }

    /** Klawisz [code] z kodem dla programu; false – to zwykły znak. */
    fun key(code: Int, modifiers: Int = 0): Boolean {
        val e = emulator ?: return false
        val text = KeyHandler.getCode(code, modifiers or if (control) KeyHandler.KEYMOD_CTRL else 0, e.isCursorKeysApplicationMode, e.isKeypadApplicationMode) ?: return false
        control = false
        typed()
        session?.send(text)
        return true
    }

    /** Znak spoza klawiatury ekranowej. */
    fun type(text: String) {
        typed()
        session?.send(if (control) control(text) else text)
    }

    /** Pisanie wraca na koniec, a klawiatura zapomina wiersz, który program mógł zmienić. */
    private fun typed() {
        if (top != 0) { top = 0; invalidate() }
        if (input?.clear() == true) manager.restartInput(this)
    }

    /** [text] z Ctrl na pierwszym znaku. */
    private fun control(text: String): String {
        control = false
        val c = text.firstOrNull()?.uppercaseChar() ?: return text
        val code = when (c) { ' ', '2' -> 0; '/', '-' -> 31; '?' -> 127; in '@'..'_' -> c.code and 31; else -> return text }
        return code.toChar() + text.substring(1)
    }

    override fun onKeyPreIme(code: Int, e: KeyEvent): Boolean {
        if (code == KeyEvent.KEYCODE_BACK && from != null) { if (e.action == KeyEvent.ACTION_UP) clearSelection(); return true }
        return super.onKeyPreIme(code, e)
    }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (shortcut(code, e)) return true
        if (e.isSystem || KeyEvent.isModifierKey(code)) return super.onKeyDown(code, e)
        if (e.isCtrlPressed && e.isShiftPressed && (code == KeyEvent.KEYCODE_C || code == KeyEvent.KEYCODE_V)) {
            if (code == KeyEvent.KEYCODE_C) copy() else paste()
            clearSelection()
            return true
        }
        val alt = e.metaState and KeyEvent.META_ALT_LEFT_ON != 0
        val modifiers = (if (e.isCtrlPressed) KeyHandler.KEYMOD_CTRL else 0) or (if (alt) KeyHandler.KEYMOD_ALT else 0) or
            (if (e.isShiftPressed) KeyHandler.KEYMOD_SHIFT else 0) or if (e.isNumLockOn) KeyHandler.KEYMOD_NUM_LOCK else 0
        if (!e.isFunctionPressed && key(code, modifiers)) return true
        // prawy Alt zostaje: pisze polskie litery
        var c = e.getUnicodeChar(e.metaState and (KeyEvent.META_CTRL_MASK or if (alt) KeyEvent.META_ALT_MASK else 0).inv())
        if (c == 0) return super.onKeyDown(code, e)
        if (c and KeyCharacterMap.COMBINING_ACCENT != 0) { accent = c and KeyCharacterMap.COMBINING_ACCENT_MASK; return true }
        if (accent != 0) { KeyCharacterMap.getDeadChar(accent, c).takeIf { it > 0 }?.let { c = it }; accent = 0 }
        if (e.isCtrlPressed) control = true
        type((if (alt) "\u001b" else "") + String(Character.toChars(c)))
        return true
    }

    override fun onKeyUp(code: Int, e: KeyEvent) = shortcut(code, e) || super.onKeyUp(code, e)

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(info: EditorInfo): InputConnection {
        info.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS   // ta sama klawiatura co w edytorze
        info.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_ENTER_ACTION or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        info.initialSelStart = 0; info.initialSelEnd = 0
        return Input().also { input = it }
    }

    /**
     * Klawiatura ekranowa poprawia już wpisany tekst, a program w terminalu zna tylko znaki i Backspace. Połączenie pamięta wpisany wiersz
     * i po każdej zmianie wysyła różnicę.
     */
    private inner class Input : BaseInputConnection(this, true) {
        private var sent = ""
        private var batch = 0
        private val text get() = editable!!

        /** true – było co zapomnieć. */
        fun clear(): Boolean { val had = text.isNotEmpty(); text.clear(); removeComposingSpans(text); sent = ""; return had }

        override fun beginBatchEdit(): Boolean { batch++; return true }
        override fun endBatchEdit(): Boolean { if (batch > 0 && --batch == 0) sync(); return batch > 0 }
        private fun changed(done: Boolean): Boolean { if (batch == 0) sync(); return done }

        private fun sync() {
            val now = text.toString()
            if (now != sent) {
                if (top != 0) { top = 0; invalidate() }
                val out = difference(sent, now)
                session?.send(if (control) control(out) else out)
                sent = now
                if ('\n' in now || out.any { it < ' ' } && '\u007f' !in out || now.length > LONG && getComposingSpanStart(text) < 0) { clear(); manager.restartInput(this@TermuxView); return }
            }
            manager.updateSelection(this@TermuxView, getSelectionStart(), getSelectionEnd(), getComposingSpanStart(text), getComposingSpanEnd(text))
        }
        private fun getSelectionStart() = android.text.Selection.getSelectionStart(text)
        private fun getSelectionEnd() = android.text.Selection.getSelectionEnd(text)

        override fun commitText(t: CharSequence, position: Int) = changed(super.commitText(t, position))
        override fun setComposingText(t: CharSequence, position: Int) = changed(super.setComposingText(t, position))
        override fun finishComposingText() = changed(super.finishComposingText())
        override fun deleteSurroundingText(before: Int, after: Int): Boolean {
            val missing = before - getSelectionStart().coerceAtLeast(0)   // znaki sprzed połączenia zna tylko program
            val done = changed(super.deleteSurroundingText(before, after))
            if (missing > 0) session?.send("\u007f".repeat(missing.coerceAtMost(LONG)))
            return done
        }
        override fun performEditorAction(action: Int): Boolean { type("\r"); return true }
        override fun performContextMenuAction(id: Int): Boolean {
            when (id) { android.R.id.paste, android.R.id.pasteAsPlainText -> paste(); android.R.id.copy -> copy(); else -> return false }
            return true
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        emulator?.let { info.text = it.getSelectedText(0, top, it.mColumns, top + it.mRows - 1) }
    }

    companion object {
        private val NONE = -1 to Int.MIN_VALUE
        private const val FAR = 1_000_000
        private const val WHEEL = 3
        private const val LONG = 1000

        /** Klawisze zmieniające [old] w [new]: Backspace na znak (nie połowę emoji) i nowa końcówka; Enter to \r. */
        internal fun difference(old: String, new: String): String {
            var same = old.commonPrefixWith(new).length   // nie rozcina par zastępczych
            if (same < old.length && old[same].isLowSurrogate() || same < new.length && new[same].isLowSurrogate()) same--
            return "\u007f".repeat(old.codePointCount(maxOf(same, 0), old.length)) + new.substring(maxOf(same, 0)).replace('\n', '\r')
        }
    }
}
